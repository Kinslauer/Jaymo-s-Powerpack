package com.jaymospowers.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.aether.AetherBlocks;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.wind.aether.WindAether;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Evenfall patch 4) Halcyon and Malgrin's fight (Duskreach's whale director, re-homed in our Aether). One Halcyon in a
 * world: she is made the first time anyone is in the Aether, somewhere off to one side of them, and kept loaded while
 * anyone is up there ({@link #KEEP}).
 * <ul>
 * <li><b>The bell</b> (Andy, Q-W2: gravitite): ring a bell in the Aether, any sky town's plaza bell, with gravitite on you
 * (its ore or the enchanted block) and she comes to lie broadside off the edge of the town's island, her back level with the
 * plaza ({@link #dockFor}). Without gravitite the bell only rings.</li>
 * <li><b>The fight</b>: step onto her back and Malgrin wakes ({@link #startFight}). Its reveal and her freeing are short
 * films for those near ({@link UltimateFilm}), and a boss bar shows its health. Everyone who sets foot on her during the
 * fight is marked as having taken part ({@link #TOOK_PART}). Fall off and the clouds catch you: you're set down on the
 * plaza and she turns back to the bell, Malgrin waiting for you ("back for more").</li>
 * <li><b>Freed</b>: Malgrin dies, the rot leaves her, and everyone near gets a whalesong horn and an eye of Malgrin.
 * From then on everyone who took part may ride her (Andy, Q-W5: "everyone, if they shouldnt be there, the players can
 * handle it. with force."), by using her or by blowing the horn ({@link #callFreed}).</li>
 * </ul>
 * Malgrin's lines are {@code message.jaymospowers.malgrin.*}, spoken over the action bar with its voice; hints for the
 * fight come in chat ({@code message.jaymospowers.halcyon.hint.*}).
 */
public final class HalcyonDirector {
	// ---- tuning ----
	/** Her cruising height, in the Aether's own heights (the lowland islands top out near 135, the islets above them lower). */
	static final int CRUISE = 230;
	/** She's first made this far (blocks) from the first player in the Aether. */
	static final double SPAWN_DISTANCE = 150.0;
	/** Chunks kept loaded round her (radius) while anyone is in the Aether, refreshed every second, each lasting 3 s. */
	static final int KEEP_RADIUS = 2;
	static final TicketType KEEP = new TicketType(60L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/** Looking for the island's edge from the bell: how far out (blocks), the step, and the open air a column needs under and over the plaza's height. */
	static final int DOCK_REACH = 192, DOCK_STEP = 4, DOCK_CLEAR_BELOW = 30, DOCK_CLEAR_ABOVE = 16;
	/** Her middle lies this far out past the first open column, and her back's top this far below her middle (so it's level with the plaza). */
	static final double DOCK_OUT = 8.0 * HalcyonBody.SCALE, DOCK_SINK = 6.0 * HalcyonBody.SCALE;
	/** With no edge found: she hangs this far over the bell. */
	static final double DOCK_OVERHEAD = 16.0 + 6.0 * HalcyonBody.SCALE;
	/** Who hears Malgrin, sees the films and gets the boss bar (blocks). */
	static final double SAY_RANGE = 120.0, FILM_RANGE = 120.0, BAR_RANGE = 96.0;
	/** Fallen this far (blocks) under her back during the fight: the clouds catch you. */
	static final double CAUGHT_BELOW = 30.0;
	/** Nobody aboard during the fight for this long (ticks): she goes back to the bell. */
	static final int EMPTY_TICKS = 120;

	/** The world's Halcyon: her id and where she was last (persistent, on the level that holds the Aether). */
	public record Whale(UUID id, double x, double y, double z) {
		static final Codec<Whale> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("id").forGetter(Whale::id),
			Codec.DOUBLE.fieldOf("x").forGetter(Whale::x), Codec.DOUBLE.fieldOf("y").forGetter(Whale::y), Codec.DOUBLE.fieldOf("z").forGetter(Whale::z))
			.apply(i, Whale::new));
	}

	public static final AttachmentType<Whale> WHALE = AttachmentRegistry.create(JaymosPowers.id("halcyon"), b -> b.persistent(Whale.CODEC));
	/** Set on the level once Malgrin is dead. */
	public static final AttachmentType<Boolean> FREED = AttachmentRegistry.create(JaymosPowers.id("halcyon_freed"), b -> b.persistent(Codec.BOOL));
	/** On a player who stood on her back while Malgrin was fought: they may ride her once she's free. */
	public static final AttachmentType<Boolean> TOOK_PART = AttachmentRegistry.create(JaymosPowers.id("halcyon_took_part"),
		b -> b.persistent(Codec.BOOL).copyOnDeath());

	private static @Nullable UUID whaleId;
	private static boolean fightStarted;
	private static int emptyTicks;
	private static final List<Scheduled> SCHEDULE = new ArrayList<>();
	/** Who has been aboard during this fight (for the clouds' catch). */
	private static final Set<UUID> FIGHTERS = new HashSet<>();
	private static @Nullable ServerBossEvent bar;

	private record Scheduled(long at, Runnable action) {
	}

	private HalcyonDirector() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(HalcyonDirector::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp && level.getBlockState(hit.getBlockPos()).is(Blocks.BELL)
				&& Stacked.at(level, hit.getBlockPos(), WindAether.AETHER)) {
				onBellRung(server, hit.getBlockPos(), sp);
			}
			return InteractionResult.PASS;
		});
	}

	/** Whether Malgrin is dead in this world. */
	public static boolean freed(ServerLevel level) {
		return Boolean.TRUE.equals(level.getAttached(FREED));
	}

	/** Whether this player may ride Halcyon (once free): everyone who fought for her. */
	public static boolean mayRide(Player player) {
		return Boolean.TRUE.equals(player.getAttached(TOOK_PART));
	}

	/** The level that holds the Aether (the Overworld in a stacked world), or null. */
	static @Nullable ServerLevel host(MinecraftServer server) {
		return Stacked.level(server, WindAether.AETHER);
	}

	static @Nullable Halcyon whale(ServerLevel level) {
		return whaleId != null && level.getEntity(whaleId) instanceof Halcyon w && w.isAlive() ? w : null;
	}

	static @Nullable Malgrin malgrin(ServerLevel level) {
		Halcyon w = whale(level);
		if (w == null) {
			return null;
		}
		List<Malgrin> list = level.getEntitiesOfClass(Malgrin.class, w.getBoundingBox().inflate(60.0));
		return list.isEmpty() ? null : list.get(0);
	}

	private static void later(MinecraftServer server, int ticks, Runnable r) {
		SCHEDULE.add(new Scheduled(server.getTickCount() + ticks, r));
	}

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		List<Scheduled> due = new ArrayList<>();
		for (Iterator<Scheduled> it = SCHEDULE.iterator(); it.hasNext();) {
			Scheduled s = it.next();
			if (s.at() <= now) {
				due.add(s);
				it.remove();
			}
		}
		due.forEach(s -> s.action().run());

		ServerLevel level = host(server);
		if (level == null) {
			return;
		}
		List<ServerPlayer> up = Stacked.players(server, WindAether.AETHER);
		Halcyon whale = whale(level);
		if (up.isEmpty()) {
			if (bar != null) {
				bar.removeAllPlayers();
			}
			return;
		}
		if (whale == null && now % 20L == 0L) {
			whale = find(level, up.get(0));
		}
		if (whale == null) {
			return;
		}
		if (now % 20L == 0L) {
			level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(whale.blockPosition()), KEEP_RADIUS);
			level.setAttached(WHALE, new Whale(whale.getUUID(), whale.getX(), whale.getY(), whale.getZ()));
		}
		boolean freed = freed(level);
		if (!freed && now % 20L == 5L && malgrin(level) == null && whale.mode() != Halcyon.FREED) {
			Malgrin m = HalcyonRegistry.MALGRIN.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (m != null) {
				m.bindWhale(whale);
				m.setPos(whale.position());
				level.addFreshEntity(m);
			}
		}
		if (freed && whale.mode() != Halcyon.FREED) {
			whale.setMode(Halcyon.FREED);
			whale.setCorruption(0.0F);
		}
		if (whale.mode() == Halcyon.BOSS) {
			fightTick(level, whale);
		} else if (bar != null) {
			bar.removeAllPlayers();
		}
		if (whale.mode() == Halcyon.DOCKED) {
			for (ServerPlayer p : level.players()) {
				if (HalcyonDeck.under(p) == whale && !p.isSpectator()) {
					startFight(level, whale);
					break;
				}
			}
		}
	}

	/** Her, loaded back in where she was last, or made new beside {@code near} the first time. */
	private static @Nullable Halcyon find(ServerLevel level, ServerPlayer near) {
		Whale known = level.getAttached(WHALE);
		if (known != null) {
			whaleId = known.id();
			// load her chunk: she turns up a tick or two later
			level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(BlockPos.containing(known.x(), known.y(), known.z())), KEEP_RADIUS);
			Halcyon found = whale(level);
			if (found != null || level.getServer().getTickCount() % 200L != 0L) {
				return found;
			}
			// still nowhere after the chunk was loaded: she was lost (killed by a command), so make her anew
		}
		return spawn(level, near);
	}

	private static @Nullable Halcyon spawn(ServerLevel level, ServerPlayer near) {
		Halcyon w = HalcyonRegistry.HALCYON.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (w == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		double y = Math.min(CRUISE + Stacked.shift(server, WindAether.AETHER), Stacked.maxY(server, WindAether.AETHER) - 20);
		double a = near.getRandom().nextDouble() * Math.PI * 2.0;
		w.setPos(near.getX() + Math.cos(a) * SPAWN_DISTANCE, y, near.getZ() + Math.sin(a) * SPAWN_DISTANCE);
		w.setYRot((float)Math.toDegrees(a));
		w.setHome(near.getX(), near.getZ(), y);
		if (freed(level)) {
			w.setMode(Halcyon.FREED);
			w.setCorruption(0.0F);
		}
		level.addFreshEntity(w);
		whaleId = w.getUUID();
		level.setAttached(WHALE, new Whale(w.getUUID(), w.getX(), w.getY(), w.getZ()));
		return w;
	}

	/** A bell rung in the Aether. With gravitite on the ringer, she comes. */
	static void onBellRung(ServerLevel level, BlockPos bell, ServerPlayer player) {
		if (freed(level)) {
			if (mayRide(player)) {
				callFreed(player);
			}
			return;
		}
		Inventory: {
			boolean gravitite = player.getInventory().contains(new ItemStack(AetherBlocks.GRAVITITE_ORE))
				|| player.getInventory().contains(new ItemStack(AetherBlocks.ENCHANTED_GRAVITITE));
			if (!gravitite) {
				break Inventory;
			}
			Halcyon whale = whale(level);
			if (whale == null) {
				whale = spawn(level, player);
			}
			if (whale == null) {
				return;
			}
			if (whale.mode() == Halcyon.WANDER || whale.mode() == Halcyon.BOSS || whale.mode() == Halcyon.DOCKED) {
				Dock dock = dockFor(level, bell);
				whale.bindTown(bell, dock.at(), dock.yaw());
				whale.setMode(Halcyon.CALLED);
				level.playSound(null, whale.blockPosition(), HalcyonSounds.WHALE_GROAN, SoundSource.HOSTILE, 16.0F, 0.7F);
				hint(player, dock.edge() ? "coming" : "coming_overhead");
			}
			return;
		}
		hint(player, "bell_silent");
	}

	/** Where she lies to be boarded: off the island's edge nearest the bell, broadside, her back level with the plaza. */
	record Dock(Vec3 at, float yaw, boolean edge) {
	}

	static Dock dockFor(ServerLevel level, BlockPos bell) {
		int plaza = bell.getY();
		double bestD = Double.MAX_VALUE;
		double bx = 0.0, bz = 0.0;
		for (int k = 0; k < 8; k++) {
			double a = k * Math.PI / 4.0;
			double dx = Math.cos(a), dz = Math.sin(a);
			for (int d = 24; d <= DOCK_REACH && d < bestD; d += DOCK_STEP) {
				int x = (int)Math.floor(bell.getX() + 0.5 + dx * d), z = (int)Math.floor(bell.getZ() + 0.5 + dz * d);
				if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
					break;
				}
				if (open(level, x, z, plaza)) {
					bestD = d;
					bx = dx;
					bz = dz;
					break;
				}
			}
		}
		if (bestD == Double.MAX_VALUE) {
			return new Dock(new Vec3(bell.getX() + 0.5, plaza + DOCK_OVERHEAD - DOCK_SINK, bell.getZ() + 0.5), 0.0F, false);
		}
		Vec3 at = new Vec3(bell.getX() + 0.5 + bx * (bestD + DOCK_OUT), plaza - DOCK_SINK, bell.getZ() + 0.5 + bz * (bestD + DOCK_OUT));
		// broadside to the island: her length runs along the edge, so facing the perpendicular of the way out
		float yaw = (float)Math.toDegrees(Math.atan2(bx, -bz)) - 90.0F;
		return new Dock(at, yaw, true);
	}

	/** Open air in the column (x, z) from {@link #DOCK_CLEAR_BELOW} under the plaza to {@link #DOCK_CLEAR_ABOVE} over it. */
	private static boolean open(ServerLevel level, int x, int z, int plaza) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = plaza - DOCK_CLEAR_BELOW; y <= plaza + DOCK_CLEAR_ABOVE; y += 2) {
			at.set(x, y, z);
			if (!level.getBlockState(at).isAir()) {
				return false;
			}
		}
		return true;
	}

	private static void startFight(ServerLevel level, Halcyon whale) {
		Malgrin m = malgrin(level);
		whale.setMode(Halcyon.BOSS);
		emptyTicks = 0;
		if (m == null) {
			return;
		}
		if (fightStarted && m.phase() >= Malgrin.PHASE_EYES) {
			m.say("back");
			return;
		}
		fightStarted = true;
		FIGHTERS.clear();
		m.setPhase(Malgrin.REVEAL);
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(whale) < FILM_RANGE * FILM_RANGE) {
				UltimateFilm.play(p, UltimateFilm.PUSH_IN, UltimateFilm.MAX_TICKS, m.position().add(0.0, 5.0, 0.0), m, 0.0);
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
					net.minecraft.core.Holder.direct(HalcyonSounds.FIGHT_MUSIC), SoundSource.RECORDS, p.getX(), p.getY(), p.getZ(), 0.8F, 1.0F, p.getRandom().nextLong()));
			}
		}
		MagicFx.spectacle("D9", level, m.position(), "pierre02/cosmicmist", 0.35F, 0x695893, 44, MagicFx.BLAST, Vec3.ZERO, 5.0F); // D9
		level.playSound(null, whale.blockPosition(), HalcyonSounds.REVEAL, SoundSource.HOSTILE, 12.0F, 1.0F);
		MinecraftServer server = level.getServer();
		later(server, 40, () -> m.say("reveal1"));
		later(server, 100, () -> m.say("reveal2"));
		later(server, 196, () -> m.say("reveal3"));
		later(server, 200, () -> {
			if (m.isAlive()) {
				m.beginFight();
				for (ServerPlayer p : level.players()) {
					if (p.distanceToSqr(whale) < FILM_RANGE * FILM_RANGE) {
						hint(p, "eyes");
					}
				}
			}
		});
	}

	private static void fightTick(ServerLevel level, Halcyon whale) {
		Malgrin m = malgrin(level);
		boolean aboard = false;
		for (ServerPlayer p : level.players()) {
			if (HalcyonDeck.under(p) == whale) {
				aboard = true;
				FIGHTERS.add(p.getUUID());
				p.setAttached(TOOK_PART, true);
			} else if (FIGHTERS.contains(p.getUUID()) && !p.isSpectator() && p.isAlive() && whale.bell() != null
				&& p.getY() < whale.getY() - CAUGHT_BELOW && p.distanceToSqr(whale) < 200.0 * 200.0) {
				caught(level, whale, p);
			}
		}
		if (aboard) {
			emptyTicks = 0;
		} else if (++emptyTicks > EMPTY_TICKS) {
			emptyTicks = 0;
			whale.setMode(Halcyon.CALLED);
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(whale) < 250.0 * 250.0 && FIGHTERS.contains(p.getUUID())) {
					hint(p, "returns");
				}
			}
		}
		if (m != null && m.phase() >= Malgrin.PHASE_EYES) {
			if (bar == null) {
				bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.jaymospowers.malgrin"), BossEvent.BossBarColor.PURPLE,
					BossEvent.BossBarOverlay.NOTCHED_10);
			}
			bar.setProgress(m.getHealth() / m.getMaxHealth());
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(whale) < BAR_RANGE * BAR_RANGE) {
					bar.addPlayer(p);
				} else {
					bar.removePlayer(p);
				}
			}
		}
	}

	/** Fell off during the fight: the clouds catch you and set you down on the plaza; she goes back to wait at the bell. */
	private static void caught(ServerLevel level, Halcyon whale, ServerPlayer p) {
		BlockPos bell = whale.bell();
		if (bell == null) {
			return;
		}
		FIGHTERS.remove(p.getUUID());
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, p.getX(), p.getY() + 1.0, p.getZ(), 40, 0.6, 0.9, 0.6, 0.05);
		p.teleportTo(level, bell.getX() + 0.5, bell.getY() + 1.0, bell.getZ() + 2.5, Set.of(), p.getYRot(), p.getXRot(), true);
		p.resetFallDistance();
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, p.getX(), p.getY() + 1.0, p.getZ(), 40, 0.6, 0.9, 0.6, 0.05);
		level.playSound(null, p.blockPosition(), HalcyonSounds.WHALE_WHOOSH, SoundSource.PLAYERS, 1.0F, 1.2F);
		hint(p, "caught");
		Malgrin m = malgrin(level);
		if (m != null) {
			m.say("fell");
		}
		boolean anyAboard = level.players().stream().anyMatch(o -> HalcyonDeck.under(o) == whale);
		if (!anyAboard) {
			whale.setMode(Halcyon.CALLED);
			hint(p, "returns");
		}
	}

	static void onMalgrinDying(ServerLevel level, Malgrin m) {
		Halcyon whale = m.whale();
		if (whale != null) {
			whale.setCorruption(0.99F);
		}
	}

	static void onMalgrinDead(ServerLevel level, Malgrin m, Halcyon whale, @Nullable ServerPlayer killer) {
		level.setAttached(FREED, true);
		fightStarted = false;
		if (bar != null) {
			bar.removeAllPlayers();
		}
		whale.setMode(Halcyon.FREED);
		whale.setCorruption(0.98F);
		MagicFx.spectacle("D9", level, m.position(), "pierre02/benediction", 0.4F, 0xF5DA97, 58, MagicFx.SIGIL, Vec3.ZERO, 5.0F); // D9
		level.playSound(null, whale.blockPosition(), HalcyonSounds.WHALE_FREED, SoundSource.NEUTRAL, 16.0F, 1.0F);
		level.playSound(null, whale.blockPosition(), HalcyonSounds.VICTORY, SoundSource.RECORDS, 4.0F, 1.0F);
		MinecraftServer server = level.getServer();
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(whale) > FILM_RANGE * FILM_RANGE) {
				continue;
			}
			UltimateFilm.play(p, UltimateFilm.SKYWARD, 160, whale.position(), whale, 0.0);
			// everyone who fought on her back may call and ride her; onlookers only see the film
			if (!FIGHTERS.contains(p.getUUID())) {
				continue;
			}
			p.setAttached(TOOK_PART, true);
			give(p, new ItemStack(HalcyonRegistry.WHALESONG_HORN));
			if (killer != null && killer == p) {
				give(p, new ItemStack(HalcyonRegistry.MALGRIN_EYE));
			}
			later(server, 170, () -> {
				if (p.isAlive() && !p.isPassenger() && HalcyonDeck.under(p) == whale && whale.getPassengers().isEmpty()) {
					p.startRiding(whale, true, true);
				}
				hint(p, "ride");
			});
		}
		FIGHTERS.clear();
	}

	private static void give(ServerPlayer p, ItemStack stack) {
		if (!p.getInventory().add(stack)) {
			p.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** The horn: in the Aether, she comes up beside you and takes you on her back (if you fought for her). */
	static void callFreed(ServerPlayer player) {
		ServerLevel level = host(player.level().getServer());
		if (level == null || !freed(level) || !mayRide(player) || player.level() != level || !Stacked.in(player, WindAether.AETHER)) {
			player.level().playSound(null, player.blockPosition(), HalcyonSounds.WHALE_SONG, SoundSource.PLAYERS, 1.0F, 1.6F);
			return;
		}
		Halcyon whale = whale(level);
		if (whale == null) {
			whale = spawn(level, player);
		}
		if (whale == null) {
			return;
		}
		if (!whale.getPassengers().isEmpty()) {
			hint(player, "taken");
			return;
		}
		Vec3 look = player.getViewVector(1.0F);
		Vec3 at = player.position().add(look.x * 18.0 * HalcyonBody.SCALE, -8.0 * HalcyonBody.SCALE, look.z * 18.0 * HalcyonBody.SCALE);
		whale.snapTo(at.x, at.y, at.z, player.getYRot(), 0.0F);
		level.playSound(null, whale.blockPosition(), HalcyonSounds.WHALE_SONG, SoundSource.NEUTRAL, 10.0F, 1.0F);
		Halcyon w = whale;
		later(level.getServer(), 10, () -> player.startRiding(w, true, true));
	}

	/** Malgrin says a line: over the action bar of everyone near, in its voice. */
	static void say(ServerLevel level, Malgrin m, String line) {
		Component text = Component.translatable("message.jaymospowers.malgrin.speaker").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD)
			.append(Component.literal(" ")).append(Component.translatable("message.jaymospowers.malgrin." + line).withStyle(ChatFormatting.LIGHT_PURPLE));
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(m) < SAY_RANGE * SAY_RANGE) {
				p.sendOverlayMessage(text);
			}
		}
		level.playSound(null, m.blockPosition(), HalcyonSounds.MALGRIN_VOICE, SoundSource.HOSTILE, 5.0F, 0.9F + m.getRandom().nextFloat() * 0.2F);
	}

	/** A hint for the fight, in chat. */
	static void hint(ServerPlayer p, String key) {
		p.sendSystemMessage(Component.translatable("message.jaymospowers.halcyon.hint." + key).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}

	/** Shake the screens near {@code at} ({@code strength} as Duskreach gave it, about a quarter of a degree each). */
	static void shake(ServerLevel level, Vec3 at, double range, float strength, int ticks) {
		Shakes.around(level, at, range, strength * 4.0F, ticks, null);
	}

	static void reset() {
		whaleId = null;
		fightStarted = false;
		emptyTicks = 0;
		SCHEDULE.clear();
		FIGHTERS.clear();
		if (bar != null) {
			bar.removeAllPlayers();
			bar = null;
		}
	}
}
