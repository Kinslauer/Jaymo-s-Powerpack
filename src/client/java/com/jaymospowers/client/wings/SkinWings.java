package com.jaymospowers.client.wings;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A beast's skin wings that shut like a fan along its sides: an arm with an elbow, a fan of long fingers off the wrist that bend
 * along their whole length, and one unbroken skin over all of it down to the hip. The beat starts at the shoulder and runs
 * out to the tips, a little later joint by joint.
 *
 * <p>How each is built, held and folded is in {@code wings/<name>.json}, which {@code tools/gen_wyrm_wings.py} also reads to paint
 * its skin. Lengths are the wearer's model pixels (x out to the side, y down, z behind). Kingdoms' dragons wear the same wings
 * ({@code GrownWings}), which Powers can't reach; {@link WingRig} is the one for wings worn on a person's back.
 */
public final class SkinWings {
	/** A finger's lengths. */
	private static final int ALONG = 7;
	/** The skin's strips across a bay between two fingers, and across the sail between the arm and the body. */
	private static final int ACROSS = 4, SAIL = 6;
	/** How far the beat swings the upper arm, the forearm and a finger's tip (degrees up and down), and how much of that it swings forward. */
	private static final double UPPER_BEAT = 21.0, FORE_BEAT = 15.0, FINGER_BEAT = 15.0, FORWARD = 0.55;
	/** The elbow folding in on the way up (degrees). */
	private static final double RECOVER = 20.0;
	/** How late the wrist, then each finger, then a finger's own tip follow the shoulder (radians of the beat). */
	private static final double WRIST_LATE = 0.45, FINGER_LATE = 0.1, TIP_LATE = 1.25;
	private static final double RIPPLE = 0.014;
	/** Rows of bone colour under the painted skin. */
	private static final int STRIP = 6;

	/** What {@code wings/<name>.json} holds: see the class. */
	private static final class Shape {
		double[] spine, shoulder, hip, fingers, rise, sweep, arm;
		double upper, fore, droop, curl, belly, cut, thick, claw;
		/** The thumb's and the elbow spur's share of a claw. */
		double thumb = 1.0, spur = 1.0;
		/** Texels of its painting to a pixel. */
		double dense = 1.0;
		/** How many times a beat the skin ripples. */
		double ripple = 3.0;
		Fold fold;
	}

	/** Shut along its sides: the upper arm's way, the forearm's, and the shut fingers'. */
	private static final class Fold {
		double sway;
		double[] u, f, a, b, fan;
	}

	/**
	 * How they're held: {@code open} of the way from shut to spread (0-1), beating {@code power} hard, {@code phase} through the
	 * beat (radians); {@code breath} how far its back has risen (-1 to 1); {@code arm} held so instead of its own way (rise and
	 * sweep of the upper arm, then the forearm), or null.
	 */
	public record Hold(double open, double power, double phase, double breath, double @Nullable [] arm) {
	}

	/** Which way each bone points, each one long. */
	private record Chain(Vec3 upper, Vec3 fore, Vec3[][] hand) {
	}

	private record Joints(Vec3 spine, Vec3 shoulder, Vec3 hip, Vec3 elbow, Vec3 wrist, Vec3[][] fingers) {
	}

	/** Both wings' quads, ready to draw: x, y, z (blocks), u, v, then the normal, for each corner. */
	public static final class Mesh {
		private float[] at = new float[8 * 4 * 1024];
		private int n;

		public void corner(double x, double y, double z, double u, double v, double nx, double ny, double nz) {
			if (this.n + 8 > this.at.length) {
				this.at = java.util.Arrays.copyOf(this.at, this.at.length * 2);
			}
			float[] a = this.at;
			a[this.n++] = (float) x;
			a[this.n++] = (float) y;
			a[this.n++] = (float) z;
			a[this.n++] = (float) u;
			a[this.n++] = (float) v;
			a[this.n++] = (float) nx;
			a[this.n++] = (float) ny;
			a[this.n++] = (float) nz;
			if (this.n % 32 == 0) {
				face(this.n - 32);
			}
		}

		/** The quad at {@code q} wound so that the side its normals point out of is its front: the two sides are lit apart. */
		private void face(int q) {
			float[] a = this.at;
			float ax = a[q + 16] - a[q], ay = a[q + 17] - a[q + 1], az = a[q + 18] - a[q + 2], bx = a[q + 24] - a[q + 8], by = a[q + 25] - a[q + 9], bz = a[q + 26] - a[q + 10];
			float nx = a[q + 5] + a[q + 13] + a[q + 21] + a[q + 29], ny = a[q + 6] + a[q + 14] + a[q + 22] + a[q + 30], nz = a[q + 7] + a[q + 15] + a[q + 23] + a[q + 31];
			if ((ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz < 0.0F) {
				for (int i = 8; i < 16; i++) {
					float was = a[q + i];
					a[q + i] = a[q + i + 16];
					a[q + i + 16] = was;
				}
			}
		}

		/** Drawn in the space of the part they hang on, which {@code pose} is at. */
		public void draw(PoseStack pose, OrderedSubmitNodeCollector collector, RenderType skin, int light, int overlay, int colour) {
			collector.submitCustomGeometry(pose, skin, (at, buffer) -> draw(at, buffer, light, overlay, colour, false));
		}

		/** What glows on them, seen from both sides: glowing things are drawn from the front only. */
		public void glow(PoseStack pose, OrderedSubmitNodeCollector collector, RenderType skin, int light, int colour) {
			collector.submitCustomGeometry(pose, skin, (at, buffer) -> {
				draw(at, buffer, light, OverlayTexture.NO_OVERLAY, colour, false);
				draw(at, buffer, light, OverlayTexture.NO_OVERLAY, colour, true);
			});
		}

		private void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int colour, boolean back) {
			float[] a = this.at;
			for (int c = 0; c < this.n; c += 8) {
				// the back: each quad's corners the other way round
				int i = back ? c - c % 32 + 24 - c % 32 : c;
				out.addVertex(pose, a[i], a[i + 1], a[i + 2]).setColor(colour).setUv(a[i + 3], a[i + 4]).setOverlay(overlay).setLight(light)
					.setNormal(pose, a[i + 5], a[i + 6], a[i + 7]);
			}
		}
	}

	private final Shape shape;
	/** Where each corner of the skin lies in the painting, by piece, row and strip. */
	private final float[][][][] uv;
	private final int width, height;

	private SkinWings(Shape shape) {
		this.shape = shape;
		// the painting is the wing held out still, seen from above
		Vec3[][][] still = stretch(shape, joints(shape, fly(shape, 0.0, 0.0, shape.arm)), 0.0, 0.0, 0.0, 1);
		double x0 = 1.0E9, z0 = 1.0E9, x1 = -1.0E9, z1 = -1.0E9;
		for (Vec3[][] piece : still) {
			for (Vec3[] row : piece) {
				for (Vec3 p : row) {
					x0 = Math.min(x0, p.x);
					z0 = Math.min(z0, p.z);
					x1 = Math.max(x1, p.x);
					z1 = Math.max(z1, p.z);
				}
			}
		}
		this.width = Mth.ceil((x1 - x0) * shape.dense) + 2;
		this.height = Mth.ceil((z1 - z0) * shape.dense) + 2 + STRIP;
		this.uv = new float[still.length][][][];
		for (int i = 0; i < still.length; i++) {
			this.uv[i] = new float[still[i].length][still[i][0].length][];
			for (int a = 0; a < still[i].length; a++) {
				for (int c = 0; c < still[i][a].length; c++) {
					Vec3 p = still[i][a][c];
					this.uv[i][a][c] = new float[] {(float) (((p.x - x0) * shape.dense + 1.0) / this.width), (float) (((p.z - z0) * shape.dense + 1.0) / this.height)};
				}
			}
		}
	}

	/** The wings of {@code assets/jaymospowers/wings/<name>.json}. */
	public static SkinWings load(String name) {
		String path = "/assets/jaymospowers/wings/" + name + ".json";
		try (InputStream in = SkinWings.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("no wings " + path);
			}
			return new SkinWings(new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Shape.class));
		} catch (IOException e) {
			throw new IllegalStateException("couldn't read " + path, e);
		}
	}

	/** Both of them held so, in the part they hang on. Drawn with fewer bones and wider strips unless {@code fine}. */
	public Mesh held(Hold h, boolean fine) {
		Chain shut = h.open < 1.0 ? shut(this.shape, h.breath) : null;
		Chain open = h.open > 0.0 ? fly(this.shape, h.power, h.phase, h.arm == null ? this.shape.arm : h.arm) : null;
		Joints joints = joints(this.shape, shut == null ? open : open == null ? shut : mix(shut, open, h.open));
		Mesh out = new Mesh();
		Vec3[][][] skin = stretch(this.shape, joints, h.power * h.open, h.phase, h.open, fine ? 1 : 2);
		emit(out, this.shape, joints, skin, 1, fine ? 1 : 2, !fine);
		emit(out, this.shape, joints, skin, -1, fine ? 1 : 2, !fine);
		return out;
	}

	/** A way out from the body: {@code rise} degrees over level, swung {@code sweep} degrees back. */
	private static Vec3 way(double rise, double sweep) {
		double r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new Vec3(Math.cos(r) * Math.cos(s), -Math.sin(r), Math.cos(r) * Math.sin(s));
	}

	/** In the air, {@code phase} through its beat (radians), beating {@code power} hard (0 held out still). */
	private static Chain fly(Shape s, double power, double phase, double[] arm) {
		// pushed down faster than it's drawn up
		double at = phase + 0.35 * Math.cos(phase), hard = power;
		double beat = Math.sin(at) * hard, rising = Math.max(0.0, Math.cos(at)) * power, wrist = Math.sin(at - WRIST_LATE) * hard;
		Vec3[][] hand = new Vec3[s.fingers.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				double t = (k + 0.5) / ALONG, whip = Math.sin(at - WRIST_LATE - FINGER_LATE * i - TIP_LATE * t) * hard;
				hand[i][k] = way(s.rise[i] + s.droop * (0.45 - t) + FINGER_BEAT * (0.6 + 0.7 * t) * whip,
					s.sweep[i] + s.curl * (t - 0.3) + FINGER_BEAT * FORWARD * (0.6 + t) * whip);
			}
		}
		return new Chain(way(arm[0] + UPPER_BEAT * beat, arm[1] + UPPER_BEAT * FORWARD * beat),
			way(arm[2] + FORE_BEAT * wrist - RECOVER * rising, arm[3] + FORE_BEAT * FORWARD * wrist + RECOVER * rising), hand);
	}

	/** Fingers shut like a fan: each runs from way {@code a} to way {@code b} along its length, one lying over the next. */
	private static Vec3[][] shut(Shape s, double[] a, double[] b, double[] fan) {
		Vec3 from = vec(a).normalize(), to = vec(b).normalize(), over = vec(fan);
		Vec3[][] hand = new Vec3[s.fingers.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				hand[i][k] = turn(from, to, k / (ALONG - 1.0)).add(over.scale(i - (hand.length - 1) / 2.0)).normalize();
			}
		}
		return hand;
	}

	private static Chain shut(Shape s, double breathed) {
		Fold f = s.fold;
		double breath = breathed * f.sway;
		return new Chain(vec(f.u).add(breath, -breath, 0.0).normalize(), vec(f.f).normalize(), shut(s, f.a, f.b, f.fan));
	}

	/** Partway from one pose to another, each bone turning. */
	private static Chain mix(Chain a, Chain b, double t) {
		Vec3[][] hand = new Vec3[a.hand.length][ALONG];
		for (int i = 0; i < hand.length; i++) {
			for (int k = 0; k < ALONG; k++) {
				hand[i][k] = turn(a.hand[i][k], b.hand[i][k], t);
			}
		}
		return new Chain(turn(a.upper, b.upper, t), turn(a.fore, b.fore, t), hand);
	}

	/** Turned {@code t} of the way from one way to another. */
	private static Vec3 turn(Vec3 a, Vec3 b, double t) {
		if (t <= 0.0) {
			return a;
		}
		double o = Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0));
		if (o < 1.0E-3) {
			return a.lerp(b, t).normalize();
		}
		Vec3 to = o > 3.1 ? b.add(0.05, -0.05, 0.0).normalize() : b;
		double sin = Math.sin(o);
		return a.scale(Math.sin((1.0 - t) * o) / sin).add(to.scale(Math.sin(t * o) / sin)).normalize();
	}

	private static Joints joints(Shape s, Chain c) {
		Vec3 shoulder = vec(s.shoulder), elbow = shoulder.add(c.upper.scale(s.upper)), wrist = elbow.add(c.fore.scale(s.fore));
		Vec3[][] fingers = new Vec3[s.fingers.length][ALONG + 1];
		for (int i = 0; i < fingers.length; i++) {
			fingers[i][0] = wrist;
			for (int k = 0; k < ALONG; k++) {
				fingers[i][k + 1] = fingers[i][k].add(c.hand[i][k].scale(s.fingers[i] / ALONG));
			}
		}
		return new Joints(vec(s.spine), shoulder, vec(s.hip), elbow, wrist, fingers);
	}

	/** The skin hung on the bones: each bay's rows out from the wrist, then the sail's down from the arm. Every {@code skip}th strip of it. */
	private static Vec3[][][] stretch(Shape shape, Joints j, double power, double phase, double out, int skip) {
		double at = phase + 0.35 * Math.cos(phase);
		// it bellies out behind the way the wing is going: most as it's pushed down
		double belly = shape.belly * out * (0.75 - 0.45 * Math.cos(at) * power), cut = shape.cut;
		int count = j.fingers.length, across = ACROSS / skip;
		Vec3[][][] points = new Vec3[count][][];
		for (int i = 0; i < count - 1; i++) {
			Vec3[] near = j.fingers[i], far = j.fingers[i + 1];
			Vec3 behind = back(near[ALONG].subtract(j.wrist).cross(far[ALONG].subtract(j.wrist)));
			double reach = shape.fingers[i] * out;
			Vec3[][] bay = new Vec3[ALONG + 1][across + 1];
			for (int a = 0; a <= ALONG; a++) {
				for (int c = 0; c <= across; c++) {
					double w = c / (double) across, middle = Math.sin(Math.PI * w), s = a / (double) ALONG * (1.0 - cut * middle);
					double lift = belly * Math.sin(Math.PI * 0.8 * s) + ripple(shape, phase, s, i) * s * power;
					bay[a][c] = along(near, s).lerp(along(far, s), w).add(behind.scale(reach * middle * lift));
				}
			}
			points[i] = bay;
		}
		points[count - 1] = sail(shape, j, belly, phase, power, SAIL / skip);
		return points;
	}

	/** The skin from the arm down to its free edge, between the body (shoulder to hip) and the last finger: bent to all four edges. */
	private static Vec3[][] sail(Shape shape, Joints j, double belly, double phase, double power, int across) {
		Vec3 shoulder = j.shoulder, wrist = j.wrist, hip = j.hip;
		Vec3[] finger = j.fingers[j.fingers.length - 1];
		Vec3 tip = finger[ALONG], behind = back(wrist.subtract(shoulder).cross(tip.subtract(shoulder)));
		double bend = shape.upper / (shape.upper + shape.fore), reach = shape.upper + shape.fore;
		Vec3[][] sail = new Vec3[ALONG + 1][across + 1];
		for (int a = 0; a <= ALONG; a++) {
			double v = a / (double) ALONG;
			Vec3 inner = shoulder.lerp(hip, v), outer = finger[a];
			for (int c = 0; c <= across; c++) {
				double u = c / (double) across, middle = Math.sin(Math.PI * u);
				Vec3 top = u < bend ? shoulder.lerp(j.elbow, u / bend) : j.elbow.lerp(wrist, (u - bend) / (1.0 - bend));
				Vec3 foot = hip.lerp(tip, u).lerp(top, shape.cut * 1.3 * middle);
				Vec3 edges = top.scale(1.0 - v).add(foot.scale(v)).add(inner.scale(1.0 - u)).add(outer.scale(u));
				Vec3 corners = shoulder.scale((1.0 - u) * (1.0 - v)).add(wrist.scale(u * (1.0 - v))).add(hip.scale((1.0 - u) * v)).add(tip.scale(u * v));
				double lift = belly * 0.8 * Math.sin(Math.PI * 0.8 * v) + ripple(shape, phase, v, 5) * v * power;
				sail[a][c] = edges.subtract(corners).add(behind.scale(reach * middle * lift));
			}
		}
		return sail;
	}

	private static double ripple(Shape shape, double phase, double s, int piece) {
		return RIPPLE * Math.sin(phase * shape.ripple - s * 7.0 + piece * 1.4);
	}

	private static Vec3 along(Vec3[] finger, double s) {
		double at = s * ALONG;
		int k = Math.min(ALONG - 1, (int) at);
		return finger[k].lerp(finger[k + 1], at - k);
	}

	/** This way, one long, turned to point behind. */
	private static Vec3 back(Vec3 n) {
		return n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : n.normalize().scale(n.z < 0.0 ? -1.0 : 1.0);
	}

	private static Vec3 vec(double[] v) {
		return new Vec3(v[0], v[1], v[2]);
	}

	private void emit(Mesh out, Shape shape, Joints j, Vec3[][][] skin, int side, int skip, boolean few) {
		Pen pen = new Pen(out, side, this.width, this.height, shape.dense);
		for (int i = 0; i < skin.length; i++) {
			Vec3[][] g = skin[i], n = normals(g);
			for (int a = 0; a < g.length - 1; a++) {
				for (int c = 0; c < g[0].length - 1; c++) {
					pen.skin(g[a][c], n[a][c], this.uv[i][a][c * skip]);
					pen.skin(g[a + 1][c], n[a + 1][c], this.uv[i][a + 1][c * skip]);
					pen.skin(g[a + 1][c + 1], n[a + 1][c + 1], this.uv[i][a + 1][(c + 1) * skip]);
					pen.skin(g[a][c + 1], n[a][c + 1], this.uv[i][a][(c + 1) * skip]);
				}
			}
		}
		bones(shape, j, pen, few);
	}

	private static Vec3[][] normals(Vec3[][] g) {
		int rows = g.length - 1, columns = g[0].length - 1;
		Vec3[][] out = new Vec3[rows + 1][columns + 1];
		for (int a = 0; a <= rows; a++) {
			for (int c = 0; c <= columns; c++) {
				// the first row may be a single point, the wrist: the next one's then
				int row = Math.max(a, 1);
				Vec3 down = g[Math.min(rows, row + 1)][c].subtract(g[row - 1][c]), over = g[row][Math.min(columns, c + 1)].subtract(g[row][Math.max(0, c - 1)]);
				Vec3 n = down.cross(over);
				n = n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, -1.0, 0.0) : n.normalize();
				out[a][c] = n.y > 0.0 ? n.reverse() : n;
			}
		}
		return out;
	}

	/** Puts the wing's points on its side of the bone it hangs on. */
	private record Pen(Mesh out, int side, int width, int height, double dense) {
		private static final int ARM = 0, FINGER = 1, CLAW = 2;

		void skin(Vec3 p, Vec3 n, float[] uv) {
			corner(p, n, uv[0], uv[1]);
		}

		/** A length of bone: a square rod, thinner at one end, coloured from its own two rows of the painting. */
		void rod(Vec3 p, Vec3 q, double from, double to, int kind) {
			Vec3 on = q.subtract(p).normalize(), h = on.cross(Math.abs(on.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize(), v = on.cross(h);
			double a = from / 2.0 * 1.05, b = Math.max(to / 2.0 * 1.05, 0.12), length = Mth.clamp(q.distanceTo(p) * this.dense, 1.0, this.width - 2);
			double start = Math.abs(Math.round(p.x * 7.0 + p.z * 13.0 + kind * 31)) % Math.max(1, (int) (this.width - length - 1)) / (double) this.width, end = start + length / this.width;
			for (int i = 0; i < 4; i++) {
				double x = i < 2 ? 1.0 : -1.0, y = i == 0 || i == 3 ? 1.0 : -1.0;
				int e = (i + 1) % 4;
				double ex = e < 2 ? 1.0 : -1.0, ey = e == 0 || e == 3 ? 1.0 : -1.0;
				double row = this.height - STRIP + kind * 2 + (i & 1), top = (row + 0.15) / this.height, low = (row + 0.85) / this.height;
				Vec3 n = h.scale(x + ex).add(v.scale(y + ey)).normalize();
				corner(p.add(h.scale(x * a)).add(v.scale(y * a)), n, start, top);
				corner(p.add(h.scale(ex * a)).add(v.scale(ey * a)), n, start, low);
				corner(q.add(h.scale(ex * b)).add(v.scale(ey * b)), n, end, low);
				corner(q.add(h.scale(x * b)).add(v.scale(y * b)), n, end, top);
			}
		}

		private void corner(Vec3 p, Vec3 n, double u, double v) {
			this.out.corner(p.x * this.side / 16.0, p.y / 16.0, p.z / 16.0, u, v, n.x * this.side, n.y, n.z);
		}
	}

	/** {@code few}: a finger in three lengths and no claw at its end, for one far off. */
	private static void bones(Shape s, Joints j, Pen out, boolean few) {
		double t = s.thick, claw = s.claw;
		out.rod(j.spine, j.shoulder, 2.4 * t, 2.6 * t, Pen.ARM);
		limb(out, j.shoulder, j.elbow, 2.6 * t, 3.1 * t, 1.9 * t);
		limb(out, j.elbow, j.wrist, 2.0 * t, 2.2 * t, 1.5 * t);
		// a spur off the back of the elbow
		hook(out, j.elbow, j.elbow.subtract(j.shoulder).normalize().add(0.0, -0.5, 0.35), new Vec3(0.0, 0.1, 0.5), 7.5 * t * claw * s.spur, 1.5 * t);
		for (int i = 0; i < j.fingers.length; i++) {
			Vec3[] finger = j.fingers[i];
			double root = (1.45 - 0.12 * i) * t;
			for (int k = 0, next; k < ALONG; k = next) {
				next = few ? Math.min(ALONG, k + 3) : k + 1;
				out.rod(finger[k], finger[next], root * girth(k), root * girth(next), Pen.FINGER);
			}
			if (few) {
				continue;
			}
			hook(out, finger[ALONG], finger[ALONG].subtract(finger[ALONG - 1]), new Vec3(0.0, 0.35, 0.1), (5.0 - 0.5 * i) * t * claw, root * girth(ALONG));
		}
		// the thumb: up and out of the wrist, hooking forward over the leading edge
		Vec3 on = j.wrist.subtract(j.elbow).normalize();
		hook(out, j.wrist, on.scale(0.5).add(0.0, -1.0, -0.1), on.scale(0.55).add(0.0, 0.25, -0.35), 13.0 * t * claw * s.thumb, 1.7 * t);
	}

	/** How thick a finger is at its {@code k}th joint (of its root): narrowing, with a knuckle a third and two thirds down. */
	private static double girth(int k) {
		return 1.0 - 0.78 * k / ALONG + (k == 3 ? 0.28 : k == 5 ? 0.16 : 0.0);
	}

	/** A length of arm, swelling to its muscle a third of the way down. */
	private static void limb(Pen out, Vec3 from, Vec3 to, double start, double muscle, double end) {
		Vec3 swell = from.lerp(to, 0.35), narrow = from.lerp(to, 0.75);
		out.rod(from, swell, start, muscle, Pen.ARM);
		out.rod(swell, narrow, muscle, end * 1.1, Pen.ARM);
		out.rod(narrow, to, end * 1.1, end, Pen.ARM);
	}

	/** A claw {@code length} long from a point, setting off {@code way} and curling toward {@code curl}. */
	private static void hook(Pen out, Vec3 from, Vec3 way, Vec3 curl, double length, double thick) {
		Vec3 at = from, heading = way.normalize();
		for (int k = 0; k < 3; k++) {
			Vec3 next = at.add(heading.scale(length / 3.0));
			out.rod(at, next, thick * (1.0 - k * 0.33), thick * Math.max(0.0, 0.67 - k * 0.335), Pen.CLAW);
			at = next;
			heading = heading.add(curl.scale(0.7)).normalize();
		}
	}
}
