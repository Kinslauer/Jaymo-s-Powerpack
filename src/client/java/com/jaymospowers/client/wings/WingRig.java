package com.jaymospowers.client.wings;

import java.util.function.UnaryOperator;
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
 * <p>Everything is in the wearer's model pixels (x out to the side, y down, z behind). {@link #fly} works out the bones in
 * flight, which their wearer may then fold or move ({@link Joints#map}, {@link Joints#towards}); {@link #stretch} hangs the skin
 * on wherever they are; {@link #skin}, {@link #panes} and {@link #bones} hand it all to whoever draws it.
 */
public final class WingRig {
	/** A finger's lengths. */
	public static final int ALONG = 7;
	/** The skin's strips across a bay between two fingers, and across the sail between the arm's finger and the body. */
	private static final int ACROSS = 4, SAIL = 6;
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
	 * and each finger's length, each finger's rise over level and how far back it lies (degrees); how the arm is held (upper arm's
	 * rise and sweep, forearm's rise and sweep); how far a finger's tip droops (degrees), how far the skin bellies (of its length),
	 * how deep its free edge is cut between fingers, how thick the bones are, and how late it beats (radians).
	 */
	public record Shape(Vec3 spine, Vec3 shoulder, Vec3 hip, double upper, double fore, double[] fingers, double[] rise, double[] sweep,
		double[] arm, double droop, double belly, double cut, double thick, double late) {
	}

	/** Where a wing's bones are: each finger is its {@link #ALONG} + 1 points from the wrist. */
	public record Joints(Vec3 spine, Vec3 shoulder, Vec3 hip, Vec3 elbow, Vec3 wrist, Vec3[][] fingers) {
		/** Every joint moved the same way. */
		public Joints map(UnaryOperator<Vec3> move) {
			Vec3[][] moved = new Vec3[fingers.length][];
			for (int i = 0; i < moved.length; i++) {
				moved[i] = each(fingers[i], move);
			}
			return new Joints(move.apply(spine), move.apply(shoulder), move.apply(hip), move.apply(elbow), move.apply(wrist), moved);
		}

		/** Partway ({@code t}, 0-1) from here to there. */
		public Joints towards(Joints there, double t) {
			if (t <= 0.0) {
				return this;
			}
			if (t >= 1.0) {
				return there;
			}
			Vec3[][] moved = new Vec3[fingers.length][ALONG + 1];
			for (int i = 0; i < moved.length; i++) {
				for (int k = 0; k <= ALONG; k++) {
					moved[i][k] = fingers[i][k].lerp(there.fingers[i][k], t);
				}
			}
			return new Joints(spine.lerp(there.spine, t), shoulder.lerp(there.shoulder, t), hip.lerp(there.hip, t), elbow.lerp(there.elbow, t),
				wrist.lerp(there.wrist, t), moved);
		}

		/** What the skin still hangs on when it has run back up the fingers ({@code hand}) and then off the arm ({@code arm}, both 1 out to 0 in) into the gate. */
		public Joints drained(Vec3 gate, double hand, double arm) {
			if (hand >= 1.0) {
				return this;
			}
			Vec3[][] left = new Vec3[fingers.length][ALONG + 1];
			Vec3 end = gate.lerp(wrist, arm);
			for (int i = 0; i < left.length; i++) {
				for (int k = 0; k <= ALONG; k++) {
					left[i][k] = hand <= 0.0 ? end : along(fingers[i], hand * k / ALONG);
				}
			}
			return new Joints(spine, gate.lerp(shoulder, arm), gate.lerp(hip, arm), gate.lerp(elbow, arm), end, left);
		}
	}

	/** The skin: each bay's rows out from the wrist, then the sail's down from the arm, with the way each point faces. */
	public record Sheet(Vec3[][][] points, Vec3[][][] normals) {
	}

	/** Draws a corner of the skin: {@code bay} which piece it's in (the sail is the last), {@code across} and {@code down} where on it (0-1). */
	@FunctionalInterface
	public interface Skin {
		void corner(Vec3 at, int bay, float across, float down, Vec3 normal, float shade);
	}

	@FunctionalInterface
	public interface Pane {
		void corner(Vec3 at);
	}

	/** What a length of bone is, for whoever colours it. */
	public enum Bone {
		ARM, FINGER, CLAW
	}

	/** A length of bone: {@code finger} which finger it's in and {@code joint} how far down that (both -1 in the arm). */
	@FunctionalInterface
	public interface Bones {
		void length(Vec3 from, Vec3 to, double thickFrom, double thickTo, Bone kind, int finger, int joint);
	}

	/** A way out from the body: {@code rise} degrees over level, swung {@code sweep} degrees back. */
	private static Vec3 way(double rise, double sweep) {
		double r = rise * Mth.DEG_TO_RAD, s = sweep * Mth.DEG_TO_RAD;
		return new Vec3(Math.cos(r) * Math.cos(s), -Math.sin(r), Math.cos(r) * Math.sin(s));
	}

	/**
	 * The bones in flight on one side ({@code side} 1 or -1), {@code phase} through the beat (radians), {@code power} how hard it beats
	 * (0 held out still, 1 flying) and {@code cast} how far through throwing something (0-1).
	 */
	public static Joints fly(Shape shape, double side, double power, double phase, double cast) {
		double at = phase + shape.late();
		// (pushed down faster than it's drawn up)
		at += 0.35 * Math.cos(at);
		double beat = Math.sin(at) * power;
		double rising = Math.max(0.0, Math.cos(at)) * power;
		double[] arm = shape.arm();

		Vec3 shoulder = shape.shoulder();
		Vec3 elbow = shoulder.add(way(arm[0] + UPPER_BEAT * beat + CAST_UP * cast,
			arm[1] + UPPER_BEAT * FORWARD * beat - CAST_FORWARD * cast).scale(shape.upper()));
		double wristBeat = Math.sin(at - WRIST_LATE) * power;
		Vec3 wrist = elbow.add(way(arm[2] + FORE_BEAT * wristBeat - RECOVER * rising + CAST_UP * cast,
			arm[3] + FORE_BEAT * FORWARD * wristBeat + RECOVER * rising - CAST_FORWARD * cast).scale(shape.fore()));

		int count = shape.fingers().length;
		Vec3[][] fingers = new Vec3[count][ALONG + 1];
		for (int i = 0; i < count; i++) {
			fingers[i][0] = wrist;
			double step = shape.fingers()[i] / ALONG;
			for (int k = 1; k <= ALONG; k++) {
				double s = (k - 0.5) / ALONG;
				double whip = Math.sin(at - WRIST_LATE - FINGER_LATE * i - TIP_LATE * s) * power;
				double rise = shape.rise()[i] + shape.droop() * (0.45 - s) + FINGER_BEAT * (0.6 + 0.7 * s) * whip;
				double sweep = shape.sweep()[i] + SWEPT * (s - 0.3) + FINGER_BEAT * FORWARD * (0.6 + s) * whip;
				fingers[i][k] = fingers[i][k - 1].add(way(rise, sweep).scale(step));
			}
		}
		Joints joints = new Joints(shape.spine(), shoulder, shape.hip(), elbow, wrist, fingers);
		return side < 0.0 ? joints.map(p -> new Vec3(-p.x, p.y, p.z)) : joints;
	}

	/**
	 * Hangs the skin on the bones. {@code power} is how hard the wing beats and {@code out} how much of the skin is out (1 all of it):
	 * it's cut deeper the less there is. {@code fine} hangs it in narrow strips, else in half as many.
	 */
	public static Sheet stretch(Shape shape, Joints j, double power, double phase, double out, boolean fine) {
		double at = phase + shape.late();
		at += 0.35 * Math.cos(at);
		int count = j.fingers.length;
		int across = fine ? ACROSS : ACROSS / 2, sailAcross = fine ? SAIL : SAIL / 2;
		double cut = Math.min(0.6, shape.cut() + 0.35 * (1.0 - out));
		// it bellies out behind the way the wing is going: most as it's pushed down
		double belly = shape.belly() * out * (0.75 - 0.45 * Math.cos(at) * power);
		Vec3[][][] points = new Vec3[count][][];
		for (int i = 0; i < count - 1; i++) {
			Vec3[] near = j.fingers[i], far = j.fingers[i + 1];
			Vec3 behind = back(near[ALONG].subtract(j.wrist).cross(far[ALONG].subtract(j.wrist)));
			double reach = shape.fingers()[i] * out;
			Vec3[][] bay = new Vec3[ALONG + 1][across + 1];
			for (int a = 0; a <= ALONG; a++) {
				for (int c = 0; c <= across; c++) {
					double w = c / (double)across, middle = Math.sin(Math.PI * w);
					double s = a / (double)ALONG * (1.0 - cut * middle);
					double lift = belly * Math.sin(Math.PI * 0.8 * s) + ripple(phase, s, i) * s * power;
					bay[a][c] = along(near, s).lerp(along(far, s), w).add(behind.scale(reach * middle * lift));
				}
			}
			points[i] = bay;
		}
		points[count - 1] = sail(shape, j, belly, phase, power, cut, sailAcross);
		Vec3[][][] normals = new Vec3[count][][];
		for (int i = 0; i < count; i++) {
			normals[i] = normals(points[i]);
		}
		return new Sheet(points, normals);
	}

	/** The skin from the arm down to its free edge, between the body (shoulder to hip) and the last finger: bent to all four edges. */
	private static Vec3[][] sail(Shape shape, Joints j, double belly, double phase, double power, double cut, int across) {
		Vec3 shoulder = j.shoulder, wrist = j.wrist, hip = j.hip;
		Vec3[] finger = j.fingers[j.fingers.length - 1];
		Vec3 tip = finger[ALONG];
		Vec3 behind = back(wrist.subtract(shoulder).cross(tip.subtract(shoulder)));
		double bend = shape.upper() / (shape.upper() + shape.fore()), reach = shape.upper() + shape.fore();
		Vec3[][] sail = new Vec3[ALONG + 1][across + 1];
		for (int a = 0; a <= ALONG; a++) {
			double v = a / (double)ALONG;
			Vec3 inner = shoulder.lerp(hip, v), outer = finger[a];
			for (int c = 0; c <= across; c++) {
				double u = c / (double)across, middle = Math.sin(Math.PI * u);
				Vec3 top = u < bend ? shoulder.lerp(j.elbow, u / bend) : j.elbow.lerp(wrist, (u - bend) / (1.0 - bend));
				Vec3 foot = hip.lerp(tip, u).lerp(top, cut * 1.3 * middle);
				Vec3 edges = top.scale(1.0 - v).add(foot.scale(v)).add(inner.scale(1.0 - u)).add(outer.scale(u));
				Vec3 corners = shoulder.scale((1.0 - u) * (1.0 - v)).add(wrist.scale(u * (1.0 - v))).add(hip.scale((1.0 - u) * v)).add(tip.scale(u * v));
				double lift = belly * 0.8 * Math.sin(Math.PI * 0.8 * v) + ripple(phase, v, 5) * v * power;
				sail[a][c] = edges.subtract(corners).add(behind.scale(reach * middle * lift));
			}
		}
		return sail;
	}

	/**
	 * A wing partway out through a gate, {@code s} of it (0-1): the whole of it comes out at once, narrow and streaming
	 * straight back at first, then spreads.
	 */
	public static Vec3 through(Vec3 p, Vec3 gate, double s) {
		Vec3 d = p.subtract(gate);
		return gate.add(d.x * Math.pow(s, 1.6), d.y * Math.pow(s, 1.25), d.z * s + Math.hypot(d.x, d.y) * 0.88 * s * (1.0 - s));
	}

	/** A finger's points from the wrist along a smooth line through {@code by}, evenly spaced. */
	public static Vec3[] laid(Vec3 wrist, Vec3[] by) {
		int n = by.length;
		double[] far = new double[n + 1];
		for (int i = 1; i <= n; i++) {
			far[i] = far[i - 1] + point(wrist, by, i).distanceTo(point(wrist, by, i - 1));
		}
		Vec3[] finger = new Vec3[ALONG + 1];
		int i = 0;
		for (int k = 0; k <= ALONG; k++) {
			double want = far[n] * k / ALONG;
			while (i < n - 1 && far[i + 1] < want) {
				i++;
			}
			double t = Mth.clamp((want - far[i]) / Math.max(1.0E-6, far[i + 1] - far[i]), 0.0, 1.0), t2 = t * t, t3 = t2 * t;
			Vec3 a = point(wrist, by, i - 1), b = point(wrist, by, i), c = point(wrist, by, i + 1), d = point(wrist, by, i + 2);
			finger[k] = b.scale(2.0).add(c.subtract(a).scale(t)).add(a.scale(2.0).subtract(b.scale(5.0)).add(c.scale(4.0)).subtract(d).scale(t2))
				.add(b.scale(3.0).subtract(a).subtract(c.scale(3.0)).add(d).scale(t3)).scale(0.5);
		}
		return finger;
	}

	private static Vec3 point(Vec3 wrist, Vec3[] by, int i) {
		return i <= 0 ? wrist : by[Math.min(i, by.length) - 1];
	}

	private static double ripple(double phase, double s, int piece) {
		return RIPPLE * Math.sin(phase * RIPPLE_RATE * 2.0 - s * WAVES + piece * 1.4);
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

	private static Vec3[] each(Vec3[] points, UnaryOperator<Vec3> move) {
		Vec3[] moved = new Vec3[points.length];
		for (int i = 0; i < points.length; i++) {
			moved[i] = move.apply(points[i]);
		}
		return moved;
	}

	/** Hands out the skin in quads (whoever draws it must draw both their sides), the normals smoothed across it. */
	public static void skin(Sheet sheet, Skin out) {
		for (int i = 0; i < sheet.points.length; i++) {
			Vec3[][] g = sheet.points[i];
			Vec3[][] n = sheet.normals[i];
			int rows = g.length - 1, columns = g[0].length - 1;
			for (int a = 0; a < rows; a++) {
				for (int c = 0; c < columns; c++) {
					corner(out, g, n, a, c, rows, columns, i);
					corner(out, g, n, a + 1, c, rows, columns, i);
					corner(out, g, n, a + 1, c + 1, rows, columns, i);
					corner(out, g, n, a, c + 1, rows, columns, i);
				}
			}
		}
	}

	private static void corner(Skin out, Vec3[][] g, Vec3[][] n, int a, int c, int rows, int columns, int bay) {
		Vec3 normal = n[a][c];
		// (the folds show even where it's lit from within)
		float shade = (float)Mth.clamp(0.8 - 0.28 * normal.y + 0.16 * normal.x * Math.signum(g[a][c].x), 0.55, 1.0);
		out.corner(g[a][c], bay, c / (float)columns, a / (float)rows, normal, shade);
	}

	/** Hands out the same skin twice, {@code off} to either side of it, its free edge drawn in by {@code rim} of a row: a pane laid over the painted one. */
	public static void panes(Sheet sheet, double off, double rim, Pane out) {
		for (int i = 0; i < sheet.points.length; i++) {
			Vec3[][] g = sheet.points[i];
			Vec3[][] n = sheet.normals[i];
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

	/**
	 * Hands out the bones: the arm with its muscle, the fingers with their knuckles, a hooked claw at the wrist and one at each tip.
	 * {@code thick} is how thick they are and {@code claw} how much of their length the claws have (0-1).
	 */
	public static void bones(Joints j, double thick, double claw, Bones out) {
		double t = thick;
		double side = Math.signum(j.shoulder.x);
		out.length(j.spine, j.shoulder, 2.4 * t, 2.6 * t, Bone.ARM, -1, -1);
		out.length(j.shoulder, j.hip, 1.5 * t, 0.7 * t, Bone.ARM, -1, -1);
		limb(out, j.shoulder, j.elbow, 2.6 * t, 3.1 * t, 1.9 * t);
		limb(out, j.elbow, j.wrist, 2.0 * t, 2.2 * t, 1.5 * t);
		// (a spur off the back of the elbow)
		Vec3 past = j.elbow.subtract(j.shoulder).normalize();
		hook(out, j.elbow, past.add(0.0, -0.5, 0.35), new Vec3(0.0, 0.1, 0.5), 7.5 * t * claw, 1.5 * t, -1);
		for (int i = 0; i < j.fingers.length; i++) {
			Vec3[] finger = j.fingers[i];
			double root = (1.45 - 0.12 * i) * t;
			for (int k = 0; k < ALONG; k++) {
				out.length(finger[k], finger[k + 1], root * girth(k), root * girth(k + 1), Bone.FINGER, i, k);
			}
			Vec3 on = finger[ALONG].subtract(finger[ALONG - 1]).normalize();
			hook(out, finger[ALONG], on, new Vec3(0.0, 0.35, 0.1), (5.0 - 0.5 * i) * t * claw, root * girth(ALONG), i);
		}
		// the thumb: up and out of the wrist, hooking forward over the leading edge
		Vec3 reach = j.wrist.subtract(j.elbow).normalize().scale(claw).add(side * (1.0 - claw), 0.0, 0.0);
		hook(out, j.wrist, reach.scale(0.5).add(0.0, -1.0, -0.1), reach.scale(0.55).add(0.0, 0.25, -0.35), 13.0 * t * claw, 1.7 * t, -1);
	}

	/** How thick a finger is at its {@code k}th joint (of its root): narrowing, with a knuckle a third and two thirds down. */
	private static double girth(int k) {
		double s = k / (double)ALONG;
		return 1.0 - 0.78 * s + (k == 3 ? 0.28 : k == 5 ? 0.16 : 0.0);
	}

	/** A length of arm, swelling to its muscle a third of the way down. */
	private static void limb(Bones out, Vec3 from, Vec3 to, double start, double muscle, double end) {
		Vec3 swell = from.lerp(to, 0.35), narrow = from.lerp(to, 0.75);
		out.length(from, swell, start, muscle, Bone.ARM, -1, -1);
		out.length(swell, narrow, muscle, end * 1.1, Bone.ARM, -1, -1);
		out.length(narrow, to, end * 1.1, end, Bone.ARM, -1, -1);
	}

	/** A claw {@code length} long from a point, setting off {@code way} and curling toward {@code curl}. */
	private static void hook(Bones out, Vec3 from, Vec3 way, Vec3 curl, double length, double thick, int finger) {
		Vec3 at = from, heading = way.normalize();
		for (int k = 0; k < 3; k++) {
			Vec3 next = at.add(heading.scale(length / 3.0));
			out.length(at, next, thick * (1.0 - k * 0.33), thick * Math.max(0.0, 0.67 - k * 0.335), Bone.CLAW, finger, k);
			at = next;
			heading = heading.add(curl.scale(0.7)).normalize();
		}
	}
}
