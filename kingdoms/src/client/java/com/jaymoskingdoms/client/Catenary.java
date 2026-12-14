package com.jaymoskingdoms.client;

import net.minecraft.world.phys.Vec3;

/**
 * A rope or chain hanging between two points as a real one does: a catenary, the way Connectible Chains hangs its
 * chains (Andy, 2026-12-14: "this can help our lasso, and chains on flails and otherwise"; LGPLv3, its idea only, our own
 * code). Unlike a sag drawn as a curve dipped in the middle, its lowest point sits toward the lower end and it comes in
 * steep at the high one.
 */
public final class Catenary {
	private Catenary() {
	}

	/**
	 * {@code points} points (both ends included), evenly spaced along a line {@code length} long hanging from
	 * {@code from} to {@code to}. One no longer than the straight line between them is drawn straight; so is one hanging
	 * straight down.
	 */
	public static Vec3[] hang(Vec3 from, Vec3 to, double length, int points) {
		Vec3[] out = new Vec3[points];
		double dx = to.x - from.x, dz = to.z - from.z, h = to.y - from.y;
		double d = Math.sqrt(dx * dx + dz * dz);
		double straight = Math.sqrt(d * d + h * h);
		if (d < 1.0E-3 || length <= straight * 1.0005) {
			for (int i = 0; i < points; i++) {
				out[i] = from.lerp(to, i / (double)(points - 1));
			}
			return out;
		}
		// sinh(z) / z = sqrt(L^2 - h^2) / d, z = d / 2a: Newton's method from a guess that is close either way
		double r = Math.sqrt(length * length - h * h) / d;
		double z = r < 3.0 ? Math.sqrt(6.0 * (r - 1.0)) : Math.log(2.0 * r) + Math.log(Math.log(2.0 * r));
		for (int k = 0; k < 20; k++) {
			double f = Math.sinh(z) - r * z, df = Math.cosh(z) - r;
			if (Math.abs(df) < 1.0E-12) {
				break;
			}
			double next = z - f / df;
			z = next > 0.0 ? next : z * 0.5;
			if (Math.abs(f) < 1.0E-9) {
				break;
			}
		}
		z = Math.max(1.0E-4, Math.min(z, 30.0));
		double a = d / (2.0 * z);
		// the lowest point's distance along the ground from the start, and the curve's height at the start
		double x0 = d / 2.0 - a * atanh(Math.max(-0.999999, Math.min(0.999999, h / length)));
		double s0 = Math.sinh(-x0 / a), y0 = a * Math.cosh(-x0 / a);
		double ux = dx / d, uz = dz / d;
		for (int i = 0; i < points; i++) {
			double s = length * i / (points - 1);
			double x = x0 + a * asinh(s / a + s0);
			double y = a * Math.cosh((x - x0) / a) - y0;
			out[i] = new Vec3(from.x + ux * x, from.y + y, from.z + uz * x);
		}
		out[points - 1] = to;
		return out;
	}

	/**
	 * How long a line must be to sag {@code sag} (a share of its span) at its middle when both ends are level: near
	 * enough {@code span (1 + 8/3 sag^2)}, the old drawn sag kept as the hanging line's slack.
	 */
	public static double lengthForSag(double span, double sag) {
		return span * (1.0 + 8.0 / 3.0 * sag * sag);
	}

	private static double asinh(double x) {
		return Math.log(x + Math.sqrt(x * x + 1.0));
	}

	private static double atanh(double x) {
		return 0.5 * Math.log((1.0 + x) / (1.0 - x));
	}
}
