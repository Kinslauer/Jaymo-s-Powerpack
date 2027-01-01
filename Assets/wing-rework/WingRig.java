package com.jaymospowers.client.wings;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A bat's wing that flies as one does, for whoever grows them (Xanu, the Arsenal's forms): an arm with an elbow, a fan of long
 * fingers off the wrist that bend along their whole length, and one unbroken skin over all of it, from the finger that
 * leads down to the hip.
 *
 * <p>The beat starts at the shoulder and runs outward: the elbow folds in on the way up and snaps straight on the way down,
 * and every joint of a finger follows the one before it a little late, so the tips whip. The skin between the bones bellies
 * out behind the stroke, ripples, and hangs in a curve along its free edge. Neighbouring pieces of skin share their edge's
 * very points, so there is never a gap between them.
 *
 * <p>Everything is in the wearer's model pixels (x out to the side, y down, z behind). {@link #pose} works a wing out;
 * {@link #skin}, {@link #panes} and {@link #bones} hand it to whoever draws it.
 */
public final class WingRig {
	/** A finger's lengths, the skin's strips across a bay between two fingers, and across the sail between the arm's finger and the body. */
	private static final int ALONG = 7, ACROSS = 4, SAIL = 6;
	/** How far the beat swings the upper arm, the forearm and a finger's tip (degrees up and down), and how much of that it also swings forward. */
	private static final double UPPER_BEAT = 21.0, FORE_BEAT = 15.0, FINGER_BEAT = 15.0, FORWARD = 0.55;
	/** The elbow folding in on the way up (degrees). */
	private static final double RECOVER = 20.0;
	/** How late the wrist, then each finger, then a finger's own tip follow the shoulder (radians of the beat). */
	private static final double WRIST_LATE = 0.45, FINGER_LATE = 0.1, TIP_LATE = 1.25;
	/** How far back a finger curves from its root to its tip (degrees). */
	private static final double SWEPT = 26.0;
	/** The skin's ripple (of a bay's length), how fast it runs out and how many waves there are. */
	private static final double RIPPLE = 0.014, RIPPLE_RATE = 1.7, WAVES = 7.0;
	/** A cast throws the arm up and forward this far (degrees). */
	private static final double CAST_UP = 9.0, CAST_FORWARD = 16.0;

	private WingRig() {
	}

	/**
	 * A wing's build: where it's hung (the spine, the shoulder, and the hip its skin comes down to); the upper arm's, the forearm's
	 * and each finger's length, each finger's rise over level and how far back it lies (degrees); the arm open (upper arm's
	 * rise and sweep, forearm's rise and sweep) and folded (the same, then the fingers' rise and sweep), how much of its length
	 * it keeps folded; how far a finger's tip droops (degrees), how far the skin bellies (of its length), how deep its free
	 * edge is cut between fingers, how thick the bones are, and how late it beats (radians).
	 */
	public record Shape(Vec3 spine, Vec3 shoulder, Vec3 hip, double upper, double fore, double[] fingers, double[] rise, double[] sweep,
		double[] open, double[] folded, double foldedLength, double droop, double belly, double cut, double thick, double late) {
	}

	/** A wing worked out: its joints, each finger's points from the wrist, and the skin's points: each bay's rows out from the wrist, then the sail's down from the arm. */
	public record Pose(Vec3 spine, Vec3 shoulder, Vec3 hip, Vec3 elbow, Vec3 wrist, Vec3[][] fingers, Vec3[][][] skin, double side, double thick, double open) {
	}

	/** Draws a corner of the skin: {@code sail} whether it's the sail's (else a bay's), {@code across} and {@code down} where on it (0-1). */
	@FunctionalInterface
	public interface Skin {
		void corner(Vec3 at, boolean sail, float across, float down, Vec3 normal, float shade);
	}

	@FunctionalInterface
	public interface Pane {
		void corner(Vec3 at);
	}

	/** What a length of bone is, for whoever colours it. */
	public enum Bone {
		ARM, FINGER, CLAW
	}

	@FunctionalInterface
	public interface Bones {
		void length(Vec3 from, Vec3 to, double thickFrom, double thickTo, Bone kind);
	}

	/** A way out from the body: {@code rise} degrees over level, swung {@code sweep} degrees back. */
	private static Vec3 way(double rise, double sweep) {
		double r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new Vec3(Math.cos(r) * Math.cos(s), -Math.sin(r), Math.cos(r) * Math.sin(s));
	}

	/**
	 * The wing on one side ({@code side} 1 or -1), {@code open} of the way out (0 folded, 1 flying), {@code phase} through its beat
	 * (radians), {@code cast} how far through throwing something (0-1); {@code still}: held out without beating.
	 */
	public static Pose pose(Shape shape, double side, double open, double phase, double cast, boolean still) {
		double at = phase + shape.late();
		// (pushed down faster than it's drawn up)
		at += 0.35 * Math.cos(at);
		double beat = still ? 0.0 : Math.sin(at) * open;
		double rising = still ? 0.0 : Math.max(0.0, Math.cos(at)) * open;
		double breath = still ? 0.0 : Math.sin(phase * 0.4) * 1.6 * (1.0 - open);
		double length = Mth.lerp(open, shape.foldedLength(), 1.0);
		double[] o = shape.open(), f = shape.folded();

		Vec3 shoulder = shape.shoulder();
		Vec3 elbow = shoulder.add(way(Mth.lerp(open, f[0], o[0]) + UPPER_BEAT * beat + CAST_UP * cast + breath,
			Mth.lerp(open, f[1], o[1]) + UPPER_BEAT * FORWARD * beat - CAST_FORWARD * cast).scale(shape.upper() * length));
		double wristBeat = still ? 0.0 : Math.sin(at - WRIST_LATE) * open;
		Vec3 wrist = elbow.add(way(Mth.lerp(open, f[2], o[2]) + FORE_BEAT * wristBeat - RECOVER * rising + CAST_UP * cast - breath,
			Mth.lerp(open, f[3], o[3]) + FORE_BEAT * FORWARD * wristBeat + RECOVER * rising - CAST_FORWARD * cast).scale(shape.fore() * length));

		int count = shape.fingers().length;
		Vec3[][] fingers = new Vec3[count][ALONG + 1];
		for (int i = 0; i < count; i++) {
			fingers[i][0] = wrist;
			double step = shape.fingers()[i] * length / ALONG;
			for (int k = 1; k <= ALONG; k++) {
				double s = (k - 0.5) / ALONG;
				double whip = still ? 0.0 : Math.sin(at - WRIST_LATE - FINGER_LATE * i - TIP_LATE * s) * open;
				double rise = Mth.lerp(open, f[4] - i * 2.5, shape.rise()[i] + shape.droop() * (0.45 - s)) + FINGER_BEAT * (0.6 + 0.7 * s) * whip;
				double sweep = Mth.lerp(open, f[5], shape.sweep()[i] + SWEPT * (s - 0.3)) + FINGER_BEAT * FORWARD * (0.6 + s) * whip;
				fingers[i][k] = fingers[i][k - 1].add(way(rise, sweep).scale(step));
			}
		}

		Vec3[][][] skin = new Vec3[count][][];
		// it bellies out behind the way the wing is going: most as it's pushed down
		double belly = shape.belly() * open * (0.75 - 0.45 * (still ? 0.0 : Math.cos(at)));
		for (int i = 0; i < count - 1; i++) {
			Vec3 out = back(fingers[i][ALONG].subtract(wrist).cross(fingers[i + 1][ALONG].subtract(wrist)));
			double reach = shape.fingers()[i] * length;
			Vec3[][] bay = new Vec3[ALONG + 1][ACROSS + 1];
			for (int a = 0; a <= ALONG; a++) {
				for (int c = 0; c <= ACROSS; c++) {
					double w = c / (double)ACROSS, middle = Math.sin(Math.PI * w);
					double s = a / (double)ALONG * (1.0 - shape.cut() * middle);
					double lift = belly * Math.sin(Math.PI * 0.8 * s) + ripple(still, phase, s, i) * s * open;
					bay[a][c] = along(fingers[i], s).lerp(along(fingers[i + 1], s), w).add(out.scale(reach * middle * lift));
				}
			}
			skin[i] = bay;
		}
		skin[count - 1] = sail(shape, shoulder, elbow, wrist, fingers[count - 1], length, belly, still, phase, open);

		if (side < 0.0) {
			for (Vec3[] finger : fingers) {
				mirror(finger);
			}
			for (Vec3[][] piece : skin) {
				for (Vec3[] row : piece) {
					mirror(row);
				}
			}
		}
		return new Pose(shape.spine(), mirror(shoulder, side), mirror(shape.hip(), side), mirror(elbow, side), mirror(wrist, side), fingers, skin, side,
			shape.thick(), open);
	}

	/** The skin from the arm down to its free edge, between the body (shoulder to hip) and the last finger: bent to all four edges. */
	private static Vec3[][] sail(Shape shape, Vec3 shoulder, Vec3 elbow, Vec3 wrist, Vec3[] finger, double length, double belly, boolean still,
		double phase, double open) {
		Vec3 hip = shape.hip(), tip = finger[ALONG];
		Vec3 out = back(wrist.subtract(shoulder).cross(tip.subtract(shoulder)));
		double bend = shape.upper() / (shape.upper() + shape.fore()), reach = (shape.upper() + shape.fore()) * length;
		Vec3[][] sail = new Vec3[ALONG + 1][SAIL + 1];
		for (int a = 0; a <= ALONG; a++) {
			double v = a / (double)ALONG;
			Vec3 inner = shoulder.lerp(hip, v), outer = finger[a];
			for (int c = 0; c <= SAIL; c++) {
				double u = c / (double)SAIL, middle = Math.sin(Math.PI * u);
				Vec3 top = u < bend ? shoulder.lerp(elbow, u / bend) : elbow.lerp(wrist, (u - bend) / (1.0 - bend));
				Vec3 foot = hip.lerp(tip, u).lerp(top, shape.cut() * 1.3 * middle);
				Vec3 edges = top.scale(1.0 - v).add(foot.scale(v)).add(inner.scale(1.0 - u)).add(outer.scale(u));
				Vec3 corners = shoulder.scale((1.0 - u) * (1.0 - v)).add(wrist.scale(u * (1.0 - v))).add(hip.scale((1.0 - u) * v)).add(tip.scale(u * v));
				double lift = belly * 0.8 * Math.sin(Math.PI * 0.8 * v) + ripple(still, phase, v, 5) * v * open;
				sail[a][c] = edges.subtract(corners).add(out.scale(reach * middle * lift));
			}
		}
		return sail;
	}

	private static double ripple(boolean still, double phase, double s, int piece) {
		return still ? 0.0 : RIPPLE * Math.sin(phase * RIPPLE_RATE * 2.0 - s * WAVES + piece * 1.4);
	}

	/** The point {@code s} (0-1) of the way down a finger. */
	private static Vec3 along(Vec3[] finger, double s) {
		double at = s * ALONG;
		int k = Math.min(ALONG - 1, (int)at);
		return finger[k].lerp(finger[k + 1], at - k);
	}

	/** This way, one long, turned to point behind the wearer. */
	private static Vec3 back(Vec3 n) {
		return n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : n.normalize().scale(n.z < 0.0 ? -1.0 : 1.0);
	}

	private static Vec3 mirror(Vec3 p, double side) {
		return new Vec3(p.x * side, p.y, p.z);
	}

	private static void mirror(Vec3[] points) {
		for (int i = 0; i < points.length; i++) {
			points[i] = mirror(points[i], -1.0);
		}
	}

	/** Hands out the skin in quads (the pipeline it's for must draw both their sides), the normals smoothed across it. */
	public static void skin(Pose wing, Skin out) {
		for (int i = 0; i < wing.skin.length; i++) {
			Vec3[][] g = wing.skin[i];
			Vec3[][] n = normals(g);
			boolean sail = i == wing.skin.length - 1;
			int rows = g.length - 1, columns = g[0].length - 1;
			for (int a = 0; a < rows; a++) {
				for (int c = 0; c < columns; c++) {
					corner(out, g, n, a, c, rows, columns, sail);
					corner(out, g, n, a + 1, c, rows, columns, sail);
					corner(out, g, n, a + 1, c + 1, rows, columns, sail);
					corner(out, g, n, a, c + 1, rows, columns, sail);
				}
			}
		}
	}

	private static void corner(Skin out, Vec3[][] g, Vec3[][] n, int a, int c, int rows, int columns, boolean sail) {
		Vec3 normal = n[a][c];
		// (the folds show even where it's lit from within)
		float shade = (float)Mth.clamp(0.8 - 0.28 * normal.y + 0.16 * normal.x * Math.signum(g[a][c].x), 0.55, 1.0);
		out.corner(g[a][c], sail, c / (float)columns, a / (float)rows, normal, shade);
	}

	/** Hands out the same skin twice, {@code off} to either side of it, its free edge drawn in by {@code rim} of a row: a pane laid over the painted one. */
	public static void panes(Pose wing, double off, double rim, Pane out) {
		for (Vec3[][] g : wing.skin) {
			Vec3[][] n = normals(g);
			int rows = g.length - 1, columns = g[0].length - 1;
			for (int side = -1; side <= 1; side += 2) {
				for (int a = 0; a < rows; a++) {
					for (int c = 0; c < columns; c++) {
						int near = side < 0 ? c : c + 1, far = side < 0 ? c + 1 : c;
						out.corner(pane(g, n, a, near, rows, off * side, rim));
						out.corner(pane(g, n, a + 1, near, rows, off * side, rim));
						out.corner(pane(g, n, a + 1, far, rows, off * side, rim));
						out.corner(pane(g, n, a, far, rows, off * side, rim));
					}
				}
			}
		}
	}

	private static Vec3 pane(Vec3[][] g, Vec3[][] n, int a, int c, int rows, double off, double rim) {
		Vec3 p = a == rows ? g[a][c].lerp(g[a - 1][c], rim) : g[a][c];
		return p.add(n[a][c].scale(off));
	}

	private static Vec3[][] normals(Vec3[][] g) {
		int rows = g.length - 1, columns = g[0].length - 1;
		Vec3[][] out = new Vec3[rows + 1][columns + 1];
		for (int a = 0; a <= rows; a++) {
			for (int c = 0; c <= columns; c++) {
				// (the first row may be a single point, the wrist: the next one's then)
				int row = Math.max(a, 1);
				Vec3 down = g[Math.min(rows, row + 1)][c].subtract(g[row - 1][c]);
				Vec3 across = g[row][Math.min(columns, c + 1)].subtract(g[row][Math.max(0, c - 1)]);
				Vec3 n = down.cross(across);
				n = n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, -1.0, 0.0) : n.normalize();
				out[a][c] = n.y > 0.0 ? n.reverse() : n;
			}
		}
		return out;
	}

	/** Hands out the bones: the arm with its muscle, the fingers with their knuckles, a hooked claw at the wrist and one at each tip. */
	public static void bones(Pose wing, Bones out) {
		double t = wing.thick * (0.55 + 0.45 * wing.open);
		out.length(wing.spine, wing.shoulder, 2.4 * t, 2.6 * t, Bone.ARM);
		out.length(wing.shoulder, wing.hip, 1.5 * t, 0.7 * t, Bone.ARM);
		limb(out, wing.shoulder, wing.elbow, 2.6 * t, 3.1 * t, 1.9 * t);
		limb(out, wing.elbow, wing.wrist, 2.0 * t, 2.2 * t, 1.5 * t);
		// (a spur off the back of the elbow)
		Vec3 past = wing.elbow.subtract(wing.shoulder).normalize();
		hook(out, wing.elbow, past.add(0.0, -0.5, 0.35), new Vec3(0.0, 0.1, 0.5), 7.5 * t, 1.5 * t);
		for (int i = 0; i < wing.fingers.length; i++) {
			Vec3[] finger = wing.fingers[i];
			double root = (1.45 - 0.12 * i) * t;
			for (int k = 0; k < ALONG; k++) {
				out.length(finger[k], finger[k + 1], root * girth(k), root * girth(k + 1), Bone.FINGER);
			}
			Vec3 on = finger[ALONG].subtract(finger[ALONG - 1]).normalize();
			hook(out, finger[ALONG], on, new Vec3(0.0, 0.35, 0.1), (5.0 - 0.5 * i) * t, root * girth(ALONG));
		}
		// the thumb: up and out of the wrist, hooking forward over the leading edge
		Vec3 reach = wing.wrist.subtract(wing.elbow).normalize();
		hook(out, wing.wrist, reach.scale(0.5).add(0.0, -1.0, -0.1), reach.scale(0.55).add(0.0, 0.25, -0.35), 13.0 * t, 1.7 * t);
	}

	/** How thick a finger is at its {@code k}th joint (of its root): narrowing, with a knuckle a third and two thirds down. */
	private static double girth(int k) {
		double s = k / (double)ALONG;
		return 1.0 - 0.78 * s + (k == 3 ? 0.28 : k == 5 ? 0.16 : 0.0);
	}

	/** A length of arm, swelling to its muscle a third of the way down. */
	private static void limb(Bones out, Vec3 from, Vec3 to, double start, double muscle, double end) {
		Vec3 swell = from.lerp(to, 0.35), narrow = from.lerp(to, 0.75);
		out.length(from, swell, start, muscle, Bone.ARM);
		out.length(swell, narrow, muscle, end * 1.1, Bone.ARM);
		out.length(narrow, to, end * 1.1, end, Bone.ARM);
	}

	/** A claw {@code length} long from a point, setting off {@code way} and curling toward {@code curl}. */
	private static void hook(Bones out, Vec3 from, Vec3 way, Vec3 curl, double length, double thick) {
		Vec3 at = from, heading = way.normalize();
		for (int k = 0; k < 3; k++) {
			Vec3 next = at.add(heading.scale(length / 3.0));
			out.length(at, next, thick * (1.0 - k * 0.33), thick * Math.max(0.0, 0.67 - k * 0.335), Bone.CLAW);
			at = next;
			heading = heading.add(curl.scale(0.7)).normalize();
		}
	}
}
