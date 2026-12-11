package com.jaymospowers.client.power.nanite.look;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A loose cloud of the swarm's cubes streaming along a line (Andy's round 2 picks): the legs form's tail and each of the
 * six legs. No packed surface, no joints: each cube goes round the line on its own loop, tumbles on its own axis and drifts
 * slowly down it, mixed sizes, thick in the middle and ragged at the edges, so the shape still reads from a distance but is
 * a churning mass of cubes like the scout swarm.
 */
public final class CubeStream {
	private CubeStream() {
	}

	/** The line: its point and way along (unit) at {@code s}, 0 at its root to 1 at its tip. */
	public interface Curve {
		void at(float s, double[] point, double[] way);
	}

	/** Where cubes go: solid cubes, and the light seen between them. Positions in the line's own space. */
	public interface Sink {
		void cube(double x, double y, double z, float[] axes, int color);

		void glow(double x, double y, double z, float[] axes, int color);
	}

	/** The colour of the cube at {@code s} with this {@code hash}. */
	public interface Paint {
		int color(float s, int hash);
	}

	/**
	 * Moves a cube (in {@code pos}) on its way between another shape and the stream, or leaves it; {@code cos} and
	 * {@code sin} say where round the line it sits.
	 */
	public interface Morph {
		void move(float s, float cos, float sin, int hash, double[] pos);
	}

	/**
	 * What a stream looks like: how many cubes, how thick at the root and at the tip, one cube's width (blocks), how fast its
	 * cubes drift down it (lengths a second), and how flat it is front to back (1 round).
	 */
	public record Look(int count, float rootRadius, float tipRadius, float px, float flow, float squash) {
	}

	/**
	 * Draws the stream. {@code shown} (0 to 1) is how far from the root it reaches yet; {@code energy} dims its light;
	 * {@code glowK} fades the light on the way in or out. {@code right} is a way across the line to start from (any, if
	 * null), so a stream doesn't spin round as the line swings.
	 */
	public static void draw(final Curve curve, final Look look, final float time, final int seed, final Paint paint, final float energy,
		final float glowK, final float shown, final double @org.jspecify.annotations.Nullable [] right, final Morph morph, final Sink sink) {
		final double[] c = new double[3], t = new double[3], pos = new double[3];
		final double[] n1 = new double[3], n2 = new double[3];
		final float[] axes = new float[9];
		final Quaternionf turn = new Quaternionf();
		final Vector3f v = new Vector3f();
		for (int i = 0; i < look.count(); i++) {
			final int h = NanoCubes.hash(seed, i, 7, 29);
			final float r1 = rnd(h, 0), r2 = rnd(h, 1), r3 = rnd(h, 2), r4 = rnd(h, 3), r5 = rnd(h, 4);
			// down the line, slowly, wrapping round to the root (where it's hidden in the thick of it); more cubes up top
			final float drift = look.flow() * (0.6F + 0.8F * r2);
			final float u = (r1 + time * drift) % 1.0F;
			final float s = (float) Math.pow(u, 1.3);
			if (s > shown) {
				continue;
			}
			curve.at(s, c, t);
			frame(t, right, n1, n2);
			// thick in the middle, thinning out, now and then a stray further out (the ragged edge)
			final float out = (float) Math.pow(r3, 0.6) * (r4 < 0.12F ? 1.55F : 1.0F);
			final float radius = Mth.lerp((float) Math.pow(s, 0.85), look.rootRadius(), look.tipRadius());
			final float spin = (1.2F + 3.0F * r5) * ((h & 64) != 0 ? 1.0F : -1.0F);
			final float angle = r2 * Mth.TWO_PI + spin * time;
			final float cos = Mth.cos(angle), sin = Mth.sin(angle);
			// each loop a little out of round, and breathing in and out on its own
			final float wob = 1.0F + 0.12F * Mth.sin(time * (2.0F + 2.0F * r4) + r1 * 20.0F);
			final double rr = radius * out * wob;
			final double along = (r4 - 0.5F) * look.px() * 1.2F * Mth.sin(time * 1.7F + r3 * 9.0F);
			final double flat = sin * look.squash();
			pos[0] = c[0] + (n1[0] * cos + n2[0] * flat) * rr + t[0] * along;
			pos[1] = c[1] + (n1[1] * cos + n2[1] * flat) * rr + t[1] * along;
			pos[2] = c[2] + (n1[2] * cos + n2[2] * flat) * rr + t[2] * along;
			morph.move(s, cos, sin, h, pos);
			// the swarm's own cubes: mixed sizes, smaller toward the tip, each tumbling on its own axis
			final float half = look.px() * 0.5F * (1.0F - NanoCubes.GAP) * (0.55F + 0.95F * r5 * r5) * (1.0F - 0.35F * s);
			v.set(rnd(h, 5) - 0.5F, rnd(h, 6) - 0.5F, rnd(h, 7) - 0.5F);
			if (v.lengthSquared() < 1.0E-4F) {
				v.set(0.0F, 1.0F, 0.0F);
			}
			v.normalize();
			turn.rotationAxis((2.0F + 6.0F * rnd(h, 8)) * time * ((h & 128) != 0 ? 1.0F : -1.0F), v.x, v.y, v.z);
			axes(turn, half, axes);
			sink.cube(pos[0], pos[1], pos[2], axes, paint.color(s, h));
			if (energy > 0.0F && glowK > 0.0F && (h & 7) == 0) {
				// now and then a cube catches the light inside: the amethyst glints between them, dimmer as energy runs low
				final float glint = 0.55F + 0.45F * Mth.sin(time * (3.0F + 3.0F * r3) + r1 * 30.0F);
				axes(turn, half * 1.5F, axes);
				sink.glow(pos[0], pos[1], pos[2], axes, Glow.color(0.6F * energy * glint * glowK, 0.25F));
			}
		}
		// the light in the thick of it, down the middle
		if (energy > 0.0F && glowK > 0.0F) {
			final int steps = 8;
			for (int k = 0; k < steps; k++) {
				final float s = (k + 0.5F) / steps;
				if (s > shown) {
					break;
				}
				curve.at(s, c, t);
				frame(t, right, n1, n2);
				final float radius = Mth.lerp((float) Math.pow(s, 0.85), look.rootRadius(), look.tipRadius()) * 0.5F;
				if (radius < look.px() * 1.2F) {
					break; // (too thin to light from inside: only the glints)
				}
				final float pulse = 0.8F + 0.2F * Mth.sin(time * 2.4F + k * 0.7F + seed);
				final float len = look.px() * 1.2F;
				axes[0] = (float) n1[0] * radius;
				axes[1] = (float) n1[1] * radius;
				axes[2] = (float) n1[2] * radius;
				axes[3] = (float) t[0] * len;
				axes[4] = (float) t[1] * len;
				axes[5] = (float) t[2] * len;
				axes[6] = (float) n2[0] * radius * look.squash();
				axes[7] = (float) n2[1] * radius * look.squash();
				axes[8] = (float) n2[2] * radius * look.squash();
				sink.glow(c[0], c[1], c[2], axes, Glow.color(0.35F * energy * pulse * glowK, 0.2F));
			}
		}
	}

	/** Two ways across the line, square to it and each other. */
	private static void frame(final double[] t, final double @org.jspecify.annotations.Nullable [] right, final double[] n1, final double[] n2) {
		double rx, ry, rz;
		if (right != null) {
			rx = right[0];
			ry = right[1];
			rz = right[2];
		} else if (Math.abs(t[1]) < 0.9) {
			rx = 0.0;
			ry = 1.0;
			rz = 0.0;
		} else {
			rx = 1.0;
			ry = 0.0;
			rz = 0.0;
		}
		final double dot = rx * t[0] + ry * t[1] + rz * t[2];
		rx -= t[0] * dot;
		ry -= t[1] * dot;
		rz -= t[2] * dot;
		double len = Math.sqrt(rx * rx + ry * ry + rz * rz);
		if (len < 1.0E-5) {
			// (the way across lies along the line: take any other)
			rx = Math.abs(t[0]) < 0.9 ? 1.0 : 0.0;
			ry = 0.0;
			rz = Math.abs(t[0]) < 0.9 ? 0.0 : 1.0;
			final double d2 = rx * t[0] + rz * t[2];
			rx -= t[0] * d2;
			ry -= t[1] * d2;
			rz -= t[2] * d2;
			len = Math.sqrt(rx * rx + ry * ry + rz * rz);
		}
		n1[0] = rx / len;
		n1[1] = ry / len;
		n1[2] = rz / len;
		n2[0] = t[1] * n1[2] - t[2] * n1[1];
		n2[1] = t[2] * n1[0] - t[0] * n1[2];
		n2[2] = t[0] * n1[1] - t[1] * n1[0];
	}

	private static void axes(final Quaternionf turn, final float half, final float[] out) {
		final Vector3f a = new Vector3f();
		turn.transform(half, 0.0F, 0.0F, a);
		out[0] = a.x;
		out[1] = a.y;
		out[2] = a.z;
		turn.transform(0.0F, half, 0.0F, a);
		out[3] = a.x;
		out[4] = a.y;
		out[5] = a.z;
		turn.transform(0.0F, 0.0F, half, a);
		out[6] = a.x;
		out[7] = a.y;
		out[8] = a.z;
	}

	/** A steady random number 0 to 1 for this cube, the {@code k}th. */
	private static float rnd(final int hash, final int k) {
		return (NanoCubes.hash(hash, k, 3, 17) & 0xFFFF) / 65536.0F;
	}
}
