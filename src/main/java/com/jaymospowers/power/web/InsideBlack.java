package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.BlastGore;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Wounds;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Waking up inside the black. While the sky's shut, somebody whose symbiote is at one with them ({@link #BOND}) doesn't die when their wounds finish
 * them: once a night, they wake in a pale, silent copy of the land instead ({@link #LEVEL}, {@code reef.PaleLand}).
 * <ul>
 * <li><b>Their body</b> lies where it fell with all they had on it; nobody can hurt it or rob it. They take in nothing but what they wear of the black.</li>
 * <li><b>Others who wore it</b> wake with them, two to four: characters of your own who died wearing one ({@link BlackDead}), and folk of long ago.
 * They fight beside you, and nothing in there can hurt them.</li>
 * <li><b>The pale drake</b> ({@link PaleDrake}) is chained down a little way off with a few of the hive's guards about it. Its three chains break by hand.
 * It flies them back to where their body lies, and they wake in it with a few hearts.</li>
 * <li>Die in there, or stay {@link #LONGEST}, and they die as they would have. If the sky breaks, or they leave the game, they wake in their body.</li>
 * </ul>
 */
public final class InsideBlack {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("inside_black"));
	/** The world it's in: {@link #LEVEL}, but for the game tests, whose server has only the ordinary three. */
	static ResourceKey<Level> where = LEVEL;

	// ---- tuning ----
	/** How deep the bond has to be: the Cooperative stage's. */
	static final int BOND = 60;
	/** How long they have (ticks), and when they're told it's running out. */
	static final int LONGEST = 6000;
	private static final int LATE = 4800, LAST = 5600;
	/** How long the land is waited for, at least and at most, lying there in the dark (ticks). */
	private static final int SOONEST = 40, LATEST = 300;
	/** Health they wake with, and how long nothing touches them then (ticks). */
	private static final float WAKES_WITH = 6.0F;
	private static final int GRACE = 60;
	/** Those who wake with them. What a blow of theirs does, how often, how far they reach, how fast they go, and how far off they see a foe. */
	static final int FEWEST = 2, MOST = 4;
	private static final float BLOW = 5.0F;
	private static final int BLOW_EVERY = 18;
	private static final double REACH = 2.4, PACE = 0.24, SEES = 22.0;
	/** How far off the drake is chained (blocks), its guards, and how many blows each chain takes. */
	static final double NEAREST = 70.0, FARTHEST = 110.0;
	static final int GUARDS = 4, CHAINS = 3, BLOWS = 5;
	private static final int ROUND = 9, LINK_FROM = 2, LINK_TO = 6;
	static final int PALE = 0xE9E6F2;
	private static final int BLACK = 0x16121C;
	/** On the hive's guards in there. */
	static final String GUARD = "jaymospowers_inside_guard";
	private static final Identifier FIRST = JaymosPowers.id("inside_black_first"), PHASE = JaymosPowers.id("inside_black");

	/** Somebody who's inside: where their body lies, and what's on it, slot by slot. */
	record Away(Future.Return body, List<ItemStack> pack, List<ItemStack> worn) {
		static final Codec<Away> CODEC = RecordCodecBuilder.create(i -> i.group(Future.Return.CODEC.fieldOf("body").forGetter(Away::body),
			ItemStack.OPTIONAL_CODEC.listOf().fieldOf("pack").forGetter(Away::pack), ItemStack.OPTIONAL_CODEC.listOf().fieldOf("worn").forGetter(Away::worn)).apply(i, Away::new));
	}

	/** On a player: that they're inside. And the last night they went (days of the Overworld's clock). */
	static final AttachmentType<Away> AWAY = AttachmentRegistry.create(JaymosPowers.id("inside_black_away"), b -> b.persistent(Away.CODEC).copyOnDeath());
	static final AttachmentType<Long> WENT = AttachmentRegistry.create(JaymosPowers.id("inside_black_went"), b -> b.persistent(Codec.LONG).copyOnDeath());

	/** One of them, while they're in there. */
	static final class Trip {
		final UUID who;
		/** An operator sent them: it doesn't matter about the sky. */
		boolean sent;
		int ticks, inside = -1;
		boolean hid;
		@Nullable LivingEntity body;
		/** Where they woke, over where their body lies. */
		@Nullable Vec3 woke;
		final List<LivingEntity> hosts = new ArrayList<>();
		final List<Mob> guards = new ArrayList<>();
		@Nullable PaleDrake drake;
		@Nullable BlockPos spot;
		final int[] struck = new int[CHAINS];
		int blow;

		Trip(UUID who, boolean sent) {
			this.who = who;
			this.sent = sent;
		}

		int left() {
			int left = 0;
			for (int blows : this.struck) {
				left += blows < BLOWS ? 1 : 0;
			}
			return left;
		}
	}

	static final Map<UUID, Trip> TRIPS = new HashMap<>();
	/** Those just back, and till when nothing touches them (server ticks). */
	private static final Map<UUID, Integer> BACK = new HashMap<>();
	/** Those whose death is going ahead after all, and since when (server ticks): as soon as their own game has caught up with where they are, since nothing can touch them before. */
	static final Map<UUID, Integer> DYING = new HashMap<>();
	private static final int CAUGHT_UP = 100;

	private InsideBlack() {
	}

	static void register() {
		PaleDrake.register();
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("inside_black"), com.jaymospowers.power.web.reef.PaleLand.CODEC);
		// (once Downed has let a death through, and before it's rolled on, their symbiote makes its blob of it, or anything is made of the body)
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(Downed.lastPhase(), PHASE);
		for (String after : List.of("mortality", "web_symbiote_life", "wounds_killing_blow", "downed_lie", "chrono_cheat_death", "blast_gib")) {
			ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(PHASE, JaymosPowers.id(after));
		}
		ServerLivingEntityEvents.ALLOW_DEATH.register(PHASE, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || !wakes(player, source, amount)) {
				return true;
			}
			falls(player, false);
			return false;
		});
		// (and dying in there is dying out here, before anything else has its say)
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(FIRST, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || !player.hasAttached(AWAY) || DYING.containsKey(player.getUUID())) {
				return true;
			}
			player.setHealth(1.0F);
			Trip trip = TRIPS.get(player.getUUID());
			if (trip != null) {
				trip.ticks = LONGEST * 2;
			}
			return false;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || source.is(DamageTypes.GENERIC_KILL)) {
				return true;
			}
			Trip trip = TRIPS.get(player.getUUID());
			return DYING.containsKey(player.getUUID()) && player.level().getServer().getTickCount() - DYING.get(player.getUUID()) < 2 ? false : (trip == null || trip.inside >= 0 && trip.ticks < LONGEST && !(player.getVehicle() instanceof PaleDrake)) && BACK.getOrDefault(player.getUUID(), 0) <= player.level().getServer().getTickCount();
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> level.dimension() == where && level.getBlockState(pos).is(Blocks.IRON_CHAIN) ? heaves(player, pos) : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> level.dimension() == where && hand == InteractionHand.MAIN_HAND && level.getBlockState(hit.getBlockPos()).is(Blocks.IRON_CHAIN) ? heaves(player, hit.getBlockPos())
			: InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> level.dimension() != where || player.isCreative());
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(entity instanceof PaleDrake drake) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer by && hand == InteractionHand.MAIN_HAND) {
				climbs(by, drake);
			}
			return InteractionResult.SUCCESS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Trip trip = TRIPS.remove(handler.player.getUUID());
			if (trip != null) {
				// (so that it isn't saved with them; they wake in their body when they're back)
				handler.player.stopRiding();
				clears(server, trip);
			}
			BACK.remove(handler.player.getUUID());
			DYING.remove(handler.player.getUUID());
		});
		ServerTickEvents.END_SERVER_TICK.register(InsideBlack::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TRIPS.clear();
			BACK.clear();
			DYING.clear();
		});
	}

	// ---------------------------------------------------------------- going in

	/** Whether {@code player}, dying of {@code source}, wakes in there instead. */
	static boolean wakes(ServerPlayer player, DamageSource source, float amount) {
		MinecraftServer server = player.level().getServer();
		return BlackShell.here(server) && !player.hasAttached(AWAY) && !DYING.containsKey(player.getUUID()) && !player.isCreative() && !player.isSpectator() && server.getLevel(where) != null
			&& player.getAttachedOrElse(WENT, Long.MIN_VALUE) != night(server) && deep(player) && !source.is(DamageTypes.GENERIC_KILL) && !source.is(DamageTypes.FELL_OUT_OF_WORLD) && !source.is(DamageTypes.OUTSIDE_BORDER)
			// (there has to be a body to go back to)
			&& !Dismember.headless(player) && !Dismember.cleft(player) && !BlastGore.gibs(player, source, amount);
	}

	static boolean deep(ServerPlayer player) {
		return WebSymbiote.isBonded(player) && WebSymbiote.state(player).bond() >= BOND && !WebSymbioteBond.dormant(player);
	}

	private static long night(MinecraftServer server) {
		// (a night begins at noon, so that it's one night till the next day's)
		return Math.floorDiv(server.overworld().getOverworldClockTime() - 6000L, 24000L);
	}

	/** {@code player} goes dark where they are. Their body stays; they're on their way in. */
	static void falls(ServerPlayer player, boolean sent) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		player.closeContainer();
		player.stopRiding();
		if (Downed.isDowned(player)) {
			Downed.undo(level, player);
		}
		player.setHealth(1.0F);
		player.clearFire();
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		player.setAttached(AWAY, strip(player));
		if (!sent) {
			player.setAttached(WENT, night(server));
		}
		Trip trip = new Trip(player.getUUID(), sent);
		trip.hid = player.isInvisible();
		TRIPS.put(player.getUUID(), trip);
		player.setInvisible(true);
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, LATEST + 20, 0, false, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, LATEST + 20, 0, false, false, false));
		lies(server, player, trip);
		Vec3 at = player.position();
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 3.0F, BLACK, 120);
		level.sendParticles(MagicFx.wisp(BLACK, 1.4F), at.x, at.y + 0.5, at.z, 20, 0.5, 0.3, 0.5, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.0F, 0.5F);
		ServerLevel in = server.getLevel(where);
		if (in != null) {
			keep(in, at);
		}
	}

	/** Everything {@code player} has on them, taken off them. */
	private static Away strip(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		List<ItemStack> pack = new ArrayList<>();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			pack.add(inventory.getItem(i).copy());
		}
		List<ItemStack> worn = new ArrayList<>();
		for (ItemStack stack : Baubles.worn(player)) {
			worn.add(stack.copy());
		}
		inventory.clearContent();
		Baubles.setWorn(player, List.of());
		return new Away(new Future.Return(player.level().dimension(), player.position(), player.getYRot(), 0.0F), pack, worn);
	}

	/** It's all back on them, slot by slot. What they picked up in there isn't. */
	private static void dress(ServerPlayer player, Away away) {
		Inventory inventory = player.getInventory();
		player.closeContainer();
		inventory.clearContent();
		for (int i = 0; i < away.pack().size(); i++) {
			ItemStack stack = away.pack().get(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (i < inventory.getContainerSize()) {
				inventory.setItem(i, stack.copy());
			} else {
				inventory.placeItemBackInInventory(stack.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		Baubles.setWorn(player, away.worn().stream().map(ItemStack::copy).toList());
		player.inventoryMenu.broadcastChanges();
	}

	/** The body of whoever {@code trip} is lies where it fell, if it isn't there. */
	private static void lies(MinecraftServer server, ServerPlayer player, Trip trip) {
		Away away = player.getAttached(AWAY);
		ServerLevel level = away == null ? null : server.getLevel(away.body().dimension());
		if (level == null || trip.body != null && !trip.body.isRemoved() || !level.isPositionEntityTicking(BlockPos.containing(away.body().pos()))) {
			return;
		}
		CompoundTag face = KingdomsCompat.call("PastFolk", "of", new Class<?>[] {ServerPlayer.class}, null, player) instanceof CompoundTag theirs ? theirs : new CompoundTag();
		LivingEntity body = Unburied.figure(level, away.body().pos(), away.body().yaw(), player.getUUID(), face);
		if (body == null) {
			return;
		}
		body.setPose(Pose.SLEEPING);
		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			int at = slot.getIndex(Inventory.INVENTORY_SIZE);
			if (at < away.pack().size() && body instanceof Mob mob) {
				mob.setItemSlot(slot, away.pack().get(at).copy());
				mob.setDropChance(slot, 0.0F);
			}
		}
		trip.body = body;
	}

	static void keep(ServerLevel in, Vec3 at) {
		in.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 3);
	}

	/** The top of the land at {@code x}, {@code z}: what there is to stand on, trees aside. */
	static double ground(ServerLevel level, double x, double z) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		return Loaded.made(level, bx, bz) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : level.getMinY();
	}

	// ---------------------------------------------------------------- in there

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.hasAttached(AWAY) && !TRIPS.containsKey(player.getUUID())) {
				// (they left the game in there)
				out(player, true);
			}
		}
		for (UUID who : List.copyOf(DYING.keySet())) {
			dies(server, who);
		}
		if (TRIPS.isEmpty()) {
			return;
		}
		for (Trip trip : List.copyOf(TRIPS.values())) {
			ServerPlayer player = server.getPlayerList().getPlayer(trip.who);
			if (player == null || !player.hasAttached(AWAY)) {
				TRIPS.remove(trip.who);
				clears(server, trip);
				continue;
			}
			trip.ticks++;
			if (trip.ticks % 20 == 0) {
				lies(server, player, trip);
			}
			if (trip.inside < 0) {
				waits(server, player, trip);
			} else {
				inside(server, player, trip);
			}
		}
	}

	/** {@code who} dies where their body lies, as they would have. */
	private static void dies(MinecraftServer server, UUID who) {
		ServerPlayer player = server.getPlayerList().getPlayer(who);
		if (player == null || !player.isAlive()) {
			DYING.remove(who);
			return;
		}
		player.setDeltaMovement(Vec3.ZERO);
		int since = server.getTickCount() - DYING.get(who);
		if (since < 2 || since < CAUGHT_UP && (player.isChangingDimension() || !player.connection.hasClientLoaded())) {
			return;
		}
		try {
			player.removeEffect(MobEffects.BLINDNESS);
			Downed.letDie(player.level(), player, null);
		} finally {
			DYING.remove(who);
		}
	}

	/** In the dark, till there's land to wake on. */
	private static void waits(MinecraftServer server, ServerPlayer player, Trip trip) {
		Away away = player.getAttached(AWAY);
		ServerLevel in = server.getLevel(where);
		if (in == null || trip.ticks > LONGEST) {
			out(player, in != null);
			return;
		}
		Vec3 at = away.body().pos();
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.setAirSupply(player.getMaxAirSupply());
		if (player.position().distanceToSqr(at) > 0.01) {
			player.teleportTo(at.x, at.y, at.z);
		}
		if (trip.ticks % 20 == 0) {
			keep(in, at);
			player.level().playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.5F);
		}
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		if (trip.ticks >= SOONEST && (Loaded.made(in, x - 20, z - 20, x + 20, z + 20) || trip.ticks >= LATEST)) {
			arrives(in, player, trip);
		}
	}

	private static void arrives(ServerLevel in, ServerPlayer player, Trip trip) {
		Vec3 at = player.position();
		in.getChunk(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4);
		double y = ground(in, at.x, at.z);
		if (y <= in.getMinY() + 1) {
			// (no land here at all: a little of it, to stand on)
			y = 90.0;
			floor(in, BlockPos.containing(at.x, y, at.z), 4);
		}
		Vec3 woke = new Vec3(at.x, y, at.z);
		trip.woke = woke;
		trip.inside = 0;
		player.teleportTo(in, woke.x, woke.y + 0.05, woke.z, Set.of(), player.getYRot(), 0.0F, true);
		player.setInvisible(trip.hid);
		player.removeEffect(MobEffects.BLINDNESS);
		player.removeEffect(MobEffects.DARKNESS);
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, false));
		Wounds.healAll(player);
		player.setHealth(player.getMaxHealth());
		Wounds.reconcile(player);
		in.playSound(null, woke.x, woke.y, woke.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 2.0F, 0.5F);
		MagicFx.ring(in, woke.add(0.0, 0.2, 0.0), 8.0F, PALE);
		wakesWith(in, player, trip);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.inside_black.woke").withStyle(ChatFormatting.WHITE));
	}

	/** Those who wore it before. */
	private static void wakesWith(ServerLevel in, ServerPlayer player, Trip trip) {
		RandomSource random = in.getRandom();
		int many = FEWEST + random.nextInt(MOST - FEWEST + 1);
		List<BlackDead.One> known = BlackDead.all(in.getServer(), player.getUUID(), BlackDead.One::wore);
		double turn = random.nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < many; i++) {
			double angle = turn + Math.PI * 2.0 * i / many;
			double x = trip.woke.x + Math.cos(angle) * 3.2, z = trip.woke.z + Math.sin(angle) * 3.2;
			Vec3 at = new Vec3(x, Math.abs(ground(in, x, z) - trip.woke.y) > 6.0 ? trip.woke.y : ground(in, x, z), z);
			float yaw = (float) (angle * Mth.RAD_TO_DEG) + 90.0F;
			BlackDead.One one = i < known.size() ? known.get(i) : null;
			LivingEntity host = one == null ? Unburied.figure(in, at, yaw, null, new CompoundTag()) : Unburied.figure(in, at, yaw, one.player(), one.face());
			if (host != null) {
				trip.hosts.add(host);
				MagicFx.ring(in, at.add(0.0, 0.1, 0.0), 1.6F, PALE);
			}
		}
	}

	private static void inside(MinecraftServer server, ServerPlayer player, Trip trip) {
		ServerLevel in = server.getLevel(where);
		if (in == null || player.level() != in || !trip.sent && !BlackShell.here(server)) {
			// (something else took them out of it; or the sky's broken, and nobody he takes dies of it)
			out(player, true);
			return;
		}
		trip.inside++;
		if (trip.ticks >= LONGEST * 2 || trip.inside >= LONGEST && !(player.getVehicle() instanceof PaleDrake)) {
			out(player, false);
			return;
		}
		if (trip.inside == LATE || trip.inside == LAST) {
			player.sendOverlayMessage(Component.translatable(trip.inside == LATE ? "message.jaymospowers.inside_black.late" : "message.jaymospowers.inside_black.last").withStyle(ChatFormatting.GRAY));
			player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0, false, false, false));
		}
		if (trip.inside > LATE && trip.inside % (trip.inside > LAST ? 20 : 40) == 0) {
			in.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 1.0F, 0.5F);
		}
		if (trip.drake == null) {
			if (trip.inside % 10 == 0) {
				chained(in, trip, trip.inside >= 200);
			}
			if (trip.drake != null) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.inside_black.drake").withStyle(ChatFormatting.WHITE));
			}
		} else if (trip.drake.isRemoved()) {
			trip.drake = null;
		} else if (trip.inside % 40 == 0 && !(player.getVehicle() instanceof PaleDrake)) {
			// (a pale light over it, to be found by)
			Vec3 over = trip.drake.position();
			MagicFx.beam(in, over.add(0.0, 2.0, 0.0), over.add(0.0, 90.0, 0.0), 0.35F, PALE, 44);
		}
		if (trip.drake != null && trip.inside % 20 == 0) {
			// (however short they see, it and what's under it on the way are there)
			keep(in, trip.drake.position());
		}
		for (int i = 0; i < trip.hosts.size(); i++) {
			host(in, player, trip, trip.hosts.get(i), i);
		}
	}

	/** One of those who woke with them: at whatever's near to be fought, then at the chains, and else beside them. */
	private static void host(ServerLevel in, ServerPlayer player, Trip trip, LivingEntity host, int which) {
		if (host.isRemoved()) {
			return;
		}
		if (host.position().distanceToSqr(player.position()) > 48.0 * 48.0 || player.getVehicle() instanceof PaleDrake) {
			if (player.getVehicle() instanceof PaleDrake) {
				// (they stand and watch them go)
				turn(host, player.position());
				return;
			}
			Vec3 beside = player.position().add(Math.cos(which * 2.0) * 3.0, 0.0, Math.sin(which * 2.0) * 3.0);
			host.setPos(beside.x, ground(in, beside.x, beside.z), beside.z);
		}
		LivingEntity foe = null;
		double near = SEES * SEES;
		for (Mob guard : trip.guards) {
			double d = guard.isAlive() ? guard.distanceToSqr(host) : Double.MAX_VALUE;
			if (d < near && guard.distanceToSqr(player) < SEES * SEES) {
				near = d;
				foe = guard;
			}
		}
		if (foe == null && player.getLastHurtByMob() instanceof Mob other && other.isAlive() && other.level() == in && other.distanceToSqr(host) < SEES * SEES) {
			foe = other;
		}
		boolean now = (trip.inside + which * 5) % BLOW_EVERY == 0;
		if (foe != null) {
			if (goes(in, host, foe.position(), REACH) && now) {
				host.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				foe.hurtServer(in, host instanceof Mob mob ? in.damageSources().mobAttack(mob) : in.damageSources().generic(), BLOW);
				in.sendParticles(MagicFx.wisp(PALE, 1.0F), foe.getX(), foe.getY() + foe.getBbHeight() * 0.6, foe.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
			}
			return;
		}
		int chain = trip.spot == null || player.position().distanceToSqr(Vec3.atCenterOf(trip.spot)) > SEES * SEES ? -1 : chain(trip, which);
		if (chain >= 0) {
			Vec3 at = Vec3.atBottomCenterOf(trip.spot.relative(way(chain), LINK_TO - 1).relative(way(chain).getClockWise(), which % 2 == 0 ? 1 : -1));
			if (goes(in, host, at, 0.6)) {
				turn(host, Vec3.atCenterOf(trip.spot.relative(way(chain), LINK_TO - 1)));
				if (now && trip.inside % (BLOW_EVERY * 2) < BLOW_EVERY) {
					host.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					strikes(in, trip, chain, trip.spot.relative(way(chain), LINK_TO - 1).above());
				}
			}
			return;
		}
		double angle = which * Math.PI * 2.0 / Math.max(1, trip.hosts.size()) + 0.7;
		goes(in, host, player.position().add(Math.cos(angle) * 2.8, 0.0, Math.sin(angle) * 2.8), 1.2);
		if (trip.inside % 12 == which) {
			in.sendParticles(MagicFx.wisp(PALE, 0.8F), host.getX(), host.getY() + 1.0, host.getZ(), 1, 0.2, 0.5, 0.2, 0.005);
		}
	}

	/** The {@code which}th of the chains that are left, going round; -1 for none. */
	private static int chain(Trip trip, int which) {
		for (int i = 0; i < CHAINS; i++) {
			if (trip.struck[(which + i) % CHAINS] < BLOWS) {
				return (which + i) % CHAINS;
			}
		}
		return -1;
	}

	/** {@code host} takes a step toward {@code to} over the land. True once they're within {@code near} of it. */
	private static boolean goes(ServerLevel in, LivingEntity host, Vec3 to, double near) {
		Vec3 way = to.subtract(host.position()).multiply(1.0, 0.0, 1.0);
		double left = way.length();
		if (left <= near) {
			turn(host, to);
			return true;
		}
		Vec3 step = way.scale(Math.min(left, left > 8.0 ? PACE * 1.5 : PACE) / left);
		double x = host.getX() + step.x, z = host.getZ() + step.z, ground = ground(in, x, z);
		double y = ground <= in.getMinY() ? host.getY() : host.getY() + Mth.clamp(ground - host.getY(), -0.6, 0.45);
		host.setPos(x, y, z);
		turn(host, to);
		return false;
	}

	private static void turn(LivingEntity host, Vec3 to) {
		float yaw = (float) (Mth.atan2(to.z - host.getZ(), to.x - host.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		host.setYRot(Mth.rotLerp(0.4F, host.getYRot(), yaw));
		host.setYHeadRot(host.getYRot());
		host.setYBodyRot(host.getYRot());
	}

	// ---------------------------------------------------------------- the drake

	/** Which way the {@code chain}th chain runs from it (it lies facing north). */
	static Direction way(int chain) {
		return switch (chain) {
			case 0 -> Direction.EAST;
			case 1 -> Direction.WEST;
			default -> Direction.SOUTH;
		};
	}

	/** It's chained down on the levellest ground there is at about the right distance, as soon as there's any; {@code any} if it can't be helped. */
	private static void chained(ServerLevel in, Trip trip, boolean any) {
		Vec3 woke = trip.woke;
		BlockPos best = null;
		int rough = Integer.MAX_VALUE;
		RandomSource random = in.getRandom();
		for (int i = 0; i < 12; i++) {
			double angle = Math.PI * 2.0 * i / 12.0, far = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
			int x = Mth.floor(woke.x + Math.cos(angle) * far), z = Mth.floor(woke.z + Math.sin(angle) * far);
			if (!Loaded.made(in, x - ROUND, z - ROUND, x + ROUND, z + ROUND)) {
				keep(in, new Vec3(x, 0.0, z));
				continue;
			}
			int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
			for (int dx = -ROUND; dx <= ROUND; dx += 3) {
				for (int dz = -ROUND; dz <= ROUND; dz += 3) {
					int y = in.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
					low = Math.min(low, y);
					high = Math.max(high, y);
				}
			}
			if (low > in.getMinY() + 2 && high - low < rough) {
				rough = high - low;
				best = new BlockPos(x, in.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			}
		}
		if (best == null || rough > 6 && !any) {
			if (!any) {
				return;
			}
			if (best == null) {
				best = BlockPos.containing(woke.x + NEAREST, woke.y, woke.z);
				in.getChunk(best.getX() >> 4, best.getZ() >> 4);
			}
		}
		chains(in, trip, best);
	}

	/** The drake, its chains and its guards, at {@code spot}. */
	static void chains(ServerLevel in, Trip trip, BlockPos spot) {
		floor(in, spot, ROUND);
		BlockState link = Blocks.IRON_CHAIN.defaultBlockState(), post = Blocks.DIORITE_WALL.defaultBlockState();
		for (int chain = 0; chain < CHAINS; chain++) {
			Direction way = way(chain);
			for (int i = LINK_FROM; i <= LINK_TO; i++) {
				in.setBlock(spot.relative(way, i).above(), link.setValue(RotatedPillarBlock.AXIS, way.getAxis()), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
			for (int y = 0; y < 3; y++) {
				in.setBlock(spot.relative(way, LINK_TO + 1).above(y), post, Block.UPDATE_ALL);
			}
			trip.struck[chain] = 0;
		}
		PaleDrake drake = new PaleDrake(PaleDrake.TYPE, in);
		drake.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 180.0F, 0.0F);
		drake.setYHeadRot(180.0F);
		drake.setYBodyRot(180.0F);
		if (!in.addFreshEntity(drake)) {
			return;
		}
		trip.drake = drake;
		trip.spot = spot;
		RandomSource random = in.getRandom();
		for (int i = 0; i < GUARDS; i++) {
			Zombie guard = EntityTypes.ZOMBIE.create(in, EntitySpawnReason.EVENT);
			if (guard == null) {
				continue;
			}
			double angle = Math.PI * 2.0 * (i + 0.5) / GUARDS;
			guard.snapTo(spot.getX() + 0.5 + Math.cos(angle) * 5.0, spot.getY(), spot.getZ() + 0.5 + Math.sin(angle) * 5.0, random.nextFloat() * 360.0F, 0.0F);
			guard.setBaby(false);
			guard.addTag(GUARD);
			var scale = guard.getAttribute(Attributes.SCALE);
			if (scale != null) {
				scale.setBaseValue(1.2);
			}
			if (in.addFreshEntity(guard)) {
				WebInhabit.inhabit(in, guard);
				trip.guards.add(guard);
			}
		}
	}

	/** A level round of pale ground, {@code round} blocks out, with its top under {@code at} and nothing over it. */
	private static void floor(ServerLevel in, BlockPos at, int round) {
		BlockState moss = Blocks.PALE_MOSS_BLOCK.defaultBlockState(), stone = Blocks.CALCITE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
		for (int dx = -round; dx <= round; dx++) {
			for (int dz = -round; dz <= round; dz++) {
				if (dx * dx + dz * dz > round * round + round) {
					continue;
				}
				for (int y = -4; y < 9; y++) {
					BlockPos pos = at.offset(dx, y, dz);
					BlockState was = in.getBlockState(pos);
					if (y >= 0 ? !was.isAir() : y == -1 || was.isAir()) {
						in.setBlock(pos, y >= 0 ? air : y == -1 ? moss : stone, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
		}
	}

	/** {@code player} has struck the chain at {@code pos}, or pulled at it. */
	private static InteractionResult heaves(Player player, BlockPos pos) {
		if (!(player instanceof ServerPlayer by) || !(player.level() instanceof ServerLevel in)) {
			// (so that the server hears of it)
			return InteractionResult.SUCCESS;
		}
		Trip trip = at(pos);
		if (trip != null && in.getServer().getTickCount() - trip.blow >= 7) {
			trip.blow = in.getServer().getTickCount();
			for (int chain = 0; chain < CHAINS; chain++) {
				Direction way = way(chain);
				for (int i = LINK_FROM; i <= LINK_TO; i++) {
					if (trip.spot.relative(way, i).above().equals(pos)) {
						by.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
						strikes(in, trip, chain, pos);
						return InteractionResult.SUCCESS;
					}
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** Whose drake is chained by {@code pos}. */
	private static @Nullable Trip at(BlockPos pos) {
		for (Trip trip : TRIPS.values()) {
			if (trip.spot != null && trip.spot.distSqr(pos) <= (LINK_TO + 2) * (LINK_TO + 2)) {
				return trip;
			}
		}
		return null;
	}

	/** One blow on the {@code chain}th of them; the last one breaks it. */
	static void strikes(ServerLevel in, Trip trip, int chain, BlockPos pos) {
		if (trip.struck[chain] >= BLOWS) {
			return;
		}
		trip.struck[chain]++;
		Vec3 at = Vec3.atCenterOf(pos);
		if (trip.struck[chain] < BLOWS) {
			in.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 1.4F, 0.6F + trip.struck[chain] * 0.08F);
			in.sendParticles(MagicFx.wisp(PALE, 0.8F), at.x, at.y, at.z, 5, 0.2, 0.2, 0.2, 0.03);
			return;
		}
		Direction way = way(chain);
		for (int i = LINK_FROM; i <= LINK_TO; i++) {
			in.setBlock(trip.spot.relative(way, i).above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		MagicFx.shardBurst(in, at, 10, 4.0F, 0.6F, 0xB9BCC8, 30);
		in.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
		in.playSound(null, at.x, at.y, at.z, SoundEvents.PHANTOM_HURT, SoundSource.NEUTRAL, 2.0F, 0.5F);
		if (trip.left() == 0 && trip.drake != null) {
			trip.drake.freed();
			MagicFx.ring(in, trip.drake.position().add(0.0, 0.2, 0.0), 12.0F, PALE);
			in.playSound(null, at.x, at.y, at.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.NEUTRAL, 2.0F, 1.3F);
			if (in.getServer().getPlayerList().getPlayer(trip.who) instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.inside_black.free").withStyle(ChatFormatting.WHITE));
			}
		}
	}

	/** Every chain of {@code player}'s drake breaks (operators). */
	static boolean frees(ServerPlayer player) {
		Trip trip = TRIPS.get(player.getUUID());
		if (trip == null || trip.drake == null || trip.spot == null || !(player.level() instanceof ServerLevel in)) {
			return false;
		}
		for (int chain = 0; chain < CHAINS; chain++) {
			while (trip.struck[chain] < BLOWS) {
				strikes(in, trip, chain, trip.spot.relative(way(chain), LINK_FROM).above());
			}
		}
		return true;
	}

	private static void climbs(ServerPlayer player, PaleDrake drake) {
		Trip trip = TRIPS.get(player.getUUID());
		if (trip == null || trip.drake != drake || trip.woke == null) {
			return;
		}
		if (trip.left() > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.inside_black.chained").withStyle(ChatFormatting.GRAY));
		} else {
			drake.takes(player, trip.woke);
		}
	}

	// ---------------------------------------------------------------- and out

	/** The drake has brought {@code player} back to where their body lies. */
	static void home(ServerPlayer player) {
		if (player.hasAttached(AWAY)) {
			out(player, true);
		} else {
			player.stopRiding();
		}
	}

	/** {@code player} is in their own body again with all that was on it: alive, or to die as they would have. */
	static void out(ServerPlayer player, boolean alive) {
		MinecraftServer server = player.level().getServer();
		Trip trip = TRIPS.remove(player.getUUID());
		Away away = player.removeAttached(AWAY);
		player.stopRiding();
		if (trip != null) {
			player.setInvisible(trip.hid);
			clears(server, trip);
		}
		if (away == null) {
			return;
		}
		player.removeEffect(MobEffects.BLINDNESS);
		player.removeEffect(MobEffects.DARKNESS);
		if (Downed.isDowned(player)) {
			Downed.undo(player.level(), player);
		}
		ServerLevel to = server.getLevel(away.body().dimension());
		Vec3 at = to == null ? Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos()) : away.body().pos();
		ServerLevel level = to == null ? server.overworld() : to;
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		player.clearFire();
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), away.body().yaw(), 0.0F, true);
		dress(player, away);
		if (!alive) {
			player.setHealth(1.0F);
			player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, CAUGHT_UP + 20, 0, false, false, false));
			DYING.put(player.getUUID(), server.getTickCount());
			return;
		}
		Wounds.healAll(player);
		player.setHealth(Math.min(WAKES_WITH, player.getMaxHealth()));
		Wounds.reconcile(player);
		BACK.put(player.getUUID(), server.getTickCount() + GRACE);
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, false));
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), 5.0F, PALE);
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 2.4F, BLACK, 50);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.0F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.inside_black.home").withStyle(ChatFormatting.WHITE));
	}

	/** Everything that was there for {@code trip} goes. */
	private static void clears(MinecraftServer server, Trip trip) {
		if (trip.body != null) {
			trip.body.discard();
		}
		trip.hosts.forEach(Entity::discard);
		trip.guards.forEach(Entity::discard);
		if (trip.drake != null) {
			trip.drake.ejectPassengers();
			trip.drake.discard();
		}
		ServerLevel in = server.getLevel(where);
		if (in != null && trip.spot != null) {
			for (int chain = 0; chain < CHAINS; chain++) {
				for (int i = LINK_FROM; i <= LINK_TO + 1; i++) {
					for (int y = 0; y < 3; y++) {
						BlockPos pos = trip.spot.relative(way(chain), i).above(y);
						if (Loaded.made(in, pos) && !in.getBlockState(pos).isAir()) {
							in.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
						}
					}
				}
			}
		}
	}
}
