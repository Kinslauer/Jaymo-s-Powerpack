package com.jaymoskitchen.client.footing;

import com.geckolib.renderer.base.BoneSnapshots;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Where one walking body's feet are while it's drawn. Its animation says when a foot goes back, with the ground, and when it
 * goes forward; while it goes back it stays on the spot of ground it came down on, and on its way forward it makes up for
 * that and is set down as far ahead as the body goes further in a step than the animation's own. How high a foot is lifted
 * and how its knee bends stay the animation's. Kept by the client for each body it draws. Lengths are blocks, times ticks.
 */
final class GeoSteps {
	/** Slower than this (blocks a tick) it's standing. */
	private static final float STILL = 0.012F;
	/** How far from where the animation has it a foot is held, of its leg's length; a step isn't made longer by more than LEAD. */
	private static final float MOST = 0.35F, LEAD = 0.2F;
	/** Ticks the feet take to become the steps' own, and the animation's again. */
	private static final float EASE = 4.0F;
	/** A foot down for so much longer than the animation's walk has it is let go: something else has the leg. */
	private static final float HELD = 1.6F;
	/** Feet on their way forward for no longer than this (ticks) scurry: they're the animation's, and wholly held from twice that. */
	private static final float QUICK = 2.0F;
	/** Ticks unseen after which it starts afresh. */
	private static final float LOST = 10.0F;
	/** Where a sole is. Bones are set on the render thread alone. */
	private static final Vector3f SOLE = new Vector3f();

	private final int count;
	private final boolean[] down, known;
	/** How far each foot is from where the animation has it (in the world), and was when it was picked up. */
	private final float[] offX, offZ, fromX, fromZ;
	/** Ticks since each was picked up or set down, and where the animation had it last (in the model). */
	private final float[] since, lastX, lastZ;
	private double time = Double.NaN, lastPx, lastPy, lastPz, movedX, movedZ, vx, vz;
	private float lastCos = 1.0F, lastSin, weight;

	GeoSteps(int count) {
		this.count = count;
		this.down = new boolean[count];
		this.known = new boolean[count];
		this.offX = new float[count];
		this.offZ = new float[count];
		this.fromX = new float[count];
		this.fromZ = new float[count];
		this.since = new float[count];
		this.lastX = new float[count];
		this.lastZ = new float[count];
	}

	/** How fast the body goes over the ground (blocks a tick). */
	float speed() {
		return (float) Math.sqrt(this.vx * this.vx + this.vz * this.vz);
	}

	/** Whether it has been drawn lately. */
	boolean started() {
		return !Double.isNaN(this.time);
	}

	/**
	 * Follows the body to {@code now}; {@code goX}, {@code goZ}: its last tick's move, for one only now come into view.
	 * Gives back how many ticks went by, or less than none when it starts afresh.
	 */
	float follow(double now, double px, double py, double pz, double goX, double goZ) {
		double dt = now - this.time, far = Math.abs(px - this.lastPx) + Math.abs(py - this.lastPy) + Math.abs(pz - this.lastPz);
		boolean fresh = !(dt >= 0.0 && dt < LOST) || far > 2.0 * Math.max(1.0, dt);
		if (fresh) {
			this.vx = goX;
			this.vz = goZ;
		} else if (dt > 0.0) {
			double ease = 1.0 - Math.exp(-dt / 1.5);
			this.vx += ((px - this.lastPx) / dt - this.vx) * ease;
			this.vz += ((pz - this.lastPz) / dt - this.vz) * ease;
		}
		this.movedX = fresh ? 0.0 : px - this.lastPx;
		this.movedZ = fresh ? 0.0 : pz - this.lastPz;
		this.time = now;
		this.lastPx = px;
		this.lastPy = py;
		this.lastPz = pz;
		return fresh ? -1.0F : (float) dt;
	}

	/** Whether the feet are all the animation's, and stay so for a body that isn't walking. */
	boolean rests(boolean walks) {
		return this.weight <= 0.0F && !(walks && this.speed() > STILL);
	}

	/**
	 * Moves the feet on by {@code dt} ticks ({@link #follow}) and sets the legs to them. {@code pace}: how fast the walk it's
	 * playing goes (blocks a tick, as drawn), 0 when it isn't playing one; {@code half}, {@code back}: how long that has each
	 * foot on its way forward and back (ticks); {@code walks}: it's on the ground and near enough to see.
	 */
	void update(GeoLegs body, BoneSnapshots bones, float dt, float yaw, float scale, float pace, float half, float back, boolean walks) {
		float angle = (180.0F - yaw) * Mth.DEG_TO_RAD, cos = Mth.cos(angle), sin = Mth.sin(angle), speed = this.speed();
		boolean walking = walks && pace > 0.0F && speed > STILL;
		if (this.weight <= 0.0F || dt < 0.0F) {
			for (int i = 0; i < this.count; i++) {
				this.known[i] = false;
			}
			this.weight = 0.0F;
		}
		this.weight = Mth.approach(this.weight, walking ? 1.0F : 0.0F, Math.max(dt, 0.0F) / EASE);
		float wayX = walking ? (float) this.vx / speed : 0.0F, wayZ = walking ? (float) this.vz / speed : 0.0F;
		float share = this.weight * Mth.clamp((half - QUICK) / QUICK, 0.0F, 1.0F) / scale;
		for (int i = 0; i < this.count; i++) {
			GeoLegs.Leg leg = body.legs[i];
			Vector3f sole = GeoLegs.sole(leg, SOLE);
			float x = sole.x, z = sole.z, tall = leg.tall() * scale;
			if (!this.known[i]) {
				this.known[i] = true;
				this.down[i] = false;
				this.since[i] = half;
				this.offX[i] = this.offZ[i] = this.fromX[i] = this.fromZ[i] = 0.0F;
			} else if (dt > 0.0F && walking) {
				float mx = (x - this.lastX[i]) * scale, mz = (z - this.lastZ[i]) * scale;
				// how fast the animation swings the foot the way the body goes
				float fore = ((mx * cos + mz * sin) * wayX + (-mx * sin + mz * cos) * wayZ) / dt;
				this.since[i] += dt;
				if (this.down[i] ? fore > 0.1F * pace || this.since[i] > HELD * back : fore < -0.1F * pace) {
					this.down[i] = !this.down[i];
					this.since[i] = 0.0F;
					this.fromX[i] = this.offX[i];
					this.fromZ[i] = this.offZ[i];
				}
				if (this.down[i]) {
					// stays where it is as the body goes, turns and swings it on
					this.offX[i] -= (float) this.movedX + (x * cos + z * sin - this.lastX[i] * this.lastCos - this.lastZ[i] * this.lastSin) * scale;
					this.offZ[i] -= (float) this.movedZ + (-x * sin + z * cos + this.lastX[i] * this.lastSin - this.lastZ[i] * this.lastCos) * scale;
				} else {
					float s = Math.min(1.0F, this.since[i] / Math.max(half, 1.0F)), on = s * s * (3.0F - 2.0F * s);
					float lead = Mth.clamp(0.5F * back * (speed - pace), -tall * LEAD, tall * LEAD);
					this.offX[i] = Mth.lerp(on, this.fromX[i], wayX * lead);
					this.offZ[i] = Mth.lerp(on, this.fromZ[i], wayZ * lead);
				}
				float off = Mth.sqrt(this.offX[i] * this.offX[i] + this.offZ[i] * this.offZ[i]);
				if (off > tall * MOST) {
					this.offX[i] *= tall * MOST / off;
					this.offZ[i] *= tall * MOST / off;
				}
			}
			this.lastX[i] = x;
			this.lastZ[i] = z;
			float dx = this.offX[i] * share, dz = this.offZ[i] * share;
			if (dx * dx + dz * dz > 1.0E-6F) {
				GeoLegs.shift(leg, dx * cos - dz * sin, dx * sin + dz * cos, bones);
			}
		}
		this.lastCos = cos;
		this.lastSin = sin;
	}
}
