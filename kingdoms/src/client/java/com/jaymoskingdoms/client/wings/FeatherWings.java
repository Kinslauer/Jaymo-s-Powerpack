package com.jaymoskingdoms.client.wings;

import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.dragons.GrownWings.Mesh;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A bird's wings: an arm of three bones with the long flight feathers off its hand, shorter ones off its forearm and upper arm,
 * and two rows of coverts laid over their roots. Every feather is its own bent strip, so in the air they spread and bend with
 * the beat, and shut they slide over one another and lie along the body.
 *
 * <p>How each is built, held and folded is in {@code wings/<name>.json}, which {@code tools/gen_creature_wings.py} also reads to
 * paint its feathers, one column of the skin to a kind. Lengths are the wearer's model pixels (x out to the side, y down,
 * z behind).
 */
public final class FeatherWings implements HeldWings.Shape {
	/** How far along a feather it bends; and for one far off. */
	private static final double[] BENDS = {0.38, 0.72, 1.0}, FEW_BENDS = {1.0};

	/** What {@code wings/<name>.json} holds. */
	private static final class Form {
		double tilt, dense = 1.0, upper, fore, hand, thick;
		double[] shoulder, arm;
		Row pri, sec, ter;
		Fold fold;
	}

	/** A row of flight feathers: how many, how long the first and the last are, how wide. */
	private static final class Row {
		int n;
		double len, len0, w;
	}

	/** Shut: the ways the upper arm, the forearm and the hand point, the feathers, and the wing's top; how the feathers fan; a breath's sway. */
	private static final class Fold {
		double[] u, f, g, d, n, fan;
		double sway;
	}

	/** The ways the three bones point, each feather at its root and its tip, and the wing's top. */
	private record Pose(Vec3 upper, Vec3 fore, Vec3 hand, Vec3[][] primaries, Vec3[][] secondaries, Vec3[][] tertials, Vec3 top) {
	}

	/** One kind of feather's column of the skin. */
	private record Column(int x, int width, int length) {
	}

	private final Form form;
	private final Column[] primary, secondary, covert, lesser;
	private final Column tertial;
	private final int width, height, arm;

	private FeatherWings(Form s) {
		this.form = s;
		int[] x = {1};
		this.primary = new Column[] {column(x, s.pri.w, s.pri.len), column(x, s.pri.w, s.pri.len)};
		this.secondary = new Column[] {column(x, s.sec.w, s.sec.len), column(x, s.sec.w, s.sec.len)};
		this.tertial = column(x, s.ter.w, s.ter.len);
		this.covert = new Column[] {column(x, s.sec.w * 1.05, s.sec.len * 0.56), column(x, s.sec.w * 1.05, s.sec.len * 0.56)};
		this.lesser = new Column[] {column(x, s.sec.w * 1.05, s.sec.len * 0.36)};
		this.arm = x[0];
		this.width = x[0] + 5;
		this.height = Math.max(this.primary[0].length, Math.max(this.secondary[0].length, this.tertial.length)) + 2;
	}

	private Column column(int[] x, double width, double length) {
		Column c = new Column(x[0], Math.max(3, (int) Math.round(width * this.form.dense)), (int) Math.round(length * this.form.dense));
		x[0] += c.width + 1;
		return c;
	}

	/** The wings of {@code assets/jaymoskingdoms/wings/<name>.json}. */
	public static FeatherWings load(String name) {
		return new FeatherWings(read(name, Form.class));
	}

	static <T> T read(String name, Class<T> type) {
		String path = "/assets/jaymoskingdoms/wings/" + name + ".json";
		try (InputStream in = FeatherWings.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("no wings " + path);
			}
			return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
		} catch (IOException e) {
			throw new IllegalStateException("couldn't read " + path, e);
		}
	}

	@Override
	public Mesh held(Hold h, int side, boolean up, boolean fine) {
		Pose shut = h.open() < 1.0 ? shut(h.breath()) : null, open = h.open() > 0.0 ? fly(h) : null;
		Pose pose = shut == null ? open : open == null ? shut : mix(shut, open, h.open());
		Mesh out = new Mesh();
		new Pen(out, pose.top, side, up ? -1.0 : 1.0, fine ? BENDS : FEW_BENDS, h.pitch()).feathers(pose);
		return out.trim();
	}

	/** A way out from the body: {@code rise} degrees over level, swung {@code sweep} degrees back. */
	static Vec3 way(double rise, double sweep) {
		double r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new Vec3(Math.cos(r) * Math.cos(s), -Math.sin(r), Math.cos(r) * Math.sin(s));
	}

	private static Vec3 turn(Vec3 a, Vec3 b, double t) {
		double o = Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0));
		if (o < 1.0E-3) {
			return a.lerp(b, t).normalize();
		}
		Vec3 to = o > 3.1 ? b.add(0.05, -0.05, 0.0).normalize() : b;
		double sin = Math.sin(o);
		return a.scale(Math.sin((1.0 - t) * o) / sin).add(to.scale(Math.sin(t * o) / sin)).normalize();
	}

	/** In the air: pushed down spread and flat, drawn up with the wrist folded in, the feathers bending against the way it goes. */
	private Pose fly(Hold h) {
		double at = h.phase() + 0.3 * Math.cos(h.phase()), power = h.power();
		double[] a = h.arm() == null ? this.form.arm : h.arm();
		double beat = Math.sin(at) * power, wrist = Math.sin(at - 0.5) * power, hand = Math.sin(at - 1.0) * power;
		double rising = Math.max(0.0, Math.cos(at)) * power, push = -Math.cos(at - 0.35) * power, flex = 0.30 * push + h.lift();
		Vec3 u = way(a[0] + 30.0 * beat, a[1] + 8.0 * beat), f = way(a[2] + 24.0 * wrist - 26.0 * rising, a[3] + 6.0 * wrist + 30.0 * rising);
		Vec3 g = way(a[4] + 22.0 * hand - 30.0 * rising, a[5] + 34.0 * rising), behind = way(9.0 * push, 96.0);
		return new Pose(u, f, g, spread(this.form.pri.n, g, turn(g, behind, 0.86), 1.25 * flex, -0.6 * flex),
			spread(this.form.sec.n, turn(g, behind, 0.9), behind, 0.55 * flex, 0.0),
			spread(this.form.ter.n, behind, way(4.0 * push, 104.0), 0.3 * flex, 0.0), f.cross(behind).normalize());
	}

	/** Feathers fanned from one way to another, the first bent up at its tip by {@code bend} and the last by {@code more} more. */
	private static Vec3[][] spread(int n, Vec3 from, Vec3 to, double bend, double more) {
		Vec3[][] out = new Vec3[n][];
		for (int i = 0; i < n; i++) {
			double k = n > 1 ? i / (n - 1.0) : 0.0;
			Vec3 d = turn(from, to, Math.pow(k, 0.8) * 0.97 + 0.03);
			out[i] = new Vec3[] {d, d.add(0.0, -(bend + more * k), 0.0).normalize()};
		}
		return out;
	}

	private Pose shut(double breathed) {
		Fold f = this.form.fold;
		double breath = breathed * f.sway;
		return new Pose(new Vec3(f.u[0] + breath, f.u[1] - breath, f.u[2]).normalize(), vec(f.f).normalize(), vec(f.g).normalize(),
			laid(this.form.pri.n, -0.35, -0.6), laid(this.form.sec.n, 0.45, 0.0), laid(this.form.ter.n, 0.5, 1.0), vec(f.n).normalize());
	}

	private Vec3[][] laid(int n, double apart, double off) {
		Vec3 d = vec(this.form.fold.d), fan = vec(this.form.fold.fan);
		Vec3[][] out = new Vec3[n][];
		for (int i = 0; i < n; i++) {
			Vec3 e = d.add(fan.scale((i - (n - 1) / 2.0) * apart + off)).normalize();
			out[i] = new Vec3[] {e, e};
		}
		return out;
	}

	private static Pose mix(Pose a, Pose b, double t) {
		return new Pose(turn(a.upper, b.upper, t), turn(a.fore, b.fore, t), turn(a.hand, b.hand, t), mix(a.primaries, b.primaries, t),
			mix(a.secondaries, b.secondaries, t), mix(a.tertials, b.tertials, t), turn(a.top, b.top, t));
	}

	private static Vec3[][] mix(Vec3[][] a, Vec3[][] b, double t) {
		Vec3[][] out = new Vec3[a.length][];
		for (int i = 0; i < a.length; i++) {
			out[i] = new Vec3[] {turn(a[i][0], b[i][0], t), turn(a[i][1], b[i][1], t)};
		}
		return out;
	}

	private static Vec3 vec(double[] v) {
		return new Vec3(v[0], v[1], v[2]);
	}

	/** Draws one wing on its side of the body, turned up off a back if its wearer stands upright. */
	private final class Pen {
		private final Mesh out;
		private final Vec3 top;
		private final int side;
		private final double y, cos, sin;
		private final double[] bends;

		Pen(Mesh out, Vec3 top, int side, double y, double[] bends, double pitch) {
			double by = FeatherWings.this.form.tilt == 0.0 ? 0.0 : (FeatherWings.this.form.tilt + pitch) * Mth.DEG_TO_RAD;
			this.out = out;
			this.top = top;
			this.side = side;
			this.y = y;
			this.bends = bends;
			this.cos = Math.cos(by);
			this.sin = Math.sin(by);
		}

		private void corner(Vec3 p, Vec3 n, double u, double v) {
			double[] o = FeatherWings.this.form.shoulder;
			double py = p.y - o[1], pz = p.z - o[2];
			this.out.corner(p.x * this.side / 16.0, (o[1] + py * this.cos + pz * this.sin) * this.y / 16.0, (o[2] + pz * this.cos - py * this.sin) / 16.0, u, v,
				n.x * this.side, (n.y * this.cos + n.z * this.sin) * this.y, n.z * this.cos - n.y * this.sin);
		}

		/** One feather from its root, its way turning from {@code way[0]} to {@code way[1]} ({@code bend} of it), {@code off} over the wing's middle. */
		private void feather(Vec3 root, Vec3[] way, double length, double wide, Column kind, double off, double bend) {
			int w = FeatherWings.this.width, h = FeatherWings.this.height;
			Vec3 at = root.add(this.top.scale(off)), across = null;
			double from = 0.0;
			for (double to : this.bends) {
				Vec3 d = turn(way[0], way[1], to * bend), next = at.add(d.scale((to - from) * length)), side = this.top.cross(d).normalize().scale(wide / 2.0);
				Vec3 near = across == null ? side : across;
				double u0 = kind.x / (double) w, u1 = (kind.x + kind.width) / (double) w;
				double v0 = (1.0 + from * kind.length) / h, v1 = (1.0 + to * kind.length) / h;
				corner(at.subtract(near), this.top, u0, v0);
				corner(next.subtract(side), this.top, u0, v1);
				corner(next.add(side), this.top, u1, v1);
				corner(at.add(near), this.top, u1, v0);
				at = next;
				across = side;
				from = to;
			}
		}

		void feathers(Pose c) {
			Form s = FeatherWings.this.form;
			Vec3 shoulder = vec(s.shoulder), elbow = shoulder.add(c.upper.scale(s.upper)), wrist = elbow.add(c.fore.scale(s.fore)), tip = wrist.add(c.hand.scale(s.hand));
			double gap = Math.max(0.05, s.thick * 0.075);
			for (int i = 0; i < c.primaries.length; i++) {
				double k = i / (c.primaries.length - 1.0);
				feather(tip.lerp(wrist, k * 0.97), c.primaries[i], Mth.lerp(k, s.pri.len, s.pri.len0) * (i == 0 ? 0.9 : 1.0), s.pri.w,
					FeatherWings.this.primary[i & 1], -gap * (3.0 + i * 0.55), 1.0);
			}
			for (int i = 0; i < c.secondaries.length; i++) {
				double k = i / (c.secondaries.length - 1.0);
				feather(wrist.lerp(elbow, k * 0.94 + 0.03), c.secondaries[i], Mth.lerp(k, s.sec.len, s.sec.len0), s.sec.w,
					FeatherWings.this.secondary[i & 1], gap * (1.0 + i * 0.5), 1.0);
			}
			for (int i = 0; i < c.tertials.length; i++) {
				double k = (i + 0.5) / c.tertials.length;
				feather(elbow.lerp(shoulder, k * 0.9), c.tertials[i], Mth.lerp(k, s.ter.len, s.ter.len0), s.ter.w, FeatherWings.this.tertial,
					gap * (5.0 + i * 0.5), 1.0);
			}
			// the coverts: a long row and a short one over the roots on top, a long one beneath
			Vec3[] joints = {tip, wrist, elbow, shoulder};
			row(c, joints, s.sec.len * 0.56, FeatherWings.this.covert, gap, gap * 9.0, s.thick * 0.5);
			row(c, joints, s.sec.len * 0.36, FeatherWings.this.lesser, gap, gap * 12.5, s.thick * 0.75);
			row(c, joints, s.sec.len * 0.5, FeatherWings.this.covert, gap, -gap * 9.0, s.thick * 0.5);
			double h = s.thick / 2.0;
			rod(shoulder, elbow, h * 1.25, h);
			rod(elbow, wrist, h, h * 0.8);
			rod(wrist, tip, h * 0.8, h * 0.35);
		}

		private void row(Pose c, Vec3[] joints, double length, Column[] kinds, double gap, double off, double forward) {
			Form s = FeatherWings.this.form;
			double wide = s.sec.w * 1.05;
			double[] bones = {s.hand * 1.15, s.fore * 1.2, s.upper * 1.1}, size = {0.9, 1.0, 1.0};
			Vec3[][][] over = {c.primaries, c.secondaries, c.tertials};
			int z = 0;
			for (int b = 0; b < 3; b++) {
				int n = Mth.ceil(bones[b] / wide);
				for (int i = 0; i < n; i++) {
					double k = (i + 0.5) / n;
					Vec3[] d = over[b][Math.min(over[b].length - 1, (int) Math.round(k * (over[b].length - 1)))];
					feather(joints[b].lerp(joints[b + 1], k).subtract(d[0].scale(forward)), d, length * size[b], wide, kinds[i % kinds.length],
						off + Math.signum(off) * gap * 0.28 * (z++ % 7), 0.5);
				}
			}
		}

		private void rod(Vec3 a, Vec3 b, double from, double to) {
			Vec3 on = b.subtract(a).normalize(), h = on.cross(this.top).normalize(), v = on.cross(h);
			double u0 = (FeatherWings.this.arm + 0.5) / FeatherWings.this.width, u1 = (FeatherWings.this.arm + 3.5) / FeatherWings.this.width;
			for (int i = 0; i < 4; i++) {
				double x = i < 2 ? 1.0 : -1.0, y = i == 0 || i == 3 ? 1.0 : -1.0;
				int e = (i + 1) % 4;
				double ex = e < 2 ? 1.0 : -1.0, ey = e == 0 || e == 3 ? 1.0 : -1.0;
				Vec3 p = h.scale(x).add(v.scale(y)), q = h.scale(ex).add(v.scale(ey)), n = p.add(q).normalize();
				corner(a.add(p.scale(from)), n, u0, 0.1);
				corner(a.add(q.scale(from)), n, u1, 0.1);
				corner(b.add(q.scale(to)), n, u1, 0.9);
				corner(b.add(p.scale(to)), n, u0, 0.9);
			}
		}
	}
}
