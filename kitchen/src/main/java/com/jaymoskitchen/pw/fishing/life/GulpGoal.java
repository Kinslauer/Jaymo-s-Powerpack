package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * A fish rises to gulp at the top and takes its time there, as a carp does on a warm evening: up at a slant until its back is at
 * the surface, nose up for a few seconds, drifting and turning a little and sipping again and again, its mouth breaking the water
 * each time in a ring; then it sinks back and turns down. Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
final class GulpGoal extends Goal {
	/** On average a fish gulps once in this many ticks at a liveliness of 1, and not again for this long (ticks, up to twice it). */
	private static final int EVERY = 1500, REST = 600;
	/** How deep it may be to rise (blocks), how fast it comes up, and for how long it tries (ticks). */
	private static final int REACH = 4, RISE_MOST = 120;
	private static final double RISE = 0.045;
	/** How long it hangs at the top (ticks, and up to this many more); between sips; and one sip, up and back. */
	private static final int HOLD = 70, HOLD_MORE = 90, SIP_EVERY = 14, SIP_MORE = 12, SIP = 6;
	private static final double SIP_UP = 0.07, DRIFT = 0.004;
	/** How far it wanders off its heading (degrees a tick), its slant while it hangs, and its nod with each sip. */
	private static final float WANDER = 1.2F, HOLD_TILT = 32.0F, SIP_NOD = 10.0F;
	/** The going back: first tail first, nose still up; then it turns down and swims off (ticks). */
	private static final int SINK = 14, DIVE = 22;

	private enum Phase { RISE, HOLD, SINK, DIVE, DONE }

	private final Mob fish;
	private Phase phase = Phase.DONE;
	private Vec3 target = Vec3.ZERO;
	private double surface;
	private int ticks, hold, nextSip;
	private float drift;

	GulpGoal(Mob fish) {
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
		if (now < mind.nextGulp || mind.startled(now) || !fish.isInWater() || !FishMind.free(fish) || !FishLife.watched(level, fish.position())) {
			return false;
		}
		surface = Swim.surface(level, fish.position(), REACH);
		if (Double.isNaN(surface)) {
			return false;
		}
		Vec3 ahead = Swim.ahead(fish.getYRot()).scale(0.6 + fish.getRandom().nextDouble() * 0.6);
		target = new Vec3(fish.getX() + ahead.x, rest(), fish.getZ() + ahead.z);
		if (!Swim.water(level, target.add(0.0, fish.getBbHeight() * 0.5, 0.0))) {
			target = new Vec3(fish.getX(), rest(), fish.getZ());
		}
		return true;
	}

	/** Where its feet are while it hangs with its back at the top. */
	private double rest() {
		return surface - fish.getBbHeight() + 0.03;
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
		next(Phase.RISE);
	}

	private void next(Phase to) {
		phase = to;
		ticks = 0;
	}

	@Override
	public void tick() {
		ticks++;
		switch (phase) {
			case RISE -> rise();
			case HOLD -> hold();
			case SINK -> {
				double down = Swim.water(fish.level(), fish.position().subtract(0.0, 0.3, 0.0)) ? -0.025 : 0.0;
				Swim.step(fish, Swim.ahead(fish.getYRot()).scale(-0.008).add(0.0, down, 0.0), 0.0F);
				FishMind.tilt(fish, -HOLD_TILT * (1.0F - ticks / (float) SINK));
				if (ticks >= SINK) {
					next(Phase.DIVE);
				}
			}
			case DIVE -> {
				double down = Swim.water(fish.level(), fish.position().subtract(0.0, 0.5, 0.0)) ? -0.05 : 0.0;
				Swim.glide(fish, Swim.ahead(fish.getYRot()).scale(0.03 + 0.03 * ticks / DIVE).add(0.0, down, 0.0), 5.0F);
				if (ticks >= DIVE) {
					next(Phase.DONE);
				}
			}
			case DONE -> {
			}
		}
	}

	private void rise() {
		Vec3 off = target.subtract(fish.position());
		double distance = off.length();
		if (distance < 0.08 || fish.getY() >= target.y - 0.02) {
			FishCues.gulp((ServerLevel) fish.level(), Swim.mouth(fish), surface, Swim.size(fish), true);
			hold = HOLD + fish.getRandom().nextInt(HOLD_MORE);
			nextSip = SIP_EVERY + fish.getRandom().nextInt(SIP_MORE);
			drift = fish.getRandom().nextBoolean() ? WANDER : -WANDER;
			next(Phase.HOLD);
		} else if (ticks > RISE_MOST) {
			next(Phase.DONE);
		} else {
			// slower as it nears the top: it comes up gently
			double speed = Math.min(RISE, Math.max(0.015, distance * 0.12));
			Swim.glide(fish, off.scale(Math.min(speed, distance) / distance), 6.0F);
		}
	}

	private void hold() {
		ServerLevel level = (ServerLevel) fish.level();
		int sip = ticks - (nextSip - SIP);
		double lift = 0.0;
		float nod = 0.0F;
		if (sip >= 0 && sip < SIP) {
			float wave = Mth.sin(sip / (float) SIP * Mth.PI);
			lift = SIP_UP * wave;
			nod = SIP_NOD * wave;
			if (sip == SIP / 2) {
				FishCues.gulp(level, Swim.mouth(fish), surface, Swim.size(fish), false);
			}
		} else if (sip >= SIP) {
			nextSip = ticks + SIP_EVERY + fish.getRandom().nextInt(SIP_MORE);
		}
		if (fish.getRandom().nextInt(40) == 0) {
			drift = -drift;
		}
		float yaw = fish.getYRot() + drift;
		Vec3 on = Swim.ahead(yaw).scale(DRIFT);
		if (!Swim.water(level, Swim.middle(fish).add(on))) {
			on = Vec3.ZERO;
			drift = -drift;
		}
		Swim.step(fish, on.add(0.0, Mth.clamp(rest() + lift - fish.getY(), -0.05, 0.05), 0.0), 0.0F);
		Swim.face(fish, yaw, WANDER);
		FishMind.tilt(fish, -(HOLD_TILT + nod));
		if (ticks >= hold) {
			next(Phase.SINK);
		}
	}

	@Override
	public void stop() {
		FishMind.of(fish).nextGulp = fish.level().getGameTime() + REST + fish.getRandom().nextInt(REST);
		phase = Phase.DONE;
		FishMind.tilt(fish, 0.0F);
	}
}
