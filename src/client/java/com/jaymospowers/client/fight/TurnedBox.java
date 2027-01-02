package com.jaymospowers.client.fight;

import org.joml.Matrix4f;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/** A box turned any way, and how deep two of them are in each other: how far they'd have to be moved to part them. */
final class TurnedBox {
	/** Its middle and half sizes (pixels). */
	float x, y, z, wide, high, deep;
	/** Its own three axes, one after the other. */
	private final float[] axes = new float[9];

	/** A box from {@code least} to {@code most} in a part that stands at {@code px, py, pz}, turned by {@code turn}. */
	TurnedBox set(float[] box, float px, float py, float pz, Quaternionfc turn) {
		turn(turn);
		return place(box, px, py, pz);
	}

	/** {@code other}, {@code by} bigger every way. */
	TurnedBox set(TurnedBox other, float by) {
		System.arraycopy(other.axes, 0, this.axes, 0, 9);
		this.x = other.x;
		this.y = other.y;
		this.z = other.z;
		this.wide = other.wide + by;
		this.high = other.high + by;
		this.deep = other.deep + by;
		return this;
	}

	/** A box in something that hangs at {@code at} (blocks there, pixels here). */
	TurnedBox set(float[] box, Matrix4f at) {
		axis(0, at.m00(), at.m01(), at.m02());
		axis(3, at.m10(), at.m11(), at.m12());
		axis(6, at.m20(), at.m21(), at.m22());
		return place(box, at.m30() * 16.0F, at.m31() * 16.0F, at.m32() * 16.0F);
	}

	private void axis(int i, float x, float y, float z) {
		float by = 1.0F / (float) Math.sqrt(x * x + y * y + z * z);
		this.axes[i] = x * by;
		this.axes[i + 1] = y * by;
		this.axes[i + 2] = z * by;
	}

	private TurnedBox place(float[] box, float px, float py, float pz) {
		this.wide = (box[3] - box[0]) * 0.5F;
		this.high = (box[4] - box[1]) * 0.5F;
		this.deep = (box[5] - box[2]) * 0.5F;
		float mx = (box[0] + box[3]) * 0.5F, my = (box[1] + box[4]) * 0.5F, mz = (box[2] + box[5]) * 0.5F;
		this.x = px + mx * this.axes[0] + my * this.axes[3] + mz * this.axes[6];
		this.y = py + mx * this.axes[1] + my * this.axes[4] + mz * this.axes[7];
		this.z = pz + mx * this.axes[2] + my * this.axes[5] + mz * this.axes[8];
		return this;
	}

	private void turn(Quaternionfc q) {
		float x = q.x(), y = q.y(), z = q.z(), w = q.w();
		float[] a = this.axes;
		a[0] = 1.0F - 2.0F * (y * y + z * z);
		a[1] = 2.0F * (x * y + z * w);
		a[2] = 2.0F * (x * z - y * w);
		a[3] = 2.0F * (x * y - z * w);
		a[4] = 1.0F - 2.0F * (x * x + z * z);
		a[5] = 2.0F * (y * z + x * w);
		a[6] = 2.0F * (x * z + y * w);
		a[7] = 2.0F * (y * z - x * w);
		a[8] = 1.0F - 2.0F * (x * x + y * y);
	}

	/** How far a point is outside (pixels), or, less than nothing, how deep it's in. */
	float from(float px, float py, float pz) {
		float dx = px - this.x, dy = py - this.y, dz = pz - this.z;
		float[] a = this.axes;
		float u = Math.abs(dx * a[0] + dy * a[1] + dz * a[2]) - this.wide, v = Math.abs(dx * a[3] + dy * a[4] + dz * a[5]) - this.high,
			w = Math.abs(dx * a[6] + dy * a[7] + dz * a[8]) - this.deep;
		float ou = Math.max(u, 0.0F), ov = Math.max(v, 0.0F), ow = Math.max(w, 0.0F);
		return (float) Math.sqrt(ou * ou + ov * ov + ow * ow) + Math.min(0.0F, Math.max(u, Math.max(v, w)));
	}

	/** Where {@code point} is, seen along this box's own axes from its middle, from {@code of} on in {@code into}. */
	void seen(Vector3f point, float[] into, int of) {
		float dx = point.x - this.x, dy = point.y - this.y, dz = point.z - this.z;
		float[] a = this.axes;
		into[of] = dx * a[0] + dy * a[1] + dz * a[2];
		into[of + 1] = dx * a[3] + dy * a[4] + dz * a[5];
		into[of + 2] = dx * a[6] + dy * a[7] + dz * a[8];
	}

	/** Whether a line along {@code way} through a point ({@link #seen} so), between {@code from} and {@code to} along it, comes nearer than {@code by} to this box: false only if it doesn't. */
	boolean near(Vector3f way, float[] point, int of, float from, float to, float by) {
		float[] a = this.axes;
		for (int i = 0; i < 3; i++) {
			float on = way.x * a[3 * i] + way.y * a[3 * i + 1] + way.z * a[3 * i + 2], at = point[of + i], half = (i == 0 ? this.wide : i == 1 ? this.high : this.deep) + by;
			if (Math.abs(on) < 1.0E-5F) {
				if (Math.abs(at) > half) {
					return false;
				}
				continue;
			}
			float one = (-half - at) / on, two = (half - at) / on;
			from = Math.max(from, Math.min(one, two));
			to = Math.min(to, Math.max(one, two));
			if (from > to) {
				return false;
			}
		}
		return true;
	}

	/** How deep the two are in each other (pixels), 0 when they don't meet: the least overlap seen along any side or pair of edges. */
	static float into(TurnedBox a, TurnedBox b) {
		float[] p = a.axes, q = b.axes;
		float dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
		float t0 = dx * p[0] + dy * p[1] + dz * p[2];
		float r00 = p[0] * q[0] + p[1] * q[1] + p[2] * q[2], r01 = p[0] * q[3] + p[1] * q[4] + p[2] * q[5], r02 = p[0] * q[6] + p[1] * q[7] + p[2] * q[8];
		float s00 = Math.abs(r00), s01 = Math.abs(r01), s02 = Math.abs(r02);
		float least = a.wide + b.wide * s00 + b.high * s01 + b.deep * s02 - Math.abs(t0);
		if (least <= 0.0F) {
			return 0.0F;
		}
		float t1 = dx * p[3] + dy * p[4] + dz * p[5];
		float r10 = p[3] * q[0] + p[4] * q[1] + p[5] * q[2], r11 = p[3] * q[3] + p[4] * q[4] + p[5] * q[5], r12 = p[3] * q[6] + p[4] * q[7] + p[5] * q[8];
		float s10 = Math.abs(r10), s11 = Math.abs(r11), s12 = Math.abs(r12);
		least = Math.min(least, a.high + b.wide * s10 + b.high * s11 + b.deep * s12 - Math.abs(t1));
		if (least <= 0.0F) {
			return 0.0F;
		}
		float t2 = dx * p[6] + dy * p[7] + dz * p[8];
		float r20 = p[6] * q[0] + p[7] * q[1] + p[8] * q[2], r21 = p[6] * q[3] + p[7] * q[4] + p[8] * q[5], r22 = p[6] * q[6] + p[7] * q[7] + p[8] * q[8];
		float s20 = Math.abs(r20), s21 = Math.abs(r21), s22 = Math.abs(r22);
		least = Math.min(least, a.deep + b.wide * s20 + b.high * s21 + b.deep * s22 - Math.abs(t2));
		if (least <= 0.0F) {
			return 0.0F;
		}
		least = Math.min(least, b.wide + a.wide * s00 + a.high * s10 + a.deep * s20 - Math.abs(t0 * r00 + t1 * r10 + t2 * r20));
		least = Math.min(least, b.high + a.wide * s01 + a.high * s11 + a.deep * s21 - Math.abs(t0 * r01 + t1 * r11 + t2 * r21));
		least = Math.min(least, b.deep + a.wide * s02 + a.high * s12 + a.deep * s22 - Math.abs(t0 * r02 + t1 * r12 + t2 * r22));
		if (least <= 0.0F) {
			return 0.0F;
		}
		least = Math.min(least, edge(r00, a.high * s20 + a.deep * s10 + b.high * s02 + b.deep * s01, t2 * r10 - t1 * r20));
		least = Math.min(least, edge(r01, a.high * s21 + a.deep * s11 + b.wide * s02 + b.deep * s00, t2 * r11 - t1 * r21));
		least = Math.min(least, edge(r02, a.high * s22 + a.deep * s12 + b.wide * s01 + b.high * s00, t2 * r12 - t1 * r22));
		least = Math.min(least, edge(r10, a.wide * s20 + a.deep * s00 + b.high * s12 + b.deep * s11, t0 * r20 - t2 * r00));
		least = Math.min(least, edge(r11, a.wide * s21 + a.deep * s01 + b.wide * s12 + b.deep * s10, t0 * r21 - t2 * r01));
		least = Math.min(least, edge(r12, a.wide * s22 + a.deep * s02 + b.wide * s11 + b.high * s10, t0 * r22 - t2 * r02));
		least = Math.min(least, edge(r20, a.wide * s10 + a.high * s00 + b.high * s22 + b.deep * s21, t1 * r00 - t0 * r10));
		least = Math.min(least, edge(r21, a.wide * s11 + a.high * s01 + b.wide * s22 + b.deep * s20, t1 * r01 - t0 * r11));
		least = Math.min(least, edge(r22, a.wide * s12 + a.high * s02 + b.wide * s21 + b.high * s20, t1 * r02 - t0 * r12));
		return Math.max(0.0F, least);
	}

	/** Across two edges: {@code along} is how far they run the same way, where nothing can be told (the sides tell it). */
	private static float edge(float along, float reach, float apart) {
		float across = 1.0F - along * along;
		return across < 1.0E-4F ? Float.MAX_VALUE : (reach - Math.abs(apart)) / (float) Math.sqrt(across);
	}
}
