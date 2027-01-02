package com.jaymoskitchen.ragdoll.balance;

/**
 * Turns as four numbers (x, y, z, w) kept in plain arrays at an offset, so that nothing here allocates. StrictMath
 * throughout: it gives the same bits on every machine, and a server and its clients must agree.
 */
final class Quat {
	/** A quarter turn in two parts, so that taking many off loses nothing that matters. */
	private static final double QUARTER = 1.5707963267341256, LITTLE = 6.077100506506192E-11;

	/** {@code StrictMath}'s own, which makes an array for any angle past an eighth of a turn: brought under that first. */
	static double sin(double a) {
		double n = Math.rint(a * (2.0 / Math.PI)), r = a - n * QUARTER - n * LITTLE;
		return switch ((int) n & 3) {
			case 0 -> StrictMath.sin(r);
			case 1 -> StrictMath.cos(r);
			case 2 -> -StrictMath.sin(r);
			default -> -StrictMath.cos(r);
		};
	}

	static double cos(double a) {
		double n = Math.rint(a * (2.0 / Math.PI)), r = a - n * QUARTER - n * LITTLE;
		return switch ((int) n & 3) {
			case 0 -> StrictMath.cos(r);
			case 1 -> -StrictMath.sin(r);
			case 2 -> -StrictMath.cos(r);
			default -> StrictMath.sin(r);
		};
	}

	private Quat() {
	}

	static void identity(double[] q, int o) {
		q[o] = q[o + 1] = q[o + 2] = 0.0;
		q[o + 3] = 1.0;
	}

	static void copy(double[] from, int a, double[] to, int b) {
		System.arraycopy(from, a, to, b, 4);
	}

	/** out = a x b, the turn b made first and a after it. out may be either input. */
	static void mul(double[] a, int i, double[] b, int j, double[] out, int o) {
		double ax = a[i], ay = a[i + 1], az = a[i + 2], aw = a[i + 3], bx = b[j], by = b[j + 1], bz = b[j + 2], bw = b[j + 3];
		out[o] = aw * bx + ax * bw + ay * bz - az * by;
		out[o + 1] = aw * by - ax * bz + ay * bw + az * bx;
		out[o + 2] = aw * bz + ax * by - ay * bx + az * bw;
		out[o + 3] = aw * bw - ax * bx - ay * by - az * bz;
	}

	/** out = conj(a) x b: b as seen from a. */
	static void from(double[] a, int i, double[] b, int j, double[] out, int o) {
		double ax = -a[i], ay = -a[i + 1], az = -a[i + 2], aw = a[i + 3], bx = b[j], by = b[j + 1], bz = b[j + 2], bw = b[j + 3];
		out[o] = aw * bx + ax * bw + ay * bz - az * by;
		out[o + 1] = aw * by - ax * bz + ay * bw + az * bx;
		out[o + 2] = aw * bz + ax * by - ay * bx + az * bw;
		out[o + 3] = aw * bw - ax * bx - ay * by - az * bz;
	}

	/** The turn whose axis is the vector's direction and whose angle is its length. */
	static void turn(double x, double y, double z, double[] q, int o) {
		double a = Math.sqrt(x * x + y * y + z * z);
		if (a < 1.0E-12) {
			identity(q, o);
			return;
		}
		double s = Quat.sin(a * 0.5) / a;
		q[o] = x * s;
		q[o + 1] = y * s;
		q[o + 2] = z * s;
		q[o + 3] = Quat.cos(a * 0.5);
	}

	/** The turn vector (axis times angle, the short way round) of a turn. */
	static void vector(double[] q, int i, double[] v, int o) {
		double x = q[i], y = q[i + 1], z = q[i + 2], w = q[i + 3];
		if (w < 0.0) {
			x = -x;
			y = -y;
			z = -z;
			w = -w;
		}
		double s = Math.sqrt(x * x + y * y + z * z);
		double k = s < 1.0E-9 ? 2.0 : 2.0 * StrictMath.atan2(s, w) / s;
		v[o] = x * k;
		v[o + 1] = y * k;
		v[o + 2] = z * k;
	}

	/** Part way from a to b, the short way round, kept a unit turn. */
	static void lerp(double[] a, int i, double[] b, int j, double t, double[] out, int o) {
		double d = a[i] * b[j] + a[i + 1] * b[j + 1] + a[i + 2] * b[j + 2] + a[i + 3] * b[j + 3];
		double k = d < 0.0 ? -t : t, h = 1.0 - t;
		double x = a[i] * h + b[j] * k, y = a[i + 1] * h + b[j + 1] * k, z = a[i + 2] * h + b[j + 2] * k, w = a[i + 3] * h + b[j + 3] * k;
		double n = 1.0 / Math.sqrt(x * x + y * y + z * z + w * w);
		out[o] = x * n;
		out[o + 1] = y * n;
		out[o + 2] = z * n;
		out[o + 3] = w * n;
	}

	/** Turns the vector at v[o..o+2] in place. */
	static void rotate(double[] q, int i, double[] v, int o) {
		double qx = q[i], qy = q[i + 1], qz = q[i + 2], qw = q[i + 3], x = v[o], y = v[o + 1], z = v[o + 2];
		double tx = 2.0 * (qy * z - qz * y), ty = 2.0 * (qz * x - qx * z), tz = 2.0 * (qx * y - qy * x);
		v[o] = x + qw * tx + qy * tz - qz * ty;
		v[o + 1] = y + qw * ty + qz * tx - qx * tz;
		v[o + 2] = z + qw * tz + qx * ty - qy * tx;
	}

	/** The turn that three square axes (the columns of a matrix) make. */
	static void axes(double xx, double xy, double xz, double yx, double yy, double yz, double zx, double zy, double zz, double[] q, int o) {
		double t = xx + yy + zz;
		if (t > 0.0) {
			double s = Math.sqrt(t + 1.0) * 2.0;
			q[o + 3] = 0.25 * s;
			q[o] = (yz - zy) / s;
			q[o + 1] = (zx - xz) / s;
			q[o + 2] = (xy - yx) / s;
		} else if (xx > yy && xx > zz) {
			double s = Math.sqrt(1.0 + xx - yy - zz) * 2.0;
			q[o + 3] = (yz - zy) / s;
			q[o] = 0.25 * s;
			q[o + 1] = (yx + xy) / s;
			q[o + 2] = (zx + xz) / s;
		} else if (yy > zz) {
			double s = Math.sqrt(1.0 + yy - xx - zz) * 2.0;
			q[o + 3] = (zx - xz) / s;
			q[o] = (yx + xy) / s;
			q[o + 1] = 0.25 * s;
			q[o + 2] = (zy + yz) / s;
		} else {
			double s = Math.sqrt(1.0 + zz - xx - yy) * 2.0;
			q[o + 3] = (xy - yx) / s;
			q[o] = (zx + xz) / s;
			q[o + 1] = (zy + yz) / s;
			q[o + 2] = 0.25 * s;
		}
	}
}
