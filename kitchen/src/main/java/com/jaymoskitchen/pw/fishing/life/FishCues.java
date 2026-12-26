package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What you see and hear of the fish's life at the top of the water: rings that spread and fade ({@link #RING}), bubbles bursting,
 * spray, silt off the bed, a soft bloop. A few a tick at most ({@link #A_TICK}), so a big lake never fills with rings. Adapted from
 * Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
public final class FishCues {
	/** A ring lying flat on the water; its x speed is how wide it spreads (blocks across). */
	public static final SimpleParticleType RING = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("fish_ring"),
		FabricParticleTypes.simple(true));
	/** The dark patch over a big school. Never sent: each client makes its own from the fish it sees. */
	public static final SimpleParticleType SHADE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("fish_shade"),
		FabricParticleTypes.simple(true));
	/** How far these are sent (blocks), and the most gulps, nips and bubbles in one tick. */
	private static final double SEEN = 48.0;
	private static final int A_TICK = 4;

	private static long tick = Long.MIN_VALUE;
	private static int spent;

	private FishCues() {
	}

	/** Loads the class (and so registers the ring). */
	static void init() {
	}

	/** Takes one of this tick's cues; false when they are used up. */
	private static boolean take(ServerLevel level) {
		if (tick != level.getGameTime()) {
			tick = level.getGameTime();
			spent = 0;
		}
		return spent++ < A_TICK;
	}

	private static void send(ServerLevel level, ParticleOptions type, double x, double y, double z, int count, double dx, double dy,
		double dz, double speed) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(x, y, z) < SEEN * SEEN) {
				level.sendParticles(player, type, true, false, x, y, z, count, dx, dy, dz, speed);
			}
		}
	}

	private static void sound(ServerLevel level, Vec3 at, double y, float volume, float pitch) {
		level.playSound(null, at.x, y, at.z, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.NEUTRAL, volume, pitch);
	}

	/** A ring spreading on the water, {@code size} blocks across at its widest. */
	static void ring(ServerLevel level, double x, double surface, double z, double size) {
		// a count of none makes the speeds the particle's own numbers
		send(level, RING, x, surface + 0.02, z, 0, size, 0.0, 0.0, 1.0);
	}

	/** A mouth breaking the water: a ring, a bloop, a bubble or two; a first gulp is bigger than the sips after it. */
	static void gulp(ServerLevel level, Vec3 mouth, double surface, float size, boolean first) {
		if (!take(level)) {
			return;
		}
		RandomSource random = level.getRandom();
		ring(level, mouth.x, surface, mouth.z, (first ? 0.7 : 0.45) + (first ? 0.3 : 0.2) * size + random.nextDouble() * 0.15);
		send(level, ParticleTypes.BUBBLE_POP, mouth.x, surface + 0.02, mouth.z, 1 + random.nextInt(first ? 3 : 2), 0.07, 0.0, 0.07, 0.0);
		sound(level, mouth, surface, first ? 0.5F : 0.3F, 1.55F - 0.25F * Math.min(size, 2.0F) + random.nextFloat() * 0.25F);
	}

	/** A nip at food floating on the water. */
	static void nip(ServerLevel level, ItemEntity food, double surface, float size) {
		crumbs(level, food);
		if (Double.isNaN(surface) || !take(level)) {
			return;
		}
		RandomSource random = level.getRandom();
		ring(level, food.getX(), surface, food.getZ(), 0.5 + 0.24 * size + random.nextDouble() * 0.16);
		send(level, ParticleTypes.SPLASH, food.getX(), surface + 0.05, food.getZ(), 2 + random.nextInt(2), 0.06, 0.0, 0.06, 0.05);
		sound(level, food.position(), surface, 0.35F, 1.7F - 0.3F * Math.min(size, 2.0F) + random.nextFloat() * 0.2F);
	}

	/** Crumbs coming off {@code food}. */
	static void crumbs(ServerLevel level, ItemEntity food) {
		send(level, new ItemParticleOption(ParticleTypes.ITEM, food.getItem().getItem()),
			food.getX(), food.getY() + 0.1, food.getZ(), 2, 0.08, 0.02, 0.08, 0.02);
	}

	/** A peck at the bed: a puff of its silt, and a bubble or two setting off up. */
	static void peck(ServerLevel level, Vec3 mouth, double floor) {
		BlockState bed = level.getBlockState(BlockPos.containing(mouth.x, floor - 0.5, mouth.z));
		if (bed.getRenderShape() != RenderShape.INVISIBLE) {
			send(level, new BlockParticleOption(ParticleTypes.BLOCK, bed), mouth.x, floor + 0.08, mouth.z, 5, 0.15, 0.04, 0.15, 0.05);
		}
		send(level, ParticleTypes.BUBBLE_COLUMN_UP, mouth.x, mouth.y + 0.1, mouth.z, 0, 0.0, 0.07, 0.0, 1.0);
	}

	/** Bubbles from a fish below bursting at the top. */
	static void bubbles(ServerLevel level, double x, double surface, double z) {
		if (!take(level)) {
			return;
		}
		RandomSource random = level.getRandom();
		send(level, ParticleTypes.BUBBLE_POP, x, surface + 0.02, z, 2 + random.nextInt(3), 0.18, 0.0, 0.18, 0.0);
		if (random.nextBoolean()) {
			ring(level, x, surface, z, 0.5 + random.nextDouble() * 0.2);
		}
		sound(level, new Vec3(x, surface, z), surface, 0.2F, 1.6F + random.nextFloat() * 0.3F);
	}

	/** A fish breaking out of the water, or falling back in. */
	static void leap(ServerLevel level, Vec3 at, double surface, float size, boolean out) {
		ring(level, at.x, surface, at.z, (out ? 1.1 : 1.4) + (out ? 0.5 : 0.7) * size);
		send(level, ParticleTypes.SPLASH, at.x, surface + 0.05, at.z, 6 + (int) (5 * size), 0.15 * size, 0.0, 0.15 * size, 0.1);
		level.playSound(null, at.x, surface, at.z, out ? SoundEvents.FISH_SWIM : SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL,
			out ? 0.7F : 0.25F, 1.3F - 0.15F * Math.min(size, 2.0F));
	}
}
