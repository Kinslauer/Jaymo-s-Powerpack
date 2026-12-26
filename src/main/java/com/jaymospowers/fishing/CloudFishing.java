package com.jaymospowers.fishing;

import com.jaymospowers.aether.AercloudBlock;
import com.jaymospowers.aether.cloudsea.CloudSea;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.wind.aether.WindAether;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Fishing the clouds (Andy's ocean picks, 2026-12-26: "cast off an Aether island into the clouds for fish that live nowhere
 * else"). Between the Aether's islands, and down in the Cloud Sea, the open air is a sea of its own to a few kinds of fish
 * ({@link CloudFish}): schools of them swim by round and under the islands. A hook cast over the edge of an island (or off an
 * airship or a steam town) with only air under it runs out {@link #HANG} blocks of line below the angler and hangs there in a
 * wisp of cloud, or catches in any cloud it falls through on the way, and those fish come to its bait as others do to a hook
 * in the water ({@link FishBites}). Any rod will do. No fish of the water comes to it, nor these to one in water.
 */
public final class CloudFishing {
	/** How far under the angler's feet the hook hangs (blocks), and the open air it needs under it there. */
	static final double HANG = 9.0;
	static final int OPEN_UNDER = 4;
	/** Ticks between the wisps of cloud round a hanging hook. */
	private static final int WISP_EVERY = 12;

	/** How often (ticks) each player up there is looked at, the chance a school comes by then, and the most cloud fish near them. */
	private static final int COME_EVERY = 160;
	private static final float COMES = 0.55F;
	private static final int MOST_NEAR = 14;
	private static final double NEAR = 56.0;
	/** How far off (blocks) a school comes in, and how far under the player. */
	private static final double COME_MIN = 18.0, COME_MAX = 32.0;
	private static final int UNDER_LEAST = 3, UNDER_MORE = 9;
	/** The kinds, by how often each comes (and in a thunderstorm). */
	private static final Species[] KINDS = {Species.CLOUD_DACE, Species.GALE_CHAR, Species.THUNDERJACK};
	private static final int[] FAIR = {9, 4, 1}, STORM = {5, 4, 5};

	private CloudFishing() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(CloudFishing::tick);
	}

	/** Whether {@code pos} is in the open sky the cloud fish live in: the Aether's or the Cloud Sea's, and no water or lava there. */
	public static boolean sky(Level level, BlockPos pos) {
		ResourceKey<Level> realm = Stacked.realm(level, pos.getY());
		return (realm == WindAether.AETHER || realm == CloudSea.REALM) && level.getFluidState(pos).isEmpty();
	}

	/** Air or soft cloud: nothing a fish or a hook stops at. */
	static boolean open(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() || cloud(state) || state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
	}

	private static boolean cloud(BlockState state) {
		return state.getBlock() instanceof AercloudBlock cloud && cloud.soft();
	}

	private static boolean inCloud(Level level, BlockPos pos) {
		return cloud(level.getBlockState(pos)) || cloud(level.getBlockState(pos.below()));
	}

	/** Whether {@code hook} hangs in the sky and can be fished: over open air as far down as it goes, or caught in a cloud. */
	public static boolean holds(FishingHook hook) {
		Player owner = hook.getPlayerOwner();
		Level level = hook.level();
		BlockPos pos = hook.blockPosition();
		if (owner == null || !sky(level, pos)) {
			return false;
		}
		if (inCloud(level, pos)) {
			return true;
		}
		if (hook.getY() > owner.getY() - HANG + 0.75) {
			return false;
		}
		for (int i = 0; i < OPEN_UNDER; i++) {
			if (!open(level, pos.below(i))) {
				return false;
			}
		}
		return true;
	}

	/** After the hook's own tick (both sides): one that has run out its line hangs there, and one in a cloud sinks slowly through it. */
	public static void tick(FishingHook hook) {
		if (hook.getHookedIn() != null || !holds(hook)) {
			return;
		}
		Vec3 v = hook.getDeltaMovement();
		double depth = hook.getPlayerOwner().getY() - HANG;
		if (hook.getY() < depth) {
			// (drawn up as the angler climbs, and never below its line)
			hook.setPos(hook.getX(), Math.min(depth, hook.getY() + 0.25), hook.getZ());
		}
		hook.setDeltaMovement(v.x * 0.6, hook.getY() <= depth + 0.05 ? 0.0 : v.y * 0.3, v.z * 0.6);
		if (hook.level() instanceof ServerLevel level && hook.tickCount % WISP_EVERY == 0) {
			level.sendParticles(ParticleTypes.CLOUD, hook.getX(), hook.getY() - 0.1, hook.getZ(), 2, 0.35, 0.08, 0.35, 0.002);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % COME_EVERY != 71) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isSpectator() && player.getRandom().nextFloat() < COMES && sky(player.level(), player.blockPosition())) {
				come(player.level(), player);
			}
		}
	}

	/** A school comes by {@code player}, out in the open air a little below: how many fish. */
	public static int come(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		if (level.getEntitiesOfClass(CloudFish.class, player.getBoundingBox().inflate(NEAR), Entity::isAlive).size() >= MOST_NEAR) {
			return 0;
		}
		int[] odds = level.isThundering() ? STORM : FAIR;
		int roll = random.nextInt(odds[0] + odds[1] + odds[2]), k = 0;
		while (roll >= odds[k]) {
			roll -= odds[k++];
		}
		Species sp = KINDS[k];
		Vec3 look = player.getLookAngle();
		for (int tries = 0; tries < 16; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = Mth.nextDouble(random, COME_MIN, COME_MAX);
			// (out of sight where it can: only the last tries take a spot in view)
			if (tries < 10 && Math.cos(a) * look.x + Math.sin(a) * look.z > 0.3) {
				continue;
			}
			BlockPos at = BlockPos.containing(player.getX() + Math.cos(a) * d, player.getY() - UNDER_LEAST - random.nextInt(UNDER_MORE + 1), player.getZ() + Math.sin(a) * d);
			if (level.isPositionEntityTicking(at) && roomy(level, at)) {
				return school(level, sp, at, random);
			}
		}
		return 0;
	}

	/** Open sky for a couple of blocks every way. */
	private static boolean roomy(ServerLevel level, BlockPos at) {
		for (BlockPos p : List.of(at, at.above(2), at.below(3), at.north(3), at.south(3), at.east(3), at.west(3))) {
			if (!sky(level, p) || !open(level, p)) {
				return false;
			}
		}
		return true;
	}

	private static int school(ServerLevel level, Species sp, BlockPos at, RandomSource random) {
		EntityType<?> type = FishSpecies.type(sp);
		int out = 0, count = Mth.nextInt(random, sp.schoolMin, sp.schoolMax);
		for (int i = 0; type != null && i < count; i++) {
			if (!(type.create(level, EntitySpawnReason.EVENT) instanceof CloudFish fish)) {
				return out;
			}
			double x = at.getX() + 0.5 + (random.nextDouble() - 0.5) * 4.0, y = at.getY() + 0.5 + (random.nextDouble() - 0.5) * 2.0,
				z = at.getZ() + 0.5 + (random.nextDouble() - 0.5) * 4.0;
			fish.snapTo(x, y, z, random.nextFloat() * 360.0F, 0.0F);
			fish.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			if (level.addFreshEntity(fish)) {
				out++;
			}
		}
		if (out > 0) {
			level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 14, 1.6, 0.8, 1.6, 0.01);
		}
		return out;
	}

	/** The soft puff of a fish at the hook, in place of a splash. */
	static void puff(ServerLevel level, Vec3 at, int count) {
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, count, 0.25, 0.1, 0.25, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOL_STEP, SoundSource.NEUTRAL, 0.7F, 1.5F);
	}
}
