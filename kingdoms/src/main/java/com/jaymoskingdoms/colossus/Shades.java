package com.jaymoskingdoms.colossus;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.oldage.ProvingGrounds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15), after a creator's command-block stalker: "no more shrine to activate, it should revolve around your
 * karma, and patronage. the worse it gets the more effects you see." The haunting by a patron's shade ({@link PatronShade}).
 * <p>How bad it is ({@link #stage}) comes from the hidden karma ({@link Karma}: blood and malice against light) and from the
 * patron: commandments broken ({@link Colossi#broken}) and favour fallen under the first tier. One sworn to no patron is
 * haunted by the Truth's shade, which keeps no idol. Each stage lets in more, and from the fourth a visit brings more than one:
 * <ol>
 * <li>the shade watches from the edge of sight; a blink of dark and a sound from the caves;</li>
 * <li>footsteps come up behind you, or a door nearby opens;</li>
 * <li>a blink of blindness, and the leaves round you are gone (they stay gone);</li>
 * <li>lightning falls round the shade where it stands;</li>
 * <li>(the pocket rooms) a visit can take you away into a room of your own for a few seconds.</li>
 * </ol>
 * At most one visit a day (Andy's pick: rare). A prayer at a shrine, or an offering at your patron's, quiets it for a day
 * ({@link #quiet}). Looked at, the shade is gone. Walked up to unseen, it is real: it strikes you once, or it runs.
 */
public final class Shades {
	// ---- tuning ----
	/** How often each player is weighed (ticks). */
	static final int CHECK_EVERY = 600;
	/** A day (ticks): the least between visits, and how long a prayer quiets it. */
	static final long DAY = 24000L;
	/** The score (0-100) at which each stage begins. */
	static final int[] STAGE_AT = {25, 40, 55, 70, 85};
	/** The chance each {@link #CHECK_EVERY}, for each stage, once a day has passed. */
	static final float CHANCE_PER_STAGE = 0.004F;
	/** Under the fourth stage it only comes where the light is this low or lower. */
	static final int DARK_MAX = 9;
	/** Each commandment broken, and each point of favour under the first tier, adds this to the score. */
	static final float PER_BROKEN = 8.0F, PER_FAVOUR_LOST = 3.0F;
	/** Where it stands to watch: this far off, this far round from where you look (degrees). */
	static final double WATCH_MIN = 12.0, WATCH_MAX = 20.0, ANGLE_MIN = 50.0, ANGLE_MAX = 80.0;
	/** Looked at this squarely (cosine, about 30 degrees), it is gone. */
	static final double LOOKED = 0.86;
	/** Reached this near unseen, it is real. */
	static final double REAL_NEAR = 3.0;
	/** It watches at most this long (ticks). */
	static final int WATCH_TICKS = 20 * 45;
	/** Its blow, and how far it runs (ticks) and how fast (blocks a tick). */
	static final float STRIKE_DAMAGE = 6.0F;
	static final int RUN_TICKS = 24;
	static final double RUN_SPEED = 0.55;
	/** Leaves: how far round you, and how many at most. */
	static final int LEAF_RADIUS = 6, LEAF_DOWN = 2, LEAF_UP = 8, LEAF_MOST = 200;
	/** Lightning: how many bolts, how far round the shade. */
	static final int BOLTS = 4;
	static final double BOLT_NEAR = 2.0, BOLT_FAR = 4.5;
	/** How far off a door can be to open. */
	static final int DOOR_REACH = 12;

	/** On a player: when they were last visited, and until when they are quiet (overworld game time). Kept through death. */
	public record Haunting(long last, long quietUntil) {
		public static final Haunting NONE = new Haunting(-DAY, -1L);
		public static final Codec<Haunting> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("last", -DAY).forGetter(Haunting::last),
				Codec.LONG.optionalFieldOf("quiet_until", -1L).forGetter(Haunting::quietUntil))
			.apply(i, Haunting::new));
	}

	public static final AttachmentType<Haunting> HAUNTING = AttachmentRegistry.create(JaymosKingdoms.id("shade_haunting"),
		b -> b.persistent(Haunting.CODEC).copyOnDeath());

	/** What a visit can bring. */
	enum Happening {
		DARK, STEPS, LEAVES, BOLTS
	}

	/** Something to happen to {@code who} at overworld time {@code at}. */
	private record Later(UUID who, long at, Consumer<ServerPlayer> run) {
	}

	/** A shade out, and what it is doing: watching, striking, running. */
	private static final class Out {
		final PatronShade shade;
		int running = -1;

		Out(PatronShade shade) {
			this.shade = shade;
		}
	}

	private static final Map<UUID, Out> OUT = new HashMap<>();
	private static final List<Later> LATER = new ArrayList<>();

	private Shades() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("shade haunting attachment: {}", HAUNTING);
		ServerTickEvents.END_SERVER_TICK.register(Shades::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> send(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OUT.clear();
			LATER.clear();
		});
	}

	// ---- how bad it is ----

	/** How bad {@code player}'s karma and favour are, 0 to 100. */
	public static float score(Player player) {
		float karma = Karma.blood(player) + Karma.malice(player) * 0.75F - Karma.light(player) * 0.5F;
		float patron = Colossi.broken(player) * PER_BROKEN;
		if (Patrons.of(player) != null) {
			patron += Math.max(0, Patrons.TIER_AT[0] - Patrons.state(player).favour()) * PER_FAVOUR_LOST;
		}
		return Mth.clamp(karma + patron, 0.0F, 100.0F);
	}

	/** The haunting's stage for {@code player}: 0 (none) to 5. */
	public static int stage(Player player) {
		float score = score(player);
		int stage = 0;
		for (int at : STAGE_AT) {
			if (score >= at) {
				stage++;
			}
		}
		return stage;
	}

	/** (From a prayer at any shrine, or an offering at their patron's) it leaves {@code sp} be for a day. */
	public static void quiet(ServerPlayer sp) {
		long now = sp.level().getServer().overworld().getGameTime();
		Haunting h = sp.getAttachedOrElse(HAUNTING, Haunting.NONE);
		sp.setAttached(HAUNTING, new Haunting(h.last(), now + DAY));
		Out o = OUT.get(sp.getUUID());
		if (o != null) {
			o.shade.leave();
		}
		LATER.removeIf(l -> l.who().equals(sp.getUUID()));
	}

	/** {@code sp} may be visited now: alive, playing, out in the world, and not quieted. */
	static boolean visitable(ServerPlayer sp) {
		return playing(sp) && !sp.isSleeping() && !OUT.containsKey(sp.getUUID());
	}

	/** {@code sp} is alive, playing, and out in the world. */
	static boolean playing(ServerPlayer sp) {
		return sp.isAlive() && !sp.isSpectator() && !sp.isCreative() && sp.level().dimension() != ProvingGrounds.GROUNDS
			&& sp.level().dimension() != PocketRooms.POCKET;
	}

	// ---- each tick ----

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!LATER.isEmpty()) {
			for (Later l : List.copyOf(LATER)) {
				if (now >= l.at()) {
					LATER.remove(l);
					ServerPlayer sp = server.getPlayerList().getPlayer(l.who());
					if (sp != null && sp.isAlive()) {
						l.run().accept(sp);
					}
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Out>> it = OUT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Out> e = it.next();
			if (!step(e.getValue(), server.getPlayerList().getPlayer(e.getKey()))) {
				e.getValue().shade.discard();
				it.remove();
			}
		}
		if (now % CHECK_EVERY != 0) {
			return;
		}
		for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
			if (!visitable(sp)) {
				continue;
			}
			int stage = stage(sp);
			Haunting h = sp.getAttachedOrElse(HAUNTING, Haunting.NONE);
			if (stage <= 0 || now - h.last() < DAY || now < h.quietUntil() || sp.getRandom().nextFloat() >= stage * CHANCE_PER_STAGE) {
				continue;
			}
			ServerLevel level = sp.level();
			if (stage < 4 && level.getRawBrightness(sp.blockPosition(), level.getSkyDarken()) > DARK_MAX) {
				continue;
			}
			if (visit(sp, stage, now)) {
				sp.setAttached(HAUNTING, new Haunting(now, h.quietUntil()));
			}
		}
	}

	/** A visit to {@code sp} at {@code stage}: the shade comes, and what the stage lets in. False if it found nowhere to stand. */
	static boolean visit(ServerPlayer sp, int stage, long now) {
		// at its worst, a visit can take you away for a few seconds instead
		if (stage >= 5 && sp.getRandom().nextInt(3) == 0 && PocketRooms.take(sp)) {
			return true;
		}
		ServerLevel level = sp.level();
		Vec3 at = spot(level, sp, WATCH_MIN, WATCH_MAX, ANGLE_MIN, ANGLE_MAX);
		if (at == null) {
			return false;
		}
		Patron p = Patrons.of(sp);
		PatronShade shade = PatronShade.make(level, p == null ? Patron.TRUTH : p, PatronShade.WATCH, sp.getUUID(), at, 0.0F);
		shade.face(sp.position());
		shade.setOldPosAndRot();
		OUT.put(sp.getUUID(), new Out(shade));
		List<Happening> open = new ArrayList<>();
		for (Happening h : Happening.values()) {
			if (h.ordinal() < stage) {
				open.add(h);
			}
		}
		int count = stage <= 3 ? 1 : stage == 4 ? 2 : 3;
		RandomSource random = sp.getRandom();
		long when = now + 40;
		for (int i = 0; i < count && !open.isEmpty(); i++) {
			Happening h = open.remove(random.nextInt(open.size()));
			later(sp, when, s -> happen(s, h));
			when += 60 + random.nextInt(60);
		}
		return true;
	}

	private static void later(ServerPlayer sp, long at, Consumer<ServerPlayer> run) {
		LATER.add(new Later(sp.getUUID(), at, run));
	}

	private static void happen(ServerPlayer sp, Happening h) {
		if (!playing(sp)) {
			return;
		}
		switch (h) {
			case DARK -> dark(sp);
			case STEPS -> steps(sp);
			case LEAVES -> leaves(sp);
			case BOLTS -> bolts(sp);
		}
	}

	// ---- the shade, each tick ----

	/** The shade out for {@code sp}, each tick; false when it is done. */
	private static boolean step(Out o, @Nullable ServerPlayer sp) {
		PatronShade s = o.shade;
		if (s.isRemoved() || sp == null || !sp.isAlive() || sp.level() != s.level()) {
			return false;
		}
		s.age++;
		if (s.leaving()) {
			return ++s.gone < PatronShade.FADE_OUT;
		}
		if (o.running >= 0) {
			// it runs from you, and fades as it goes
			Vec3 away = flat(s.position().subtract(sp.position()));
			s.setPos(s.position().add(away.scale(RUN_SPEED)));
			s.face(s.position().add(away));
			if (++o.running >= RUN_TICKS) {
				s.leave();
			}
			return true;
		}
		s.face(sp.position());
		boolean seen = s.watchedBy(sp, LOOKED);
		if (seen && s.age > PatronShade.FADE_IN / 2) {
			s.leave();
			return true;
		}
		if (!seen && s.distanceTo(sp) <= REAL_NEAR) {
			real(o, sp);
			return true;
		}
		if (s.age >= WATCH_TICKS) {
			s.leave();
		}
		return true;
	}

	/** Reached unseen: it is real. It strikes once and is gone, or it runs. */
	private static void real(Out o, ServerPlayer sp) {
		PatronShade s = o.shade;
		ServerLevel level = sp.level();
		s.mode(PatronShade.LUNGE);
		if (sp.getRandom().nextBoolean()) {
			float blow = Math.min(STRIKE_DAMAGE, Math.max(0.0F, sp.getHealth() - 1.0F));
			if (blow > 0.0F) {
				sp.hurtServer(level, level.damageSources().magic(), blow);
			}
			Vec3 push = flat(sp.position().subtract(s.position()));
			sp.push(push.x * 0.8, 0.35, push.z * 0.8);
			sp.needsSync = true;
			sp.syncVelocity = true;
			sound(sp, SoundEvents.ENDERMAN_SCREAM, s.position(), 1.0F, 0.5F);
			sp.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, true));
			s.leave();
		} else {
			sound(sp, SoundEvents.ENDERMAN_TELEPORT, s.position(), 0.6F, 0.5F);
			o.running = 0;
		}
	}

	// ---- what a visit brings ----

	/** A blink of dark, and a sound from the caves. */
	private static void dark(ServerPlayer sp) {
		sp.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, true));
		Vec3 behind = sp.position().subtract(flat(sp.getViewVector(1.0F)).scale(6.0));
		sp.connection.send(new ClientboundSoundPacket(SoundEvents.AMBIENT_CAVE, SoundSource.AMBIENT, behind.x, behind.y, behind.z, 1.0F, 1.0F,
			sp.getRandom().nextLong()));
	}

	/** Footsteps come up behind you and stop; or, if there is one near, a door opens. */
	private static void steps(ServerPlayer sp) {
		ServerLevel level = sp.level();
		BlockPos door = sp.getRandom().nextBoolean() ? door(level, sp.blockPosition()) : null;
		if (door != null) {
			BlockState state = level.getBlockState(door);
			if (state.getBlock() instanceof DoorBlock d) {
				d.setOpen(null, level, state, door, true);
				return;
			}
		}
		BlockState ground = level.getBlockState(sp.blockPosition().below());
		SoundEvent step = (ground.isAir() ? Blocks.STONE.defaultBlockState() : ground).getSoundType().getStepSound();
		for (int i = 0; i < 6; i++) {
			double back = 7.0 - i * 1.1;
			later(sp, level.getServer().overworld().getGameTime() + i * 8L, s -> {
				Vec3 at = s.position().subtract(flat(s.getViewVector(1.0F)).scale(back));
				sound(s, step, at, 0.5F, 0.9F);
			});
		}
	}

	/** A closed wooden door within reach, or null. */
	private static @Nullable BlockPos door(ServerLevel level, BlockPos near) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos at : BlockPos.betweenClosed(near.offset(-DOOR_REACH, -3, -DOOR_REACH), near.offset(DOOR_REACH, 3, DOOR_REACH))) {
			BlockState state = level.getBlockState(at);
			if (state.getBlock() instanceof DoorBlock d && d.type().canOpenByHand() && !d.isOpen(state)) {
				double distance = at.distSqr(near);
				if (distance < bestDistance && distance > 4.0) {
					bestDistance = distance;
					best = at.immutable();
				}
			}
		}
		return best;
	}

	/** A blink of blindness, and the leaves round you are gone. */
	private static void leaves(ServerPlayer sp) {
		sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false, true));
		later(sp, sp.level().getServer().overworld().getGameTime() + 10L, s -> {
			ServerLevel level = s.level();
			BlockPos near = s.blockPosition();
			int taken = 0;
			for (BlockPos at : BlockPos.betweenClosed(near.offset(-LEAF_RADIUS, -LEAF_DOWN, -LEAF_RADIUS), near.offset(LEAF_RADIUS, LEAF_UP, LEAF_RADIUS))) {
				if (taken >= LEAF_MOST) {
					break;
				}
				if (at.distSqr(near) <= (LEAF_RADIUS + 2) * (LEAF_RADIUS + 2) && level.getBlockState(at).is(BlockTags.LEAVES)) {
					level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
					taken++;
				}
			}
			if (taken > 0) {
				sound(s, SoundEvents.GRASS_BREAK, s.position().add(0.0, 2.0, 0.0), 1.0F, 0.6F);
			}
		});
	}

	/** Lightning falls round the shade where it stands. */
	private static void bolts(ServerPlayer sp) {
		Out o = OUT.get(sp.getUUID());
		if (o == null || o.shade.leaving()) {
			return;
		}
		ServerLevel level = sp.level();
		Vec3 centre = o.shade.position();
		RandomSource random = sp.getRandom();
		for (int i = 0; i < BOLTS; i++) {
			double a = random.nextDouble() * Mth.TWO_PI;
			double r = BOLT_NEAR + random.nextDouble() * (BOLT_FAR - BOLT_NEAR);
			double x = centre.x + Math.cos(a) * r, z = centre.z + Math.sin(a) * r;
			later(sp, level.getServer().overworld().getGameTime() + i * 5L, s -> {
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(s.level(), EntitySpawnReason.EVENT);
				if (bolt != null) {
					bolt.snapTo(x, centre.y, z, 0.0F, 0.0F);
					bolt.setVisualOnly(true);
					s.level().addFreshEntity(bolt);
				}
			});
		}
	}

	// ---- small things ----

	/** Takes {@code player}'s shade away at once (they left). */
	private static void send(UUID player) {
		Out o = OUT.remove(player);
		if (o != null) {
			o.shade.discard();
		}
		LATER.removeIf(l -> l.who().equals(player));
	}

	/**
	 * A spot the shade can stand on, {@code min}-{@code max} blocks from {@code sp}, {@code angleMin}-{@code angleMax} degrees
	 * round from where they look (so at the edge of sight), on solid ground with room for a man. Null if none.
	 */
	static @Nullable Vec3 spot(ServerLevel level, ServerPlayer sp, double min, double max, double angleMin, double angleMax) {
		RandomSource random = sp.getRandom();
		Vec3 look = sp.getLookAngle();
		double lookYaw = Math.atan2(look.z, look.x);
		for (int tries = 0; tries < 24; tries++) {
			double a = lookYaw + Math.toRadians(angleMin + random.nextDouble() * (angleMax - angleMin)) * (random.nextBoolean() ? 1 : -1);
			double r = min + random.nextDouble() * (max - min);
			double x = sp.getX() + Math.cos(a) * r, z = sp.getZ() + Math.sin(a) * r;
			int baseY = Mth.floor(sp.getY());
			for (int dy = 4; dy >= -5; dy--) {
				BlockPos feet = BlockPos.containing(x, baseY + dy, z);
				BlockPos below = feet.below();
				if (!Loaded.made(level, feet) || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
					continue;
				}
				AABB box = new AABB(x - 0.3, feet.getY(), z - 0.3, x + 0.3, feet.getY() + PatronShade.HEIGHT, z + 0.3);
				if (level.noCollision(box) && !level.containsAnyLiquid(box)) {
					return new Vec3(x, feet.getY(), z);
				}
			}
		}
		return null;
	}

	static Vec3 flat(Vec3 v) {
		Vec3 f = v.multiply(1.0, 0.0, 1.0);
		return f.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : f.normalize();
	}

	/** A sound only {@code sp} hears, from {@code at}. */
	static void sound(ServerPlayer sp, SoundEvent sound, Vec3 at, float volume, float pitch) {
		sp.connection.send(new ClientboundSoundPacket(Holder.direct(sound), SoundSource.HOSTILE, at.x, at.y, at.z, volume, pitch, sp.getRandom().nextLong()));
	}
}
