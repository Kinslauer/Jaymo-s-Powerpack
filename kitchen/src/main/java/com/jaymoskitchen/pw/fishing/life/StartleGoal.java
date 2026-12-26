package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A fright: someone running along the bank, a splash, a hook dropped in among them. Every fish it reaches darts off away from it,
 * each at its own slant, fast at first and slowing, for about a second, so a school bursts apart and then gathers again. It takes
 * the place of the game's own way for fish, which is to flee anyone they see. Adapted from Hands On Fishing by Pocky (MIT,
 * licenses/hands-on-fishing).
 */
final class StartleGoal extends Goal {
	/** Fastest at the start, slowest at the end of the dart, blocks a tick. */
	private static final double FAST = 0.42, SLOW = 0.1;
	/** A fish darted lately is not darted again this soon (ticks from the last start). */
	private static final int CALM = 50;
	/** How long a dart lasts (ticks, and up to this many more), and how far off straight away they scatter (degrees). */
	private static final int DART = 18, DART_MORE = 8;
	private static final float SPREAD = 50.0F;

	private final Mob fish;
	private Vec3 away = Vec3.ZERO;
	private long from;
	private int bumps;

	StartleGoal(Mob fish) {
		this.fish = fish;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	/** Frightens every fish within {@code radius} of {@code from}. */
	static void at(ServerLevel level, Vec3 from, double radius) {
		for (AbstractFish fish : level.getEntitiesOfClass(AbstractFish.class, new AABB(from, from).inflate(radius),
			f -> FishMind.lives(f) && !FedSpots.tame(f) && f.isInWater() && f.distanceToSqr(from) <= radius * radius)) {
			FishMind mind = FishMind.of(fish);
			long now = level.getGameTime();
			if (now - mind.lastStartle < CALM || !FishMind.free(fish)) {
				continue;
			}
			mind.startledUntil = now + DART + fish.getRandom().nextInt(DART_MORE);
			mind.startledFrom = from;
			mind.startleTurn = (fish.getRandom().nextFloat() * 2.0F - 1.0F) * SPREAD;
			mind.lastStartle = now;
		}
	}

	@Override
	public boolean canUse() {
		return FishMind.of(fish).startled(fish.level().getGameTime()) && fish.isInWater() && FishMind.free(fish);
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		FishMind mind = FishMind.of(fish);
		Vec3 off = fish.position().subtract(mind.startledFrom).multiply(1.0, 0.0, 1.0);
		float yaw = off.lengthSqr() < 1.0E-4 ? fish.getRandom().nextFloat() * 360.0F : Swim.yawOf(off);
		away = Swim.ahead(yaw + mind.startleTurn);
		from = fish.level().getGameTime();
		bumps = 0;
	}

	@Override
	public void tick() {
		FishMind mind = FishMind.of(fish);
		float done = Mth.clamp((float) (fish.level().getGameTime() - from) / Math.max(1L, mind.startledUntil - from), 0.0F, 1.0F);
		double speed = Mth.lerp(done * done, FAST, SLOW);
		if (fish.horizontalCollision && bumps < 4) {
			// a bank ahead: it swerves along it instead of pressing into it
			bumps++;
			away = Swim.ahead(Swim.yawOf(away) + (bumps % 2 == 0 ? -80.0F : 80.0F));
		}
		// down where the water lets it, never up out of it
		double down = Swim.water(fish.level(), fish.position().add(away.scale(0.8)).subtract(0.0, 0.6, 0.0)) ? -0.25 : 0.0;
		Swim.glide(fish, away.add(0.0, down, 0.0).normalize().scale(speed), 40.0F);
	}

	@Override
	public void stop() {
		FishMind.tilt(fish, 0.0F);
	}
}
