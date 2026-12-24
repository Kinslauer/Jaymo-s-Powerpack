package com.jaymoskingdoms.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Steering at speed on Solmeri flight ({@code SolmeriFlight}): ported from baranhan's Viltrumite Flight (its FlightSteering and
 * FlightTurn, with its default settings; All Rights Reserved, ported with the author's written leave). Cruising, you don't
 * snap to where you look: your heading turns toward it at {@link #CRUISE_TURN} degrees a second, slower ({@link #SONIC_TURN})
 * the faster you go, and a hard turn bleeds off a little speed.
 */
final class SolmeriSteering {
	/** Degrees a second the heading turns, from cruising to full throttle. */
	static final float CRUISE_TURN = 140.0F, SONIC_TURN = 110.0F;
	/** How far toward the lagging heading you fly (0: where you look; 1: the heading). */
	static final float CURVE = 0.15F;
	/** A hard turn slows you by up to this share; how fast a turn (degrees a second) counts as hard; seconds to feel it and to
	 * recover. */
	static final float SLOW_MOST = 0.14F, SLOW_RATE = 300.0F, SLOW_ATTACK = 0.1F, SLOW_RECOVER = 0.6F;
	/** The heading never lags more than this far behind (radians). */
	static final double MAX_LAG = Math.toRadians(90.0);

	private @Nullable Vec3 heading, prevLook;
	private float slowdown;
	private int lastTick = Integer.MIN_VALUE;

	/** The velocity for flying toward {@code look} at {@code speed} (blocks a tick), at {@code throttle}, on tick {@code tick}. */
	Vec3 velocity(Vec3 look, double speed, float throttle, int tick) {
		if (tick != this.lastTick + 1) {
			this.heading = null;
			this.prevLook = null;
			this.slowdown = 0.0F;
		}
		this.lastTick = tick;
		if (speed < 1.0E-4) {
			this.heading = null;
			return look.scale(speed);
		}
		Vec3 dir = curve(look, throttle);
		float rate = this.prevLook == null ? 0.0F : (float)Math.toDegrees(angle(this.prevLook, look)) * 20.0F;
		this.prevLook = look;
		this.slowdown = stepSlowdown(this.slowdown, rate, 0.05F);
		return dir.scale(speed * (1.0 - SLOW_MOST * this.slowdown));
	}

	private Vec3 curve(Vec3 desired, float throttle) {
		if (this.heading == null) {
			this.heading = desired;
			return desired;
		}
		float t = Mth.clamp((throttle - 0.35F) / 0.65F, 0.0F, 1.0F);
		double step = Math.toRadians(Mth.lerp(t, CRUISE_TURN, SONIC_TURN)) / 20.0;
		Vec3 next = rotateTowards(this.heading, desired, step);
		double lag = angle(next, desired);
		if (lag > MAX_LAG) {
			next = rotateTowards(next, desired, lag - MAX_LAG);
			lag = MAX_LAG;
		}
		this.heading = next;
		return rotateTowards(desired, next, lag * CURVE);
	}

	private static float stepSlowdown(float current, float degreesPerSecond, float dt) {
		float target = (float)Math.tanh(Math.abs(degreesPerSecond) / SLOW_RATE);
		float seconds = target > current ? SLOW_ATTACK : SLOW_RECOVER;
		return current + (target - current) * (1.0F - (float)Math.exp(-dt / seconds));
	}

	static Vec3 rotateTowards(Vec3 from, Vec3 to, double most) {
		double dot = Mth.clamp(from.dot(to), -1.0, 1.0);
		double angle = Math.acos(dot);
		if (angle <= most || angle < 1.0E-6) {
			return to;
		}
		double t = most / angle, sin = Math.sin(angle);
		if (sin < 1.0E-4) {
			// straight back: turn about any axis across it
			Vec3 ref = Math.abs(from.y) < 0.99 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
			Vec3 axis = ref.subtract(from.scale(from.dot(ref))).normalize();
			double c = Math.cos(most), s = Math.sin(most);
			return from.scale(c).add(axis.cross(from).scale(s)).add(axis.scale(axis.dot(from) * (1.0 - c))).normalize();
		}
		double a = Math.sin((1.0 - t) * angle) / sin, b = Math.sin(t * angle) / sin;
		return from.scale(a).add(to.scale(b)).normalize();
	}

	static double angle(Vec3 a, Vec3 b) {
		return Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0));
	}
}
