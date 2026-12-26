package com.jaymoskitchen.pw.fishing.life;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * How a fish is swum by hand when its own swimming is too slow or too vague for what it does (a rise to the top, a dart, a nip at
 * bread): its way set each tick and moved by its own physics, never through a bank. And where the water's top and bed are over and
 * under it. Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
final class Swim {
	private Swim() {
	}

	/** Swims {@code fish} by {@code step} this tick, turning toward the way it goes at most {@code turn} degrees. */
	static void step(Mob fish, Vec3 step, float turn) {
		fish.getNavigation().stop();
		fish.setDeltaMovement(step);
		if (step.horizontalDistanceSqr() > 1.0E-5) {
			face(fish, yawOf(step), turn);
		}
	}

	/** As {@link #step}, and slants it with the way it goes: nose up rising, down diving. */
	static void glide(Mob fish, Vec3 step, float turn) {
		step(fish, step, turn);
		if (step.lengthSqr() > 1.0E-6) {
			FishMind.tilt(fish, pitchOf(step));
		}
	}

	/** The pitch of a fish going {@code way} (down is plus), gentler when it goes nearly straight up or down on the spot. */
	static float pitchOf(Vec3 way) {
		return (float) (-Mth.atan2(way.y, Math.max(way.horizontalDistance(), 0.035)) * Mth.RAD_TO_DEG);
	}

	static void face(Mob fish, float yaw, float turn) {
		float now = Mth.approachDegrees(fish.getYRot(), yaw, turn);
		fish.setYRot(now);
		fish.setYBodyRot(now);
		fish.setYHeadRot(now);
	}

	static float yawOf(Vec3 way) {
		return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	/** The way a fish faces at {@code yaw}, level. */
	static Vec3 ahead(float yaw) {
		float radians = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(radians), 0.0, Mth.cos(radians));
	}

	/** How big a fish is beside a cod: its rings and splashes grow with it. */
	static float size(Mob fish) {
		return Mth.clamp(fish.getBbWidth() / 0.5F, 0.6F, 2.5F);
	}

	/** The front of its body, halfway up. */
	static Vec3 mouth(Mob fish) {
		return middle(fish).add(ahead(fish.getYRot()).scale(fish.getBbWidth() * 0.5));
	}

	static Vec3 middle(Mob fish) {
		return fish.position().add(0.0, fish.getBbHeight() * 0.5, 0.0);
	}

	static boolean water(Level level, Vec3 at) {
		return level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER);
	}

	/**
	 * The height of the water's top over {@code at}, when it lies at most {@code reach} blocks up through water alone and has open
	 * air over it (no lily pad, ice or block); NaN otherwise.
	 */
	static double surface(Level level, Vec3 at, int reach) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable();
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			return Double.NaN;
		}
		for (int up = 0; up <= reach; up++) {
			BlockPos above = pos.above();
			if (!level.getFluidState(above).is(FluidTags.WATER)) {
				boolean open = level.getBlockState(above).getCollisionShape(level, above).isEmpty();
				return open ? pos.getY() + level.getFluidState(pos).getHeight(level, pos) : Double.NaN;
			}
			pos.move(Direction.UP);
		}
		return Double.NaN;
	}

	/** The top of the bed under {@code at} within {@code reach} blocks of water, NaN when there is none that near. */
	static double floor(Level level, Vec3 at, int reach) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable();
		for (int down = 0; down <= reach; down++) {
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				return Double.NaN;
			}
			BlockPos below = pos.below();
			if (!level.getFluidState(below).is(FluidTags.WATER)) {
				BlockState bed = level.getBlockState(below);
				return bed.getCollisionShape(level, below).isEmpty() ? Double.NaN : pos.getY();
			}
			pos.move(Direction.DOWN);
		}
		return Double.NaN;
	}
}
