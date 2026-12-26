package com.jaymospowers.power.zfighter.pod;

/**
 * How a ship flies, for every ship and both places it is flown (the climb and the crossing). Andy picked full drift
 * (2026-12-26): "Cut the engine and you keep sliding, so you can turn round and shoot behind you." So a ship has a way of its
 * own, apart from where its nose points: the engine pushes that way round toward the nose, and with the engine off nothing does.
 * The nose has weight: it swings up to its rate and eases onto where the pilot looks, quickest at about half of cruise
 * ({@link Feel#still}, {@link Feel#fast}), and the ship leans into the turn.
 * <p>
 * Plain numbers and no Minecraft, so the feel can be run and measured on its own. Yaw grows to the left (toward +x with +z
 * ahead), pitch grows upward, both in degrees; speeds are blocks a tick.
 */
public final class ShipHandling {
	/**
	 * One kind of ship's feel.
	 *
	 * @param turn the nose's fastest swing (degrees a tick), at half of cruise
	 * @param pitchTurn the same, up and down
	 * @param swing how fast it reaches that rate (degrees a tick, a tick)
	 * @param still the share of {@code turn} left standing still
	 * @param fast the share left at twice cruise and over
	 * @param bank how far it leans at its fastest swing (degrees)
	 * @param push how fast the engine gains or loses speed along the nose (blocks a tick, a tick)
	 * @param boostPush the same with the boost burning
	 * @param kick the speed the boost gives the moment it lights
	 * @param grip how fast the engine kills a slide sideways (blocks a tick, a tick)
	 * @param boostGrip the same with the boost burning
	 * @param brake how fast the brakes stop it, whichever way it goes
	 * @param bleed how fast a coasting ship loses what it has over cruise
	 */
	public record Feel(double turn, double pitchTurn, double swing, double still, double fast, double bank, double push, double boostPush, double kick,
		double grip, double boostGrip, double brake, double bleed) {
	}

	/** The pod Andy builds: middling in everything. */
	public static final Feel POD = new Feel(5.4, 4.2, 0.8, 0.8, 0.5, 38.0, 0.07, 0.25, 0.9, 0.045, 0.12, 0.12, 0.010);

	/** The share of the way left to the look that the nose tries to cover each tick: it slows into where you look. */
	static final double EASE = 0.25;
	/** The share of what a coasting ship has over cruise it loses a tick, when that is more than its own bleed. */
	static final double BLEED_SHARE = 0.008;
	/** How quickly the lean follows the turn (share a tick). */
	static final double LEAN_EASE = 0.18;

	public final Feel feel;
	public double yaw, pitch, yawRate, pitchRate, bank;
	/** What damage does to it: how hard it pulls to the left (less than 0: the right; degrees a tick at cruise), and the share of its turning it keeps. */
	public double pull, turning = 1.0;
	/** Where the ship is going (blocks a tick), whatever its nose does. */
	public double vx, vy, vz;

	public ShipHandling(Feel feel) {
		this.feel = feel;
	}

	/** The nose's direction, by axis (0 to 2). */
	public double nose(int axis) {
		double y = Math.toRadians(this.yaw), p = Math.toRadians(this.pitch);
		return switch (axis) {
			case 0 -> Math.sin(y) * Math.cos(p);
			case 1 -> Math.sin(p);
			default -> Math.cos(y) * Math.cos(p);
		};
	}

	/** How fast the ship goes, whichever way. */
	public double speed() {
		return Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
	}

	/** The share of its best turning a ship has at {@code pace} times its cruise: best at half, less standing still or flat out. */
	public double nimble(double pace) {
		if (pace < 0.5) {
			return mix(this.feel.still, 1.0, pace / 0.5);
		}
		// (halfway between best and flat out at cruise)
		return pace < 2.0 ? mix(1.0, this.feel.fast, (pace - 0.5) / 1.5) : this.feel.fast;
	}

	/** One tick of the nose swinging toward ({@code wantYaw}, {@code wantPitch}), no steeper than {@code steepest}; {@code cruise} is its cruising speed. */
	public void steer(double wantYaw, double wantPitch, double steepest, double cruise) {
		double pace = speed() / Math.max(0.01, cruise), nimble = nimble(pace) * this.turning, drag = this.pull * Math.min(1.0, pace);
		double most = this.feel.turn * nimble, mostUp = this.feel.pitchTurn * nimble;
		double off = wrap(wantYaw - this.yaw), offUp = clamp(wantPitch, -steepest, steepest) - this.pitch;
		this.yawRate = toward(this.yawRate, clamp(off * EASE, -most, most), this.feel.swing);
		this.pitchRate = toward(this.pitchRate, clamp(offUp * EASE, -mostUp, mostUp), this.feel.swing);
		this.yaw = wrap(this.yaw + this.yawRate + drag);
		this.pitch = clamp(this.pitch + this.pitchRate, -steepest, steepest);
		// near straight up a turn is a spin on the spot, so it leans less
		double level = Math.cos(Math.toRadians(this.pitch));
		this.bank += ((this.yawRate + drag) / this.feel.turn * this.feel.bank * level - this.bank) * LEAN_EASE;
	}

	/**
	 * One tick of the engine: toward {@code top} along the nose by {@code push}, and what goes sideways killed by {@code grip}
	 * (0: a slide held under boost, so it only adds to the way you go). Never past {@code top}, or what it was doing if that was more.
	 */
	public void engine(double top, double push, double grip) {
		double fx = nose(0), fy = nose(1), fz = nose(2), was = speed();
		double along = this.vx * fx + this.vy * fy + this.vz * fz;
		double sx = this.vx - fx * along, sy = this.vy - fy * along, sz = this.vz - fz * along;
		double side = Math.sqrt(sx * sx + sy * sy + sz * sz);
		double keep = side < 1.0E-6 ? 0.0 : Math.max(0.0, 1.0 - grip / side);
		along += clamp(top - along, -push, push);
		this.vx = fx * along + sx * keep;
		this.vy = fy * along + sy * keep;
		this.vz = fz * along + sz * keep;
		limit(Math.max(top, was));
	}

	/** The boost lighting: a shove along the nose at once, up to {@code top}. */
	public void kick(double top) {
		double was = speed();
		this.vx += nose(0) * this.feel.kick;
		this.vy += nose(1) * this.feel.kick;
		this.vz += nose(2) * this.feel.kick;
		limit(Math.max(top, was));
	}

	/** One tick with the engine cut: it goes on as it was, only losing what it has over {@code cruise} little by little. */
	public void coast(double cruise) {
		double now = speed();
		if (now > cruise) {
			// (far over it, sooner)
			scale(Math.max(cruise, now - Math.max(this.feel.bleed, (now - cruise) * BLEED_SHARE)) / now);
		}
	}

	/** One tick of the brakes, down to {@code floor}. */
	public void brake(double floor) {
		double now = speed();
		if (now > floor) {
			scale(Math.max(floor, now - this.feel.brake) / now);
		}
	}

	/** Loses all but {@code share} of its speed (a knock). */
	public void scale(double share) {
		this.vx *= share;
		this.vy *= share;
		this.vz *= share;
	}

	private void limit(double most) {
		double now = speed();
		if (now > most && now > 1.0E-6) {
			scale(most / now);
		}
	}

	private static double toward(double now, double want, double step) {
		return now + clamp(want - now, -step, step);
	}

	private static double mix(double a, double b, double share) {
		return a + (b - a) * share;
	}

	private static double clamp(double v, double low, double high) {
		return Math.max(low, Math.min(high, v));
	}

	private static double wrap(double degrees) {
		double d = degrees % 360.0;
		return d >= 180.0 ? d - 360.0 : d < -180.0 ? d + 360.0 : d;
	}
}
