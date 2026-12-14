package com.jaymospowers.client.armory;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/**
 * Chain drawn the way Connectible Chains hangs its chains between fences (Andy, 2026-12-14: "this can help our lasso, and
 * chains on flails and otherwise"; LGPLv3, its idea only, our own code): vanilla's iron chain as two strips crossed at
 * 45 degrees either side of the line, so both read from the side and from above, carried along the line without flipping
 * where it turns and joined end to end, so a bent chain has no gaps or crossed corners. Both strips face up for the light
 * (the light still comes from where each piece is), so neither goes dark as the chain turns.
 * <p>
 * {@link #hang} lays a chain of a given length between two points as a real hanging chain does (a catenary), so its
 * lowest point sits toward the lower end and it comes in steep at the high one.
 */
public final class ChainStrips {
	/** The iron chain texture's two strips: 3 px each, side by side. */
	private static final float STRIP_A0 = 0.0F, STRIP_A1 = 3.0F / 16.0F, STRIP_B1 = 6.0F / 16.0F;
	private static final double ROOT_HALF = Math.sqrt(0.5);

	private ChainStrips() {
	}

	/**
	 * Both strips along {@code line} (camera-relative points), {@code light} at each point. One run of the texture's
	 * 16 px is {@code tile} long; the strips are 3 px of that wide.
	 */
	public static void draw(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] line, int[] light, double tile) {
		int n = line.length;
		if (n < 2) {
			return;
		}
		Vec3[] a = new Vec3[n], b = new Vec3[n];
		if (!sides(line, 1.5 / 16.0 * tile, a, b)) {
			return;
		}
		run(buffer, pose, line, a, light, tile, STRIP_A0, STRIP_A1);
		run(buffer, pose, line, b, light, tile, STRIP_A1, STRIP_B1);
	}

	/**
	 * Each point's half-widths for the two strips ({@code a}, {@code b}): a side square to the line carried from point to
	 * point (each step takes the last one and drops the part of it along the new direction), turned 45 degrees either
	 * way. False when the line has no length.
	 */
	private static boolean sides(Vec3[] line, double half, Vec3[] a, Vec3[] b) {
		int n = line.length;
		Vec3 side = null;
		for (int i = 0; i < n; i++) {
			Vec3 dir = tangent(line, i);
			if (dir == null) {
				if (side == null) {
					continue;
				}
				a[i] = a[i - 1];
				b[i] = b[i - 1];
				continue;
			}
			if (side == null) {
				side = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0));
			} else {
				side = side.subtract(dir.scale(side.dot(dir)));
				if (side.lengthSqr() < 1.0E-10) {
					side = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0));
				}
			}
			side = side.normalize();
			Vec3 other = dir.cross(side).normalize();
			a[i] = side.add(other).scale(ROOT_HALF * half);
			b[i] = side.subtract(other).scale(ROOT_HALF * half);
			// the points before the first with a direction take this one's
			for (int j = i - 1; j >= 0 && a[j] == null; j--) {
				a[j] = a[i];
				b[j] = b[i];
			}
		}
		return side != null;
	}

	/** The line's direction at point {@code i}: the way from the point before to the point after (null where it has none). */
	private static Vec3 tangent(Vec3[] line, int i) {
		Vec3 dir = line[Math.min(line.length - 1, i + 1)].subtract(line[Math.max(0, i - 1)]);
		return dir.lengthSqr() < 1.0E-12 ? null : dir.normalize();
	}

	/** One strip along the line, cut where each run of the texture ends so its v stays inside it. */
	private static void run(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] line, Vec3[] side, int[] light, double tile, float u0,
		float u1) {
		double run = 0.0;
		Vec3 at = line[0], half = side[0];
		int lightAt = light[0];
		for (int i = 1; i < line.length; i++) {
			double length = line[i].distanceTo(line[i - 1]);
			double done = 0.0;
			while (length - done > 1.0E-6) {
				double step = Math.min(length - done, tile - run);
				done += step;
				double t = done / length;
				Vec3 to = line[i - 1].lerp(line[i], t), toHalf = side[i - 1].lerp(side[i], t);
				int toLight = lerpLight(light[i - 1], light[i], t);
				float v0 = (float)(run / tile), v1 = (float)((run + step) / tile);
				quad(buffer, pose, at, half, to, toHalf, u0, u1, v0, v1, lightAt, toLight);
				run += step;
				if (run >= tile - 1.0E-6) {
					run = 0.0;
				}
				at = to;
				half = toHalf;
				lightAt = toLight;
			}
		}
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 aHalf, Vec3 b, Vec3 bHalf, float u0, float u1, float v0,
		float v1, int la, int lb) {
		vertex(buffer, pose, a.subtract(aHalf), u0, v0, la);
		vertex(buffer, pose, a.add(aHalf), u1, v0, la);
		vertex(buffer, pose, b.add(bHalf), u1, v1, lb);
		vertex(buffer, pose, b.subtract(bHalf), u0, v1, lb);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float u, float v, int light) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** Block and sky light each taken {@code t} of the way from {@code a} to {@code b}. */
	static int lerpLight(int a, int b, double t) {
		if (a == b) {
			return a;
		}
		int block = (int)Math.round(LightCoordsUtil.block(a) + (LightCoordsUtil.block(b) - LightCoordsUtil.block(a)) * t);
		int sky = (int)Math.round(LightCoordsUtil.sky(a) + (LightCoordsUtil.sky(b) - LightCoordsUtil.sky(a)) * t);
		return LightCoordsUtil.pack(block, sky);
	}

	/**
	 * {@code points} points (both ends included) along a chain {@code length} long hanging from {@code from} to
	 * {@code to}, evenly spaced along the chain: a catenary, the curve a real chain hangs in. A chain no longer than the
	 * straight line between them is drawn straight; so is one hanging straight down.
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
		// sinh(z) / z = sqrt(L^2 - h^2) / d, z = d / 2a: solved by Newton's method from a guess that is close either way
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

	private static double asinh(double x) {
		return Math.log(x + Math.sqrt(x * x + 1.0));
	}

	private static double atanh(double x) {
		return 0.5 * Math.log((1.0 + x) / (1.0 - x));
	}
}
