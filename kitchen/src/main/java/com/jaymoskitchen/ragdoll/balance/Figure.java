package com.jaymoskitchen.ragdoll.balance;

/**
 * Where a balancing body's parts are at one instant, and the turning of that into a {@link BalancePose}. Body space here
 * is pixels, +x the body's left, +y up, +z its front, the soles at y = 0: the model's own space turned half round its x
 * axis, so a turn carries over by changing the sign of its y and z.
 */
final class Figure {
	/** The pixel sizes of a person's model: hip and knee to sole, shoulder to elbow and hand, and how the parts sit. */
	static final double LEG = 12.0, HALF = 6.0, HIP = 1.9, SHOULDER_X = 5.0, SHOULDER_Y = 10.0, TRUNK = 12.0, ELBOW = 4.0, HAND = 6.0;

	/** The model's place and facing (degrees), and the middle of the hips, all in the world. */
	double x, y, z, yaw, hipX, hipY, hipZ;
	/** Trunk as seen from the hips, head and arms as seen from the trunk, four numbers each. */
	final double[] turns = new double[16];
	final double[] elbow = new double[2];
	/** Each sole's middle in the world (a tipped one's is above the ground its edge stands on), the way the foot points (degrees), and whether it bears weight. */
	final double[] footX = new double[2], footY = new double[2], footZ = new double[2], footYaw = new double[2];
	final boolean[] planted = new boolean[2];
	/** How far each hip gives way outward, pixels, so that legs brushing past each other don't share room. */
	double apart;

	// worked out by solve(), body space
	double hx, hy, hz, sin, cos;
	final double[] trunk = new double[4], head = new double[4], neck = new double[3];
	final double[] arm = new double[8], shoulder = new double[6], hand = new double[6];
	final double[] leg = new double[8], root = new double[6], sole = new double[6], knee = new double[2];
	/** How far each shin's tip holds its sole's middle up off the ground, pixels. */
	final double[] lift = new double[2];
	private final double[] v = new double[3], q = new double[4], shin = new double[4];

	void set(Figure o) {
		x = o.x;
		y = o.y;
		z = o.z;
		yaw = o.yaw;
		hipX = o.hipX;
		hipY = o.hipY;
		hipZ = o.hipZ;
		apart = o.apart;
		System.arraycopy(o.turns, 0, turns, 0, 16);
		for (int i = 0; i < 2; i++) {
			elbow[i] = o.elbow[i];
			footX[i] = o.footX[i];
			footY[i] = o.footY[i];
			footZ[i] = o.footZ[i];
			footYaw[i] = o.footYaw[i];
			planted[i] = o.planted[i];
		}
	}

	private static double mid(double a, double b, double t) {
		return t <= 0.0 ? a : t >= 1.0 ? b : a + (b - a) * t;
	}

	static double wrap(double degrees) {
		double d = degrees % 360.0;
		return d >= 180.0 ? d - 360.0 : d < -180.0 ? d + 360.0 : d;
	}

	void between(Figure a, Figure b, double t) {
		x = mid(a.x, b.x, t);
		y = mid(a.y, b.y, t);
		z = mid(a.z, b.z, t);
		yaw = a.yaw + wrap(b.yaw - a.yaw) * t;
		hipX = mid(a.hipX, b.hipX, t);
		hipY = mid(a.hipY, b.hipY, t);
		hipZ = mid(a.hipZ, b.hipZ, t);
		apart = mid(a.apart, b.apart, t);
		for (int i = 0; i < 16; i += 4) {
			Quat.lerp(a.turns, i, b.turns, i, t, turns, i);
		}
		for (int i = 0; i < 2; i++) {
			elbow[i] = mid(a.elbow[i], b.elbow[i], t);
			footX[i] = mid(a.footX[i], b.footX[i], t);
			footY[i] = mid(a.footY[i], b.footY[i], t);
			footZ[i] = mid(a.footZ[i], b.footZ[i], t);
			footYaw[i] = a.footYaw[i] + wrap(b.footYaw[i] - a.footYaw[i]) * t;
			planted[i] = a.planted[i] && b.planted[i];
		}
	}

	/** Works out every part's place from the above. {@code pixel} in blocks. */
	void solve(double pixel) {
		double r = Math.toRadians(yaw);
		sin = Quat.sin(r);
		cos = Quat.cos(r);
		double dx = (hipX - x) / pixel, dz = (hipZ - z) / pixel;
		hx = dx * cos + dz * sin;
		hz = -dx * sin + dz * cos;
		hy = (hipY - y) / pixel;
		Quat.copy(turns, 0, trunk, 0);
		// legs first: a planted sole stays where it is, so if the hips are out of its reach they come down to it
		for (int pass = 0; pass < 4; pass++) {
			double drop = 0.0;
			for (int i = 0; i < 2; i++) {
				drop = Math.max(drop, leg(i, pixel));
			}
			if (drop <= 0.0) {
				break;
			}
			hy -= drop;
		}
		upper();
	}

	/** Trunk, head and arms, once the hips are placed. */
	void upper() {
		at(0, TRUNK, 0, trunk, neck, 0);
		neck[0] += hx;
		neck[1] += hy;
		neck[2] += hz;
		Quat.mul(trunk, 0, turns, 4, head, 0);
		for (int i = 0; i < 2; i++) {
			arm(i);
		}
	}

	private void at(double px, double py, double pz, double[] turn, double[] out, int o) {
		out[o] = px;
		out[o + 1] = py;
		out[o + 2] = pz;
		Quat.rotate(turn, 0, out, o);
	}

	/** Bends leg {@code i} to its sole. Returns how far (pixels) the hips have to come down for a planted one to reach. */
	double leg(int i, double pixel) {
		double s = i == 0 ? -1.0 : 1.0;
		at(s * (HIP + apart), 0, 0, trunk, root, i * 3);
		double jx = root[i * 3] += hx, jy = root[i * 3 + 1] += hy, jz = root[i * 3 + 2] += hz;
		double wx = (footX[i] - x) / pixel, wz = (footZ[i] - z) / pixel;
		double fx = wx * cos + wz * sin, fz = -wx * sin + wz * cos, fy = (footY[i] - y) / pixel;
		// the knee points between the way the foot and the hips do
		double turn = Math.toRadians(wrap(footYaw[i] - yaw)) * 0.5;
		double px = -Quat.sin(turn), pz = Quat.cos(turn);
		double lower = 0.0, dx = fx - jx, dy = fy - jy, dz = fz - jz, flat = Math.sqrt(dx * dx + dz * dz), d = Math.sqrt(flat * flat + dy * dy);
		if (d > LEG) {
			if (planted[i]) {
				lower = Math.max(0.0, flat < LEG ? jy - fy - Math.sqrt(LEG * LEG - flat * flat) : jy - fy);
			}
			double c = LEG / d;
			dx *= c;
			dy *= c;
			dz *= c;
			d = LEG;
		}
		d = Math.max(d, 1.5);
		double ux = dx / d, uy = dy / d, uz = dz / d;
		// square to the leg, toward the front; for a leg held straight out in front, upward
		double f = px * ux + pz * uz;
		double kx = px - ux * f, ky = -uy * f, kz = pz - uz * f, kl = Math.sqrt(kx * kx + ky * ky + kz * kz);
		if (kl < 0.15) {
			kx += -ux * uy * 0.3;
			ky += (1.0 - uy * uy) * 0.3;
			kz += -uz * uy * 0.3;
			kl = Math.sqrt(kx * kx + ky * ky + kz * kz);
		}
		kx /= kl;
		ky /= kl;
		kz /= kl;
		double along = d * 0.5, out = Math.sqrt(Math.max(0.0, HALF * HALF - along * along));
		// the thigh's own axes: y up it, z to its front, x their cross
		double yx = -(ux * along + kx * out) / HALF, yy = -(uy * along + ky * out) / HALF, yz = -(uz * along + kz * out) / HALF;
		double zx = (kx * along - ux * out) / HALF, zy = (ky * along - uy * out) / HALF, zz = (kz * along - uz * out) / HALF;
		double xx = yy * zz - yz * zy, xy = yz * zx - yx * zz, xz = yx * zy - yy * zx;
		Quat.axes(xx, xy, xz, yx, yy, yz, zx, zy, zz, leg, i * 4);
		knee[i] = 2.0 * StrictMath.acos(Math.min(1.0, along / HALF));
		Quat.turn(knee[i], 0, 0, q, 0);
		Quat.mul(leg, i * 4, q, 0, shin, 0);
		sole[i * 3] = jx + ux * d;
		sole[i * 3 + 1] = jy + uy * d;
		sole[i * 3 + 2] = jz + uz * d;
		// a tipped shin stands on the edge of its box, not sunk in to its middle
		double qx = shin[0], qy = shin[1], qz = shin[2], qw = shin[3];
		lift[i] = raise(Math.abs(2.0 * (qx * qy + qz * qw)) + Math.abs(2.0 * (qy * qz - qx * qw)));
		return lower > 1.0E-6 ? lower : 0.0;
	}

	/**
	 * Stands leg {@code i} so that its sole's edge is at the height {@code edge} (world), starting from {@code from} pixels
	 * of tip. There can be two ways to stand under hips this high, one straight on a flat sole and one bent on its edge:
	 * starting from how it stood last tick it stays with the one it has.
	 */
	void stand(int i, double edge, double from, double pixel) {
		double up = from;
		for (int k = 0; k < 8; k++) {
			footY[i] = edge + up * pixel;
			leg(i, pixel);
			double next = lift[i];
			if (Math.abs(next - up) < 0.01) {
				break;
			}
			up += (next - up) * 0.7;
		}
	}

	/** Puts the foot where the leg drawn has it. */
	void drawnFoot(int i, double pixel) {
		double bx = sole[i * 3], bz = sole[i * 3 + 2];
		footX[i] = x + (bx * cos - bz * sin) * pixel;
		footZ[i] = z + (bx * sin + bz * cos) * pixel;
		footY[i] = y + sole[i * 3 + 1] * pixel;
	}

	/** Takes the hips' place and the trunk's turn, before legs are stood one at a time. */
	void hips(double pixel) {
		double r = Math.toRadians(yaw);
		sin = Quat.sin(r);
		cos = Quat.cos(r);
		double dx = (hipX - x) / pixel, dz = (hipZ - z) / pixel;
		hx = dx * cos + dz * sin;
		hz = -dx * sin + dz * cos;
		hy = (hipY - y) / pixel;
		Quat.copy(turns, 0, trunk, 0);
	}

	/** The most a hip may give way: no gap shows at that. */
	static final double GIVES = 0.9;
	private final double[] mid = new double[21], axis = new double[63], low = new double[4];

	/** How far the two legs as they're drawn are through each other, pixels. */
	double crossing() {
		for (int i = 0; i < 2; i++) {
			int t = i * 6, a = i * 18;
			Quat.turn(knee[i], 0, 0, q, 0);
			Quat.mul(leg, i * 4, q, 0, low, 0);
			for (int k = 0; k < 3; k++) {
				axis(leg, i * 4, k, a + k * 3);
				axis(low, 0, k, a + 9 + k * 3);
			}
			for (int k = 0; k < 3; k++) {
				double joint = root[i * 3 + k] - axis[a + 3 + k] * HALF;
				mid[t + k] = root[i * 3 + k] - axis[a + 3 + k] * 3.0;
				mid[t + 3 + k] = joint - axis[a + 12 + k] * 3.0;
			}
		}
		double deep = 0.0;
		for (int k = 0; k < 4; k++) {
			deep = Math.max(deep, through(k & 1, 2 + (k >> 1)));
		}
		return deep;
	}

	/** How far forearm {@code i} is into either thigh or the shin below it, pixels, after {@link #crossing}. */
	double brushing(int i) {
		forearm(i);
		return Math.max(through(4, i * 2), Math.max(through(4, i * 2 + 1), through(4, 2 - i * 2)));
	}

	private void forearm(int i) {
		double s = i == 0 ? -1.0 : 1.0;
		Quat.turn(elbow[i], 0, 0, q, 0);
		Quat.mul(arm, i * 4, q, 0, low, 0);
		for (int k = 0; k < 3; k++) {
			axis(low, 0, k, 36 + k * 3);
		}
		v[0] = s;
		v[1] = -ELBOW;
		v[2] = 0.0;
		Quat.rotate(arm, i * 4, v, 0);
		for (int k = 0; k < 3; k++) {
			mid[12 + k] = shoulder[i * 3 + k] + v[k] - axis[39 + k] * 3.0;
		}
	}

	private void axis(double[] turn, int o, int k, int to) {
		axis[to] = k == 0 ? 1.0 : 0.0;
		axis[to + 1] = k == 1 ? 1.0 : 0.0;
		axis[to + 2] = k == 2 ? 1.0 : 0.0;
		Quat.rotate(turn, o, axis, to);
	}

	/** How far forearm {@code i} is into the head or the trunk, pixels. */
	double masking(int i) {
		forearm(i);
		for (int k = 0; k < 3; k++) {
			axis(head, 0, k, 45 + k * 3);
			axis(trunk, 0, k, 54 + k * 3);
		}
		for (int k = 0; k < 3; k++) {
			mid[15 + k] = neck[k] + axis[48 + k] * 4.0;
			mid[18 + k] = neck[k] - axis[57 + k] * 6.0;
		}
		return Math.max(through(4, 5), through(4, 6));
	}

	/** The corner {@code k} (0-47: trunk, head, upper arms, forearms, eight each) as drawn, in the world, into {@code out}. */
	void corner(int k, double pixel, double[] out) {
		int box = k >> 3, i = box & 1;
		double a = (k & 1) == 0 ? -1.0 : 1.0, c = (k & 2) == 0 ? -1.0 : 1.0;
		boolean top = (k & 4) != 0;
		if (box == 0) {
			at(a * 4.0, top ? 0.0 : -12.0, c * 2.0, trunk, v, 0);
		} else if (box == 1) {
			at(a * 4.0, top ? 8.0 : 0.0, c * 4.0, head, v, 0);
		}
		double ox = neck[0], oy = neck[1], oz = neck[2];
		if (box >= 2) {
			double ax = (i == 0 ? -1.0 : 1.0) + a * 2.0;
			if (box < 4) {
				v[0] = ax;
				v[1] = top ? 2.0 : -ELBOW;
				v[2] = c * 2.0;
			} else {
				Quat.turn(elbow[i], 0, 0, q, 0);
				v[0] = ax;
				v[1] = top ? 0.0 : -HAND;
				v[2] = c * 2.0;
				Quat.rotate(q, 0, v, 0);
				v[1] -= ELBOW;
			}
			Quat.rotate(arm, i * 4, v, 0);
			ox = shoulder[i * 3];
			oy = shoulder[i * 3 + 1];
			oz = shoulder[i * 3 + 2];
		}
		double bx = v[0] + ox, bz = v[2] + oz;
		out[0] = x + (bx * cos - bz * sin) * pixel;
		out[1] = y + (v[1] + oy) * pixel;
		out[2] = z + (bx * sin + bz * cos) * pixel;
	}

	/** Half the size of the boxes told apart below: thigh and shin, right then left, a forearm, the head, the trunk. */
	private static final double[] HALVES = {2, 3, 2, 2, 3, 2, 2, 3, 2, 2, 3, 2, 2, 3, 2, 4, 4, 4, 4, 6, 2};

	/** How far two of those boxes are through each other, pixels. */
	private double through(int a, int b) {
		double dx = mid[b * 3] - mid[a * 3], dy = mid[b * 3 + 1] - mid[a * 3 + 1], dz = mid[b * 3 + 2] - mid[a * 3 + 2], least = 9.0;
		for (int i = 0; i < 15; i++) {
			double x, y, z;
			if (i < 6) {
				int o = (i < 3 ? a : b) * 9 + i % 3 * 3;
				x = axis[o];
				y = axis[o + 1];
				z = axis[o + 2];
			} else {
				int o = a * 9 + (i - 6) / 3 * 3, e = b * 9 + (i - 6) % 3 * 3;
				x = axis[o + 1] * axis[e + 2] - axis[o + 2] * axis[e + 1];
				y = axis[o + 2] * axis[e] - axis[o] * axis[e + 2];
				z = axis[o] * axis[e + 1] - axis[o + 1] * axis[e];
				double l = Math.sqrt(x * x + y * y + z * z);
				if (l < 1.0E-4) {
					continue;
				}
				x /= l;
				y /= l;
				z /= l;
			}
			double reach = 0.0;
			for (int k = 0; k < 6; k++) {
				int o = (k < 3 ? a : b) * 9 + k % 3 * 3;
				reach += HALVES[(k < 3 ? a : b) * 3 + k % 3] * Math.abs(axis[o] * x + axis[o + 1] * y + axis[o + 2] * z);
			}
			double gap = reach - Math.abs(dx * x + dy * y + dz * z);
			if (gap <= 0.0) {
				return 0.0;
			}
			least = Math.min(least, gap);
		}
		return least;
	}

	private static final double SINKS = 0.34;

	/** How far a shin tipped by this (a sine) lifts its sole's middle off the ground, pixels. */
	static double raise(double tip) {
		return tip < SINKS ? tip * tip / SINKS : 2.0 * tip - SINKS;
	}

	private void arm(int i) {
		double s = i == 0 ? -1.0 : 1.0;
		int o = 8 + i * 4;
		// the upper arm's box reaches past its joint toward the neck: lifted, that corner would go into the trunk, so the
		// shoulder gives way outward by as much
		double in = 0.0;
		for (int k = 0; k < 8; k++) {
			v[0] = (k & 1) == 0 ? s * 3.0 : -s;
			v[1] = (k & 2) == 0 ? 2.0 : -4.0;
			v[2] = (k & 4) == 0 ? 2.0 : -2.0;
			Quat.rotate(turns, o, v, 0);
			in = Math.max(in, -s * v[0] - 1.0);
		}
		at(s * (SHOULDER_X + Math.min(in, 3.0)), SHOULDER_Y, 0, trunk, shoulder, i * 3);
		shoulder[i * 3] += hx;
		shoulder[i * 3 + 1] += hy;
		shoulder[i * 3 + 2] += hz;
		Quat.mul(trunk, 0, turns, o, arm, i * 4);
		Quat.turn(elbow[i], 0, 0, q, 0);
		v[0] = s;
		v[1] = -HAND;
		v[2] = 0.0;
		Quat.rotate(q, 0, v, 0);
		v[1] -= ELBOW;
		Quat.rotate(arm, i * 4, v, 0);
		hand[i * 3] = shoulder[i * 3] + v[0];
		hand[i * 3 + 1] = shoulder[i * 3 + 1] + v[1];
		hand[i * 3 + 2] = shoulder[i * 3 + 2] + v[2];
	}

	/** The pose, after {@link #solve}. */
	void pose(BalancePose out) {
		out.rootX = x;
		out.rootY = y;
		out.rootZ = z;
		out.yaw = (float) yaw;
		part(out, BalancePose.BODY, neck[0], neck[1] - 24.0, neck[2], trunk, 0);
		// a head tipped on a flat neck would sink its edge into the shoulders: it rides up by about half of that (more would show a gap on the other side)
		double qx = turns[4], qy = turns[5], qz = turns[6], qw = turns[7];
		double lift = Math.min(0.6, Math.abs(2.0 * (qy * qz - qx * qw)) + 2.0 * Math.abs(2.0 * (qx * qy + qz * qw)));
		at(0, TRUNK + lift, 0, trunk, v, 0);
		part(out, BalancePose.HEAD, hx + v[0], hy + v[1] - 24.0, hz + v[2], head, 0);
		for (int i = 0; i < 2; i++) {
			double s = i == 0 ? -1.0 : 1.0;
			part(out, BalancePose.R_ARM + i, shoulder[i * 3] - s * SHOULDER_X, shoulder[i * 3 + 1] - 22.0, shoulder[i * 3 + 2], arm, i * 4);
			part(out, BalancePose.R_LEG + i, root[i * 3] - s * HIP, root[i * 3 + 1] - 12.0, root[i * 3 + 2], leg, i * 4);
			out.bend[i] = (float) elbow[i];
			out.bend[2 + i] = (float) knee[i];
		}
	}

	private static void part(BalancePose out, int i, double px, double py, double pz, double[] t, int o) {
		out.x[i] = (float) px;
		out.y[i] = (float) -py;
		out.z[i] = (float) -pz;
		out.turn(i, t[o], -t[o + 1], -t[o + 2], t[o + 3]);
	}
}
