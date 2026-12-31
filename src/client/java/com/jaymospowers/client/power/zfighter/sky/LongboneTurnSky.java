package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.power.zfighter.farshore.wakes.LongboneTurn;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What stands off Longbone's ball as it turns over, seen from deep space ({@link LongboneTurn}): its ribs, lifted off it like fingers; what it
 * shakes off; and its great eye, shut from then on. The ball itself is {@link FarShoreSky}'s. Some 900 faces while it turns and 130 for the shut
 * eye, only out there and only where it's big enough to see.
 */
final class LongboneTurnSky {
	// ---- tuning ----
	/** Where along it its ribs are (of its radius; the pale bands on the ball), how far round from its back they reach (radians), in how many lengths, how thick, and how far their ends lift (of its radius). */
	private static final double[] RIBS = {-0.82, -0.536, -0.25, 0.036, 0.321, 0.607, 0.893};
	private static final double FROM = 0.12, REACHES = 2.35, THICK = 0.05, LIFTS = 0.42;
	private static final int LENGTHS = 14;
	/** The eye: half as long and half as high as it opens (radians), how big its iris is, how far that goes to look at you, and how many pieces it's laid in. */
	private static final double LONG = 0.62, HIGH = 0.3, IRIS = 0.25, LOOKS = 0.14;
	private static final int ALONG = 22, ROWS = 4, STEPS = 3;
	/** What it shakes off: how many pieces, how long each is seen (ticks), and how far it flies (of its radius). */
	private static final int CRUMBS = 150, CRUMBS_LOW = 40;
	private static final double SEEN = 150.0, FLIES = 0.75;
	private static final int BONE = 0xE0D6BC, SHADE = 0x140C10, HIDE = 0x74503A, LID = 0x8A6248, RIM = 0x56200C, WHITE = 0xE2D6BC, AMBER = 0xF09A30, GOLD = 0xFFDC88, PUPIL = 0x0C0708;

	private LongboneTurnSky() {
	}

	/** One frame of it: how it's seen, how big it is, its sun's way, and the time. */
	private record Look(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, double radius, Vec3 sun, LongboneTurn.State state, double time, double roll) {
		/** Where the point {@code own} of its body (1 on its face) is from you. */
		Vec3 from(Vec3 own) {
			return this.disc.to().add(LongboneTurn.space(own, this.time, this.roll).scale(this.radius));
		}

		/** Whether that's before its ball rather than behind it (what's beside it may be either). */
		boolean before(Vec3 from) {
			return from.dot(from.subtract(this.disc.to())) < 0.0;
		}

		float[] at(Vec3 from, float nearer) {
			double by = (this.disc.at() - nearer) / Math.max(1.0E-3, from.length());
			return new float[] {(float) (from.x * by), (float) (from.y * by), (float) (from.z * by)};
		}

		/** {@code rgb} on what faces {@code own}, as the ball's own faces are lit; never darker than {@code least}. */
		int lit(int rgb, Vec3 own, float least) {
			float day = (float) Mth.clamp(LongboneTurn.space(own, this.time, this.roll).normalize().dot(this.sun) * 1.4 + 0.25, least, 1.0);
			return 0xFF000000 | HighSkyClient.mix(SHADE, rgb, day);
		}

		void quad(float[] a, int ka, float[] b, int kb, float[] c, int kc, float[] d, int kd) {
			HighSkyClient.quad(this.buffer, this.pose, a, ka, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, b, kb, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, c, kc, HighSkyClient.WHITE_U,
				HighSkyClient.WHITE_V, d, kd, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
		}
	}

	static void draw(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, double radius, Vec3 sun, LongboneTurn.State state, double time, boolean few) {
		if (state.turns() == 0) {
			return;
		}
		Look look = new Look(buffer, pose, disc, radius, sun, state, time, state.roll(time));
		eye(look, state.open(time));
		if (state.age(time) < LongboneTurn.OVER) {
			ribs(look, state.ribs(time));
			crumbs(look, state.age(time), few ? CRUMBS_LOW : CRUMBS);
		}
	}

	private static void ribs(Look look, double lift) {
		if (lift < 0.01) {
			return;
		}
		for (double z : RIBS) {
			double round = Math.sqrt(1.0 - z * z);
			for (int side = -1; side <= 1; side += 2) {
				Vec3[] at = new Vec3[LENGTHS + 1];
				Vec3[] own = new Vec3[LENGTHS + 1];
				for (int i = 0; i <= LENGTHS; i++) {
					double t = i / (double) LENGTHS, a = FROM + (REACHES - FROM) * t * (1.0 - 0.18 * lift), out = 1.004 + lift * LIFTS * Math.pow(t, 1.3);
					own[i] = new Vec3(side * Math.sin(a) * round * out, Math.cos(a) * round * out, z * (1.0 + 0.12 * lift * t));
					at[i] = look.from(own[i]);
				}
				// (each joint's own way across, so the lengths meet)
				Vec3[] over = new Vec3[LENGTHS + 1];
				for (int i = 0; i <= LENGTHS; i++) {
					Vec3 across = at[Math.min(LENGTHS, i + 1)].subtract(at[Math.max(0, i - 1)]).cross(at[i]);
					Vec3 way = across.lengthSqr() < 1.0E-9 ? Vec3.ZERO : across.normalize();
					// (end on to you, where it turns away, it doesn't swing round)
					if (i > 0 && way.dot(over[i - 1]) < 0.0) {
						way = over[i - 1].normalize();
					}
					over[i] = way.scale(look.radius() * THICK * (0.4 + 0.6 * lift) * wide(i));
				}
				for (int i = 0; i < LENGTHS; i++) {
					Vec3 a = at[i], b = at[i + 1];
					float near = look.before(a) || look.before(b) ? 1.2F : -0.3F;
					// (its lit side and its dark one, so it reads as round)
					int ka = look.lit(BONE, own[i], 0.16F), kb = look.lit(BONE, own[i + 1], 0.16F), da = HighSkyClient.mix(ka, SHADE, 0.45F) | 0xFF000000, db = HighSkyClient.mix(kb, SHADE, 0.45F) | 0xFF000000;
					look.quad(look.at(a.add(over[i]), near), ka, look.at(b.add(over[i + 1]), near), kb, look.at(b, near), kb, look.at(a, near), ka);
					look.quad(look.at(a, near), ka, look.at(b, near), kb, look.at(b.subtract(over[i + 1]), near), db, look.at(a.subtract(over[i]), near), da);
				}
			}
		}
	}

	/** Rounded off at its root, thickest just past it, and to a point. */
	private static double wide(int i) {
		double t = i / (double) LENGTHS;
		return Math.min(1.0, 0.35 + 6.0 * t) * Math.sqrt(Math.max(0.0, 1.0 - t * t)) * (1.0 - 0.35 * t);
	}

	private static void crumbs(Look look, double age, int many) {
		for (int i = 0; i < many; i++) {
			double born = LongboneTurn.ROLLS - 15 + (LongboneTurn.ROLLED - LongboneTurn.ROLLS) * jag(i, 0), t = (age - born) / SEEN;
			if (t <= 0.0 || t >= 1.0) {
				continue;
			}
			// (left behind by its skin where it was then, and flung on the way that was going)
			double z = jag(i, 1) * 1.8 - 0.9, a = jag(i, 2) * Math.PI * 2.0, round = Math.sqrt(1.0 - z * z);
			double was = look.state().roll(look.state().start() + born);
			Vec3 own = new Vec3(Math.sin(a) * round, Math.cos(a) * round, z), on = new Vec3(-own.y, own.x, 0.0);
			double far = FLIES * (0.4 + 0.6 * jag(i, 3)) * (1.0 - Math.pow(1.0 - t, 2.0));
			Vec3 from = look.disc().to().add(LongboneTurn.space(own.scale(1.01 + far * 0.6).add(on.scale(far * 0.7)), look.time(), was).scale(look.radius()));
			double wide = look.radius() * (0.012 + 0.03 * jag(i, 4) * jag(i, 4)) * (1.0 - t * t);
			Vec3 side = from.cross(new Vec3(0.0, 1.0, 0.0)).normalize().scale(wide), up = side.cross(from).normalize().scale(wide);
			float near = look.before(from) ? 1.4F : -0.4F;
			int colour = look.lit(i % 5 == 0 ? BONE : i % 2 == 0 ? HIDE : LID, own, 0.12F);
			look.quad(look.at(from.add(side), near), colour, look.at(from.add(up), near), colour, look.at(from.subtract(side), near), colour, look.at(from.subtract(up), near), colour);
		}
	}

	// ---------------------------------------------------------------- the eye

	/** A place in the eye: {@code u} along it and {@code v} up it (radians from its middle), on its body. */
	private static Vec3 in(Vec3 eye, Vec3 along, Vec3 up, double u, double v) {
		return eye.add(along.scale(Math.tan(u))).add(up.scale(Math.tan(v))).normalize();
	}

	/** How far from its middle line its lids are at {@code u}, this far {@code open}. */
	private static double lid(double u, double open) {
		double t = u / LONG;
		return HIGH * open * Math.max(0.0, 1.0 - t * t);
	}

	private static void eye(Look look, double open) {
		Vec3 eye = look.state().eye(), head = new Vec3(0.0, 0.0, 1.0);
		if (eye.lengthSqr() < 0.5 || !look.before(look.from(eye))) {
			return;
		}
		Vec3 along = head.subtract(eye.scale(eye.z));
		along = along.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0).subtract(eye.scale(eye.x)).normalize() : along.normalize();
		Vec3 up = eye.cross(along).normalize();
		if (LongboneTurn.space(up, look.time(), look.roll()).y < 0.0) {
			up = up.scale(-1.0);
		}
		// the hide round it, heavy over it and under it
		for (int i = 0; i < ALONG; i++) {
			double a = LONG * 1.12 * (2.0 * i / ALONG - 1.0), b = LONG * 1.12 * (2.0 * (i + 1) / ALONG - 1.0);
			for (int half = -1; half <= 1; half += 2) {
				double oa = brow(a), ob = brow(b), sa = seam(a, open), sb = seam(b, open);
				strip(look, eye, along, up, a, b, half * sa, half * sb, half * (sa + (oa - sa) * 0.45), half * (sb + (ob - sb) * 0.45), RIM, LID, 0.15F);
				strip(look, eye, along, up, a, b, half * (sa + (oa - sa) * 0.45), half * (sb + (ob - sb) * 0.45), half * oa, half * ob, LID, HIDE, 0.15F);
				// (the line of it, shut)
				strip(look, eye, along, up, a, b, half * lid(a, open), half * lid(b, open), half * sa, half * sb, PUPIL, RIM, 0.2F);
			}
		}
		if (open < 0.02) {
			return;
		}
		for (int i = 0; i < ALONG; i++) {
			double a = LONG * (2.0 * i / ALONG - 1.0), b = LONG * (2.0 * (i + 1) / ALONG - 1.0);
			for (int half = -1; half <= 1; half += 2) {
				// (in the lids' shade at its edges; in rows, or the flat of a tall piece would stand out before the iris)
				for (int row = 0; row < ROWS; row++) {
					double in = row / (double) ROWS, out = (row + 1.0) / ROWS;
					strip(look, eye, along, up, a, b, half * lid(a, open) * in, half * lid(b, open) * in, half * lid(a, open) * out, half * lid(b, open) * out, shade(in), shade(out), 0.4F);
				}
			}
		}
		// what it looks with, turned to whoever's looking
		Vec3 you = LongboneTurn.body(look.disc().to().scale(-1.0).normalize(), look.time(), look.roll());
		double gu = Mth.clamp(you.dot(along), -LOOKS, LOOKS), gv = Mth.clamp(you.dot(up), -LOOKS * 0.5, LOOKS * 0.5);
		int round = 32;
		for (int i = 0; i < round; i++) {
			double a = Math.PI * 2.0 * i / round, b = Math.PI * 2.0 * (i + 1) / round;
			ring(look, eye, along, up, gu, gv, a, b, 0.0, IRIS * 0.55, open, GOLD, AMBER, 1.0, 0.7F);
			ring(look, eye, along, up, gu, gv, a, b, IRIS * 0.55, IRIS, open, AMBER, RIM, 1.0, 0.7F);
			ring(look, eye, along, up, gu, gv, a, b, 0.0, IRIS * 0.86, open, PUPIL, PUPIL, 0.2, 1.0F);
		}
	}

	/** The white of it, {@code out} of the way from its middle line to its lids. */
	private static int shade(double out) {
		return HighSkyClient.mix(WHITE, RIM, (float) (0.6 * out * out));
	}

	/** How far out the hide round it goes at {@code u}. */
	private static double brow(double u) {
		double t = u / (LONG * 1.12);
		return HIGH * 1.45 * Math.sqrt(Math.max(0.0, 1.0 - t * t));
	}

	/** How far from its middle line the edge of a lid is: a line's width, when it's shut. */
	private static double seam(double u, double open) {
		double t = u / (LONG * 1.12);
		return Math.max(lid(u, open), 0.022 * Math.sqrt(Math.max(0.0, 1.0 - t * t)));
	}

	private static void strip(Look look, Vec3 eye, Vec3 along, Vec3 up, double a, double b, double a0, double b0, double a1, double b1, int in, int out, float nearer) {
		piece(look, new Vec3[] {in(eye, along, up, a, a0), in(eye, along, up, b, b0), in(eye, along, up, b, b1), in(eye, along, up, a, a1)}, new int[] {in, in, out, out}, nearer, 0.1F);
	}

	/** A piece of a ring about where it looks, squeezed {@code thin} for the slit, and cut off by its lids. */
	private static void ring(Look look, Vec3 eye, Vec3 along, Vec3 up, double gu, double gv, double a, double b, double near, double far, double open, int in, int out, double thin, float nearer) {
		// (in steps, as the white of it is in rows)
		for (int i = 0; i < STEPS; i++) {
			float s = i / (float) STEPS, t = (i + 1.0F) / STEPS;
			band(look, eye, along, up, gu, gv, a, b, Mth.lerp(s, near, far), Mth.lerp(t, near, far), open, HighSkyClient.mix(in, out, s), HighSkyClient.mix(in, out, t), thin, nearer);
		}
	}

	private static void band(Look look, Vec3 eye, Vec3 along, Vec3 up, double gu, double gv, double a, double b, double near, double far, double open, int in, int out, double thin, float nearer) {
		Vec3[] at = new Vec3[4];
		for (int k = 0; k < 4; k++) {
			double turn = k == 0 || k == 3 ? a : b, r = k < 2 ? near : far, u = gu + Math.cos(turn) * r * thin, v = gv + Math.sin(turn) * r, lid = lid(u, open);
			at[k] = in(eye, along, up, u, Mth.clamp(v, -lid, lid));
		}
		piece(look, at, new int[] {in, in, out, out}, nearer, thin < 1.0 ? 1.0F : 0.8F);
	}

	private static void piece(Look look, Vec3[] own, int[] rgb, float nearer, float least) {
		float[][] at = new float[4][];
		int[] lit = new int[4];
		for (int k = 0; k < 4; k++) {
			Vec3 from = look.from(own[k]);
			if (!look.before(from)) {
				return;
			}
			at[k] = look.at(from, nearer);
			lit[k] = look.lit(rgb[k], own[k], least);
		}
		look.quad(at[0], lit[0], at[1], lit[1], at[2], lit[2], at[3], lit[3]);
	}

	private static double jag(int i, int salt) {
		int h = i * 374761393 + salt * 668265263;
		h = (h ^ h >>> 13) * 1274126177;
		return ((h ^ h >>> 16) & 0xFFFF) / 65536.0;
	}
}
