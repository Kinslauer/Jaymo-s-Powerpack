package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * A bottom feeder noses down to the bed and grubs there: every peck stirs a puff of silt and sends bubbles up, and the bubbles of
 * the peck before burst at the top over it, the sign an angler looks for. Adapted from Hands On Fishing by Pocky (MIT,
 * licenses/hands-on-fishing).
 */
final class GrubGoal extends Goal {
	/** On average a bottom feeder grubs once in this many ticks at a liveliness of 1, and not again for this long. */
	private static final int EVERY = 1100, REST = 600;
	/** How far down the bed may be and how far up the top (blocks), how fast it goes down, and for how long it tries (ticks). */
	private static final int REACH = 6, TOP = 10, DOWN_MOST = 120;
	private static final double DOWN = 0.05;
	/** How long it grubs (ticks, and up to this many more), between pecks, and how long a peck pushes in. */
	private static final int GRUB = 70, GRUB_MORE = 60, PECK_EVERY = 14, PECK = 3;
	private static final float NOSE_DOWN = 40.0F;

	private enum Phase { DOWN, GRUB, DONE }

	private final Mob fish;
	private Phase phase = Phase.DONE;
	private Vec3 target = Vec3.ZERO;
	private double floor;
	private int ticks, grubFor, pecks;

	GrubGoal(Mob fish) {
		this.fish = fish;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		if (!(fish.level() instanceof ServerLevel level) || fish.getRandom().nextFloat() >= Liveliness.of(level) / reducedTickDelay(EVERY)) {
			return false;
		}
		FishMind mind = FishMind.of(fish);
		long now = level.getGameTime();
		if (now < mind.nextGrub || mind.startled(now) || !fish.isInWater() || !FishMind.free(fish) || !FishLife.watched(level, fish.position())) {
			return false;
		}
		// a spot a little ahead, or straight below
		Vec3 middle = Swim.middle(fish);
		Vec3 spot = middle.add(Swim.ahead(fish.getYRot()).scale(0.8 + fish.getRandom().nextDouble() * 0.8));
		floor = Swim.floor(level, spot, REACH);
		if (Double.isNaN(floor)) {
			spot = middle;
			floor = Swim.floor(level, spot, REACH);
		}
		target = new Vec3(spot.x, floor + 0.05, spot.z);
		return !Double.isNaN(floor);
	}

	@Override
	public boolean canContinueToUse() {
		return phase != Phase.DONE && fish.isInWater() && FishMind.free(fish) && !FishMind.of(fish).startled(fish.level().getGameTime());
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		phase = Phase.DOWN;
		ticks = 0;
		pecks = 0;
		grubFor = GRUB + fish.getRandom().nextInt(GRUB_MORE);
	}

	@Override
	public void tick() {
		ticks++;
		if (phase == Phase.DOWN) {
			Vec3 off = target.subtract(fish.position());
			double distance = off.length();
			if (distance < 0.1 || fish.onGround() || fish.verticalCollision && off.y < 0.0) {
				phase = Phase.GRUB;
				ticks = 0;
			} else if (ticks > DOWN_MOST) {
				phase = Phase.DONE;
			} else {
				Swim.glide(fish, off.scale(Math.min(DOWN, distance) / distance), 6.0F);
			}
			return;
		}
		int inPeck = ticks % PECK_EVERY;
		if (inPeck == 0) {
			peck((ServerLevel) fish.level());
		}
		// each peck pushes down and on a little, so it stays nosed into the bed
		Swim.step(fish, inPeck < PECK ? Swim.ahead(fish.getYRot()).scale(0.02).add(0.0, -0.04, 0.0) : Vec3.ZERO, 0.0F);
		FishMind.tilt(fish, NOSE_DOWN);
		if (ticks >= grubFor) {
			phase = Phase.DONE;
		}
	}

	private void peck(ServerLevel level) {
		Vec3 mouth = Swim.mouth(fish);
		FishCues.peck(level, new Vec3(mouth.x, Math.max(floor + 0.05, mouth.y - fish.getBbHeight() * 0.4), mouth.z), floor);
		if (pecks++ > 0) {
			double surface = Swim.surface(level, mouth, TOP);
			if (!Double.isNaN(surface)) {
				FishCues.bubbles(level, mouth.x, surface, mouth.z);
			}
		}
	}

	@Override
	public void stop() {
		FishMind.of(fish).nextGrub = fish.level().getGameTime() + REST + fish.getRandom().nextInt(REST);
		phase = Phase.DONE;
		FishMind.tilt(fish, 0.0F);
	}
}
