package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fish up on the bank by the water's edge flops its way back in: the game has it flop on the spot at random, and it dies there a
 * step from the water. It only turns its flops toward the nearest water in reach.
 */
final class StrandedGoal extends Goal {
	/** How far off water may be (blocks), how often it looks for it (ticks), and what each tick in the air adds to its way there. */
	private static final int REACH = 3, LOOK_EVERY = 10;
	private static final double PUSH = 0.03, FASTEST = 0.16;

	private final Mob fish;
	private @Nullable BlockPos water;
	private int look;

	StrandedGoal(Mob fish) {
		this.fish = fish;
		setFlags(EnumSet.noneOf(Flag.class));
	}

	@Override
	public boolean canUse() {
		if (!ashore() || !FishMind.free(fish)) {
			return false;
		}
		water = nearest();
		return water != null;
	}

	@Override
	public boolean canContinueToUse() {
		return water != null && ashore() && FishMind.free(fish);
	}

	/** Out of the water with land under it, not water: on a flop it's a little up in the air more often than not, and a leaping fish isn't ashore. */
	private boolean ashore() {
		if (fish.isInWater()) {
			return false;
		}
		BlockPos at = fish.blockPosition();
		for (int down = 0; down <= 2; down++) {
			BlockPos p = at.below(down);
			if (!fish.level().getFluidState(p).isEmpty()) {
				return false;
			}
			if (!fish.level().getBlockState(p).getCollisionShape(fish.level(), p).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		look = 0;
	}

	@Override
	public void tick() {
		if (++look % LOOK_EVERY == 0) {
			water = nearest();
		}
		if (water == null) {
			return;
		}
		Vec3 to = Vec3.atCenterOf(water).subtract(fish.position()).multiply(1.0, 0.0, 1.0), way = fish.getDeltaMovement();
		if (to.horizontalDistanceSqr() > 0.01 && way.horizontalDistance() < FASTEST) {
			fish.setDeltaMovement(way.add(to.normalize().scale(PUSH)));
		}
	}

	private @Nullable BlockPos nearest() {
		BlockPos at = fish.blockPosition(), best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-REACH, -2, -REACH), at.offset(REACH, 0, REACH))) {
			double distance = p.distToCenterSqr(fish.position());
			if (distance < bestDistance && fish.level().getFluidState(p).is(FluidTags.WATER) && fish.level().getBlockState(p.above()).getCollisionShape(fish.level(), p.above()).isEmpty()) {
				best = p.immutable();
				bestDistance = distance;
			}
		}
		return best;
	}

	@Override
	public void stop() {
		water = null;
	}
}
