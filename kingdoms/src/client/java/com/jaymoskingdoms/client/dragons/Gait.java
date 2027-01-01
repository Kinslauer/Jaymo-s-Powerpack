package com.jaymoskingdoms.client.dragons;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Where a walking body's feet are. A foot on the ground stays on the spot it was put down on, whatever the body over it
 * does; it's picked up in its turn, carried over and put down ahead on whatever ground is there (a step, a slope, a ledge).
 * It walks for a turn on the spot as well, and steps back under the body after a stop. Drawing only: kept by the client,
 * for each body it draws. Lengths are blocks, times ticks.
 */
final class Gait {
	/** The highest ground near {@code y} under a foot {@code wide} out from a spot, or NaN where there's none it could reach. */
	@FunctionalInterface
	interface Ground {
		double top(double x, double y, double z, float wide);
	}

	/** One leg as the body stands: where its foot is set (over the model's own ground), how tall the leg is, how far it reaches either way of a spot {@code ahead} of there, how far out its foot goes. */
	record Home(float x, float z, float tall, float reach, float ahead, float wide) {
	}

	/** Slower than this (blocks a tick, at its feet) it's standing. */
	static final float STILL = 0.012F;
	/** The share of a stride a foot is down for at a walk, and the least at a gallop. */
	static final float DOWN = 0.62F, DOWN_LEAST = 0.22F;
	/** A stride's longest and shortest time for a leg one block tall; they go with the root of its height. */
	static final float SLOWEST = 26.0F, QUICKEST = 8.0F;
	/** How long a standing foot takes to step back under, for a leg one block tall. */
	static final float SETTLE = 6.0F;
	/** How high a foot is carried, and how far off its place a standing foot may rest, of the leg's height. */
	static final float LIFT = 0.2F, LOOSE = 0.14F;
	/** Ticks its feet take to be its own steps' again after the air, a swim or a fall. */
	static final float EASE = 6.0F;
	/** After this many ticks unseen it starts afresh. */
	static final float LOST = 10.0F;

	final int legs;
	/** How high it carries its feet, of the leg's height. */
	float lift = LIFT;
	/** Each foot now, in the model's own space (blocks, before its scale); how far it's turned from the body, and its toes' droop (radians). */
	final float[] x, y, z, turn, droop;
	/** How much of the feet are these steps' (0 to 1), and how far the body settles to reach low ground (model blocks). */
	float weight, sink;
	/** How far the body would have to come down for every foot on the ground to reach it, as last drawn (model blocks). */
	float need;
	/** The ticks since it was last drawn, or less than nothing if it's new; and how each joint that's been moved for the ground is turned for it. */
	float since;
	Quaternionf @Nullable [] moved;
	/** Whether each foot is in the air. */
	final boolean[] up;

	private final double[] atX, atY, atZ, fromX, fromY, fromZ, to;
	private final float[] atTurn, fromTurn, swing, pace, drawn, looked;
	private float phase;
	private double time = Double.NaN, lastX, lastY, lastZ, vx, vz;
	private float lastYaw, spin;

	Gait(int legs) {
		this.legs = legs;
		this.x = new float[legs];
		this.y = new float[legs];
		this.z = new float[legs];
		this.turn = new float[legs];
		this.droop = new float[legs];
		this.atX = new double[legs];
		this.atY = new double[legs];
		this.atZ = new double[legs];
		this.fromX = new double[legs];
		this.fromY = new double[legs];
		this.fromZ = new double[legs];
		this.to = new double[legs];
		this.atTurn = new float[legs];
		this.fromTurn = new float[legs];
		this.swing = new float[legs];
		this.pace = new float[legs];
		this.up = new boolean[legs];
		this.drawn = new float[legs];
		this.looked = new float[legs];
	}

	/** When each leg's turn comes in a stride: two legs in turn; four by corners, the front of each pair just ahead. */
	private float turnOf(int leg) {
		return this.legs < 4 ? leg * 0.5F : switch (leg) {
			case 0 -> 0.0F;
			case 1 -> 0.5F;
			case 2 -> 0.42F;
			default -> 0.92F;
		};
	}

	/**
	 * Moves the feet on to {@code now}. Legs go left, right (or front left, front right, back left, back right).
	 * {@code yaw}: its body's turn (degrees); {@code walking}: its feet are its own to place; {@code rides}: someone's in the
	 * saddle, so its body keeps its height.
	 */
	void update(double now, double px, double py, double pz, float yaw, float scale, Home[] homes, boolean walking, boolean rides, Ground ground) {
		float angle = (180.0F - yaw) * Mth.DEG_TO_RAD, cos = Mth.cos(angle), sin = Mth.sin(angle);
		double dt = now - this.time;
		boolean fresh = !(dt >= 0.0 && dt < LOST) || Math.abs(px - this.lastX) + Math.abs(py - this.lastY) + Math.abs(pz - this.lastZ) > 4.0 * Math.max(1.0, dt);
		if (fresh) {
			this.weight = walking ? 1.0F : 0.0F;
			this.vx = this.vz = this.spin = 0.0F;
			this.sink = this.need = 0.0F;
			dt = 0.0;
		} else if (dt > 0.0) {
			float ease = 1.0F - (float) Math.exp(-dt / 1.5);
			this.vx += ((px - this.lastX) / dt - this.vx) * ease;
			this.vz += ((pz - this.lastZ) / dt - this.vz) * ease;
			this.spin += (float) ((-Mth.wrapDegrees(yaw - this.lastYaw) * Mth.DEG_TO_RAD / dt - this.spin) * ease);
			this.weight = Mth.approach(this.weight, walking ? 1.0F : 0.0F, (float) dt / EASE);
		}
		this.time = now;
		this.since = fresh ? -1.0F : (float) dt;
		this.lastX = px;
		this.lastY = py;
		this.lastZ = pz;
		this.lastYaw = yaw;
		if (fresh || this.weight <= 0.0F) {
			for (int i = 0; i < this.legs; i++) {
				this.up[i] = false;
				this.atX[i] = px + (homes[i].x * cos + homes[i].z * sin) * scale;
				this.atZ[i] = pz + (-homes[i].x * sin + homes[i].z * cos) * scale;
				this.atTurn[i] = angle;
				this.atY[i] = set(i, px, py, pz, homes[i], scale, ground);
			}
		} else if (dt > 0.0) {
			walk((float) dt, px, py, pz, angle, cos, sin, scale, homes, ground);
		}
		for (int i = 0; i < this.legs; i++) {
			double wx, wy, wz;
			float t = this.atTurn[i];
			this.droop[i] = 0.0F;
			if (this.up[i]) {
				float s = this.swing[i], on = s * s * (3.0F - 2.0F * s), arc = 4.0F * s * (1.0F - s);
				double a = this.fromY[i], b = this.atY[i], tall = homes[i].tall * scale;
				wx = Mth.lerp(on, this.fromX[i], this.atX[i]);
				wz = Mth.lerp(on, this.fromZ[i], this.atZ[i]);
				// up over the edge of a step before it goes across, and down off one after
				float rise = b > a ? 1.0F - (1.0F - s) * (1.0F - s) * (1.0F - s) : s * s * s;
				wy = Mth.lerp(rise, a, b) + arc * tall * this.lift;
				t = this.fromTurn[i] + wrap(t - this.fromTurn[i]) * on;
				this.droop[i] = Mth.sin(s * Mth.PI) * (1.0F - s) * 0.9F;
			} else {
				wx = this.atX[i];
				wy = this.atY[i];
				wz = this.atZ[i];
			}
			double dx = (wx - px) / scale, dz = (wz - pz) / scale;
			this.x[i] = (float) (dx * cos - dz * sin);
			this.y[i] = (float) ((wy - py) / scale);
			this.z[i] = (float) (dx * sin + dz * cos);
			this.turn[i] = wrap(t - angle);
		}
		float settle = Mth.clamp(this.need, 0.0F, homes[0].tall * (rides ? 0.2F : 0.45F)) * this.weight;
		// down to low ground soon, up again slowly, so it doesn't bob with each foot
		this.sink += (settle - this.sink) * (1.0F - (float) Math.exp(-dt / (settle > this.sink ? 1.5 : 10.0)));
	}

	private void walk(float dt, double px, double py, double pz, float angle, float cos, float sin, float scale, Home[] homes, Ground ground) {
		float fastest = 0.0F, tall = 0.0F, reach = Float.MAX_VALUE;
		for (Home home : homes) {
			double ox = (home.x * cos + home.z * sin) * scale, oz = (-home.x * sin + home.z * cos) * scale;
			fastest = Math.max(fastest, (float) Math.hypot(this.vx + this.spin * oz, this.vz - this.spin * ox));
			tall = Math.max(tall, home.tall * scale);
			reach = Math.min(reach, home.reach * scale);
		}
		float size = Mth.sqrt(tall);
		boolean moving = fastest > STILL;
		float stride = Mth.clamp(2.0F * reach / (Math.max(fastest, STILL) * DOWN), QUICKEST * size, SLOWEST * size);
		float down = Mth.clamp(2.0F * reach / (Math.max(fastest, STILL) * stride), DOWN_LEAST, DOWN);
		float before = this.phase;
		if (moving) {
			this.phase = (this.phase + dt / stride) % 1.0F;
		}
		int busy = -1;
		for (int i = 0; i < this.legs; i++) {
			if (this.up[i]) {
				busy = i;
			}
		}
		for (int i = 0; i < this.legs; i++) {
			Home home = homes[i];
			double ox = (home.x * cos + home.z * sin) * scale, oz = (-home.x * sin + home.z * cos) * scale;
			double hx = px + ox, hz = pz + oz, mx = this.vx + this.spin * oz, mz = this.vz - this.spin * ox;
			if (!this.up[i]) {
				float on = moving ? home.ahead * scale : 0.0F;
				double off = Math.hypot(this.atX[i] - hx + sin * on, this.atZ[i] - hz + cos * on);
				float mine = (this.phase + turnOf(i)) % 1.0F, was = (before + turnOf(i)) % 1.0F;
				boolean lift;
				if (moving) {
					// its turn has come, or it's been left behind
					lift = mine >= down && (was < down || was > mine || off > reach * 0.5F) || off > reach * 1.3F;
					this.pace[i] = 1.0F / Math.max((1.0F - down) * stride, 2.0F);
				} else {
					// standing: one foot (or a pair across from each other) at a time goes back under it
					float loose = home.tall * scale * LOOSE + this.drawn[i];
					lift = (off > loose || Math.abs(wrap(this.atTurn[i] - angle)) > 0.35F) && (busy < 0 || this.legs == 4 && busy == 3 - i && this.swing[busy] < 0.3F);
					this.pace[i] = 1.0F / (SETTLE * size);
				}
				if (!lift) {
					continue;
				}
				this.up[i] = true;
				busy = i;
				this.swing[i] = 0.0F;
				this.fromX[i] = this.atX[i];
				this.fromY[i] = this.atY[i];
				this.fromZ[i] = this.atZ[i];
				this.fromTurn[i] = this.atTurn[i];
			} else {
				this.swing[i] += dt * this.pace[i];
			}
			if (this.swing[i] >= 1.0F) {
				this.up[i] = false;
				continue;
			}
			// down ahead of its place, so it passes under the hip half way through its time on the ground
			float left = (1.0F - this.swing[i]) / this.pace[i], lead = moving ? Math.min(down * stride * 0.5F, reach / Math.max(fastest, STILL)) : 0.0F;
			float ahead = moving ? home.ahead * scale * Math.min(fastest * down * stride * 0.5F / reach, 1.0F) : 0.0F;
			double tx = hx - sin * ahead + mx * (left + lead), tz = hz - cos * ahead + mz * (left + lead);
			// the spot is let go of as the foot comes down, so it doesn't swerve at the end
			double hold = this.swing[i] < 0.05F ? 1.0 : Math.min(1.0, dt * this.pace[i] * 3.0 / Math.max(1.0F - this.swing[i], 0.05F));
			this.atX[i] += (tx - this.atX[i]) * hold;
			this.atZ[i] += (tz - this.atZ[i]) * hold;
			this.atTurn[i] += wrap(angle + this.spin * (left + lead) - this.atTurn[i]) * (float) hold;
			// the ground is looked up once a tick
			this.looked[i] += dt;
			if (this.swing[i] < 0.05F || this.looked[i] >= 1.0F) {
				this.looked[i] = 0.0F;
				this.to[i] = set(i, px, py, pz, home, scale, ground);
			}
			double y = this.to[i];
			this.atY[i] += (y - this.atY[i]) * (this.swing[i] < 0.05F ? 1.0 : Math.min(1.0, dt * this.pace[i] * 4.0));
			if (Math.abs(this.atY[i] - y) < 0.02 || this.swing[i] > 0.9F) {
				this.atY[i] = y;
			}
		}
	}

	/** The ground a foot is put on; where there's none (over a ledge) the spot is drawn in under the body, and at last it hangs level. */
	private double set(int i, double px, double py, double pz, Home home, float scale, Ground ground) {
		float high = Math.max(home.tall * scale * 0.75F, home.tall * scale > 0.5F ? 1.05F : 0.0F);
		for (int n = 0; n < 4; n++) {
			double in = n * 0.2, x = Mth.lerp(in, this.atX[i], px), z = Mth.lerp(in, this.atZ[i], pz), top = ground.top(x, py, z, home.wide * scale);
			if (!Double.isNaN(top) && top - py < high && py - top < high) {
				this.drawn[i] = (float) Math.hypot(x - this.atX[i], z - this.atZ[i]);
				this.atX[i] = x;
				this.atZ[i] = z;
				return top;
			}
		}
		this.drawn[i] = 0.0F;
		return py;
	}

	private static float wrap(float angle) {
		return (float) Math.IEEEremainder(angle, Mth.TWO_PI);
	}
}
