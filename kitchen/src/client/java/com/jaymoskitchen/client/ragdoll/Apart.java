package com.jaymoskitchen.client.ragdoll;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Keeps a lying or rising person's limbs out of its own body. The physics knows a body as a few balls, and the rise's keys
 * know nothing of the head, so an arm as it's drawn could lie in the chest or go through the face. Each limb is turned about
 * its joint, as little as it takes, until its boxes are out of the trunk's and the head's, and of the limb beside it.
 * <p>
 * Everything is in the model's own space (pixels, y down), its trunk where it stands. It's done for every limp body in sight, every
 * frame, so nothing is made anew for it: one of these does them all, one after the other, on the thread that draws.
 */
final class Apart {
	/** The top of a limb turns inside its joint: so much of it (half its thickness times this) counts as the joint. */
	static final float JOINT = 1.45F;
	/** How far into each other two boxes may be (pixels). */
	private static final float NEAR = 0.1F;
	/** The most one step turns a limb (radians), and how many steps there are at the most. */
	private static final float STEP = 0.35F;
	/** Something pushing nearer to the joint than this (pixels) turns the limb no further than from there. */
	private static final float SHORT = 3.0F;
	private static final int STEPS = 14;
	/** Being pushed down into the ground counts as this many pixels more, so that a limb rather goes out to the side. */
	private static final float GROUND = 6.0F;

	/** A box turned anywhere: its middle, its three ways (unit vectors) and half its size along each. */
	static final class Box {
		final Vector3f middle = new Vector3f();
		final Vector3f[] ways = {new Vector3f(), new Vector3f(), new Vector3f()};
		final float[] half = new float[3];
		/** How far its corners are from its middle. */
		float round;

		void round() {
			round = (float) Math.sqrt(half[0] * half[0] + half[1] * half[1] + half[2] * half[2]);
		}
	}

	private static final Apart ONE = new Apart();

	private float[][][] boxes;
	private PartPose[] rests;
	private Quaternionf[] turns;
	private float[] bends;
	/** Up, in the model's space, or null if there is no ground to keep out of. */
	private Vector3f up;
	/** The head's and the trunk's boxes and the limbs' halves (with the joint and without) as they're turned now, and which of those are known. */
	private final Box[][] known = new Box[6][4];
	private final boolean[][] there = new boolean[6][4], fresh = new boolean[6][4];
	/** How often the head and arms, and the legs, have been turned, and how often they had been when each was last found clear. */
	private final int[] turned = new int[2], clear = new int[5];
	/** How deep the worst was in this round. */
	private float deepest;
	private final Vector3f way = new Vector3f(), at = new Vector3f(), push = new Vector3f(), where = new Vector3f();
	private final Quaternionf turn = new Quaternionf();

	private Apart() {
		for (Box[] part : known) {
			for (int i = 0; i < part.length; i++) {
				part[i] = new Box();
			}
		}
	}

	private void take(ModelPart root, Quaternionf[] turns, float[] bends, Vector3f up) {
		this.boxes = RiseFloor.boxesOf(root);
		this.rests = RiseFloor.restsOf(root);
		for (int i = 0; i < 6; i++) {
			java.util.Arrays.fill(fresh[i], false);
		}
		turned[0] = turned[1] = 0;
		java.util.Arrays.fill(clear, -1);
		this.turns = turns;
		this.bends = bends;
		this.up = up;
	}

	/**
	 * Turns the arms of the person under {@code root} out of its trunk, its head and each other; if {@code all}, the legs too, and
	 * the head out of a shoulder.
	 * True if anything was in anything.
	 * {@code turns}: head, arms, legs; {@code bends}: how far the arms and legs are folded; {@code up}: see {@link #up}.
	 */
	static boolean push(ModelPart root, Quaternionf[] turns, float[] bends, Vector3f up, boolean all) {
		Apart apart = ONE;
		apart.take(root, turns, bends, up);
		if (apart.boxes[5].length == 0) {
			return false;
		}
		boolean any = false;
		float was = Float.MAX_VALUE;
		for (int n = 0; n < STEPS; n++) {
			boolean moved = false;
			apart.deepest = 0.0F;
			for (int l = all ? 4 : 2; l >= (all ? 0 : 1); l--) {
				moved |= apart.step(l);
			}
			if (!moved) {
				break;
			}
			any = true;
			// (one between two others goes to and fro: it gets no further out of both)
			if (n >= Sprawl.TRIES && apart.deepest > was * Sprawl.GAINS) {
				break;
			}
			was = apart.deepest;
		}
		return any;
	}

	/** How deep (pixels) limb {@code l} of the person under {@code root} is in its trunk, its head or the limb beside it. */
	static float in(ModelPart root, Quaternionf[] turns, float[] bends, int l) {
		Apart apart = ONE;
		apart.take(root, turns, bends, null);
		apart.deepest = 0.0F;
		Quaternionf was = Scratch.turn(turns[l]);
		boolean in = apart.boxes[5].length > 0 && apart.step(l);
		turns[l].set(was);
		return in ? apart.deepest : 0.0F;
	}

	/** One step of limb {@code l} away from whatever it's deepest in. True if it was in anything. */
	private boolean step(int l) {
		// (the head and the arms have nothing to do with the legs)
		int side = l < 3 ? 0 : 1;
		if (boxes[l].length == 0 || clear[l] == turned[side]) {
			return false;
		}
		float deepest = NEAR;
		int beside = l < 3 ? 3 - l : 7 - l;
		for (int half = 0; half < 2; half++) {
			Box own = l == 0 ? head(half) : null;
			if (l == 0 && own == null) {
				continue;
			}
			for (int o = 0; o < (l == 0 ? 7 : 6); o++) {
				if (l == 0 && o < 3 && (half == 0 || o > 0)) {
					// (the head sits on the trunk; only its nose can be in it)
					continue;
				}
				// (legs side by side have no joint in each other)
				if (l > 0 && (own = limb(l, half, o == 0 || l < 3)) == null) {
					continue;
				}
				Box other = switch (o) {
					case 0 -> box(5, 0, 0);
					// (the arms are kept out of its coat too; the legs are under that)
					case 5 -> l < 3 ? l == 0 ? limb(2, 0, false) : coat() : null;
					// (a leg that is drawn up to the head is stopped by the belly)
					case 1, 2 -> l < 3 ? head(o - 1) : null;
					default -> limb(l == 0 ? 1 + (o - 3) / 2 : beside, (o - 3) % 2, l == 1 || l == 2);
				};
				if (other == null) {
					continue;
				}
				float deep = into(own, other, up, way, at);
				// (two limbs in each other each go half the way)
				deep *= (o == 3 || o == 4) && l > 0 ? 0.5F : 1.0F;
				// (and a shoulder goes out of the head's way by itself: see #out)
				deep -= l == 0 && o > 2 && half == 0 ? GAP : 0.0F;
				if (deep > deepest) {
					deepest = deep;
					push.set(way);
					where.set(at);
				}
			}
		}
		if (deepest <= NEAR) {
			clear[l] = turned[side];
			return false;
		}
		Vector3f axis = where.sub(rests[l].x(), rests[l].y(), rests[l].z()).cross(push);
		float lever = axis.length();
		if (lever < 0.1F) {
			clear[l] = turned[side];
			return false;
		}
		this.deepest = Math.max(this.deepest, deepest);
		turns[l].premul(turn.rotationAxis(Math.min(STEP, (deepest + NEAR * 0.5F) / Math.max(SHORT, lever)), axis.div(lever)));
		java.util.Arrays.fill(fresh[l], false);
		turned[side]++;
		return true;
	}

	/**
	 * How far (pixels) the shoulder of arm {@code l} (1 the right, 2 the left) goes out to its side, turned by {@code turn} as it's drawn: the
	 * corners of its square top come round into the chest as it turns, which no turn of it can help. Only as far as they are in it, so the
	 * arm still touches the trunk, and hardly down into the ground. {@code up}: see {@link #up}, or null for one that is raised with
	 * its body, to lie on that arm. {@code head}: how the head is turned, for the shoulder to go out of that too, or null.
	 */
	static float out(ModelPart root, int l, Quaternionf turn, @Nullable Vector3f up, @Nullable Quaternionf head) {
		Apart apart = ONE;
		if (!root.hasChild("body") || RiseFloor.part(root, RiseFloor.PARTS[l]) == null) {
			return 0.0F;
		}
		apart.take(root, apart.alone, NONE, null);
		if (apart.boxes[5].length == 0 || apart.boxes[l].length == 0) {
			return 0.0F;
		}
		apart.alone[l] = turn;
		if (head != null) {
			apart.alone[0] = head;
		}
		Box arm = apart.limb(l, 0, false), trunk = apart.box(5, 0, 0), coat = apart.coat(), face = head == null ? null : apart.head(0), nose = head == null ? null : apart.head(1);
		if (arm == null || trunk == null) {
			return 0.0F;
		}
		float side = l == 1 ? -1.0F : 1.0F, out = 0.0F, most = up == null ? OUT : Math.min(OUT, DOWN / Math.max(0.01F, -side * up.x));
		for (int n = 0; n < 4 && out < most; n++) {
			// (the arm of one who stands is in its coat as well)
			float deep = into(arm, trunk, null, apart.way, apart.at) - NEAR, goes = deep > 0.0F ? deep / Math.max(0.5F, Math.abs(apart.way.x)) : 0.0F;
			if (coat != null) {
				deep = into(arm, coat, null, apart.way, apart.at) - CLOTH - NEAR;
				goes = Math.max(goes, deep > 0.0F ? deep / Math.max(0.5F, Math.abs(apart.way.x)) : 0.0F);
			}
			for (int i = 0; i < 2; i++) {
				Box of = i == 0 ? face : nose;
				if (of != null && out < GAP) {
					deep = into(arm, of, null, apart.way, apart.at) - NEAR;
					goes = Math.max(goes, deep > 0.0F ? Math.min(GAP - out, deep / Math.max(0.5F, Math.abs(apart.way.x))) : 0.0F);
				}
			}
			if (goes < 0.01F) {
				break;
			}
			goes = Math.min(goes, most - out);
			out += goes;
			arm.middle.x += side * goes;
		}
		return out;
	}

	/**
	 * The same for leg {@code l} (3 the right, 4 the left) drawn up towards the belly: how far its hip goes down out of the trunk,
	 * along that. The trunk of one who sits or lies curled up touches its thighs, and no longer has their square tops in it.
	 */
	static float down(ModelPart root, int l, Quaternionf turn) {
		Apart apart = ONE;
		if (!root.hasChild("body") || RiseFloor.part(root, RiseFloor.PARTS[l]) == null) {
			return 0.0F;
		}
		apart.take(root, apart.alone, NONE, null);
		if (apart.boxes[5].length == 0 || apart.boxes[l].length == 0) {
			return 0.0F;
		}
		apart.alone[l] = turn;
		Box leg = apart.limb(l, 0, false), trunk = apart.box(5, 0, 0);
		if (leg == null || trunk == null) {
			return 0.0F;
		}
		float foot = trunk.middle.y + reach(trunk, DOWNWARD);
		// (only what is in it of the thigh's own top: one folded right up against the belly is turned out of that instead)
		float in = foot - (leg.middle.y - leg.half[1] * Math.abs(leg.ways[1].y) - leg.half[0] * Math.abs(leg.ways[0].y) - leg.half[2] * Math.abs(leg.ways[2].y));
		if (in <= NEAR || into(leg, trunk, null, apart.way, apart.at) <= NEAR) {
			return 0.0F;
		}
		return Math.min(HIP, in - NEAR);
	}

	/** That far at the most. */
	private static final float HIP = 2.6F;
	private static final Vector3f DOWNWARD = new Vector3f(0.0F, 1.0F, 0.0F);

	/**
	 * A coat hangs down over the hips, and a thigh drawn up comes out through the front of it: here it rides up on the thigh, as cloth does,
	 * as far as that needs ({@code share} of it). Once the legs are as they're drawn. Its trunk goes with it, and the thighs fill its place.
	 */
	static void hem(ModelPart root, float share) {
		if (!root.hasChild("body") || RiseFloor.inTrunk(root, "head") || RiseFloor.inTrunk(root, "right_arm") || !root.hasChild("right_leg") || !root.hasChild("left_leg")) {
			// (what hangs from the trunk would be squashed with it: a sentry golem's legs too)
			return;
		}
		float[][][] boxes = RiseFloor.boxesOf(root);
		float[] coat = null;
		for (int i = 1; i < boxes[5].length && coat == null; i++) {
			coat = boxes[5][i][0] <= boxes[5][0][0] - COAT ? boxes[5][i] : null;
		}
		if (coat == null) {
			return;
		}
		ModelPart body = root.getChild("body");
		float rides = 0.0F;
		for (int l = 3; l < 5; l++) {
			if (boxes[l].length == 0) {
				continue;
			}
			ModelPart leg = root.getChild(RiseFloor.PARTS[l]);
			Vector3f way = BalanceDraw.turn(leg).transform(Scratch.vec(0.0F, 1.0F, 0.0F));
			float out = Math.abs(way.z), long_ = (float) Math.sqrt(out * out + way.y * way.y);
			if (out < 0.1F * long_) {
				continue;
			}
			// (where the upper side of the thigh comes through it)
			float through = leg.y - body.y + ((way.z < 0.0F ? -coat[2] : coat[5]) * way.y - (boxes[l][0][5] - boxes[l][0][2]) * 0.5F * long_) / out;
			rides = Math.max(rides, coat[4] - through);
		}
		if (rides > 0.0F) {
			body.yScale *= 1.0F - Math.min(RIDES, rides) * share / coat[4];
		}
	}

	/** That far up at the most (pixels). */
	private static final float RIDES = 1.6F;
	/** That far at the most: an arm held up past its shoulder has the whole of its thick top in the trunk. */
	private static final float OUT = 3.2F;
	/** An arm may be so far (pixels) in the coat over its own trunk: that's cloth, and has no gap under it then. */
	private static final float CLOTH = 0.3F;
	/** And no further than this for the head: there would be daylight between it and the trunk. */
	private static final float GAP = 0.9F;
	/** And no further down than this. */
	private static final float DOWN = 0.4F;
	private static final float[] NONE = new float[4];
	private final Quaternionf[] alone = {new Quaternionf(), new Quaternionf(), new Quaternionf(), new Quaternionf(), new Quaternionf()};

	/** Whether box {@code a} has all of {@code b} in it: a second skin over it. */
	private static boolean holds(float[] a, float[] b) {
		return a[0] <= b[0] && a[1] <= b[1] && a[2] <= b[2] && a[3] >= b[3] && a[4] >= b[4] && a[5] >= b[5];
	}

	/** What is worn over the trunk and stands out from it, if that is part of the model (an illager's coat; not a skin's second layer); else null. */
	private @Nullable Box coat() {
		for (int i = 1; i < boxes[5].length; i++) {
			// (on both sides: a guard on one shoulder is no coat)
			if (boxes[5][i][0] <= boxes[5][0][0] - COAT && boxes[5][i][3] >= boxes[5][0][3] + COAT) {
				return box(5, i, 1);
			}
		}
		return null;
	}

	/** So far (pixels). */
	static final float COAT = 0.4F;

	/** The head (0), or the nose on it (1) if it has one. */
	private @Nullable Box head(int i) {
		return boxes[0].length > i && (i == 0 || !holds(boxes[0][i], boxes[0][0])) ? box(0, i, i) : null;
	}

	/** Limb {@code l}'s upper (0) or lower (1) half as it's turned and folded now, less its joint if {@code hangs}. */
	private @Nullable Box limb(int l, int half, boolean hangs) {
		int k = half * 2 + (hangs ? 1 : 0);
		if (!fresh[l][k]) {
			fresh[l][k] = true;
			there[l][k] = boxes[l].length > 0 && limb(l, half, hangs, known[l][k]);
		}
		return there[l][k] ? known[l][k] : null;
	}

	private boolean limb(int l, int half, boolean hangs, Box out) {
		float[] b = boxes[l][0];
		float fold = l < 3 ? LimbFolds.ELBOW : LimbFolds.KNEE, from = hangs ? JOINT * 0.5F * Math.min(b[3] - b[0], b[5] - b[2]) : b[1];
		if (fold >= b[4]) {
			// (too short to fold)
			return half == 0 && set(out, b[0], from, b[2], b[3], b[4], b[5], l, 0.0F, 0.0F);
		}
		return half == 0 ? set(out, b[0], from, b[2], b[3], fold, b[5], l, 0.0F, 0.0F) : set(out, b[0], Math.max(from, fold), b[2], b[3], b[4], b[5], l, bends[l - 1], fold);
	}

	/** Box {@code i} of the head or the trunk, kept as the {@code k}th. */
	private @Nullable Box box(int part, int i, int k) {
		if (!fresh[part][k]) {
			fresh[part][k] = true;
			float[] b = boxes[part].length > i ? boxes[part][i] : null;
			there[part][k] = b != null && set(known[part][k], b[0], b[1], b[2], b[3], b[4], b[5], part, 0.0F, 0.0F);
		}
		return there[part][k] ? known[part][k] : null;
	}

	private boolean set(Box out, float x0, float y0, float z0, float x1, float y1, float z1, int part, float bend, float joint) {
		if (y1 - y0 < 0.01F) {
			return false;
		}
		out.half[0] = (x1 - x0) * 0.5F;
		out.half[1] = (y1 - y0) * 0.5F;
		out.half[2] = (z1 - z0) * 0.5F;
		out.round();
		out.middle.set((x0 + x1) * 0.5F, (y0 + y1) * 0.5F, (z0 + z1) * 0.5F);
		out.ways[0].set(1.0F, 0.0F, 0.0F);
		out.ways[1].set(0.0F, 1.0F, 0.0F);
		out.ways[2].set(0.0F, 0.0F, 1.0F);
		if (bend != 0.0F) {
			out.middle.y -= joint;
			out.middle.rotateX(bend);
			out.middle.y += joint;
			out.ways[1].rotateX(bend);
			out.ways[2].rotateX(bend);
		}
		if (part < 5) {
			turns[part].transform(out.middle);
			for (Vector3f way : out.ways) {
				turns[part].transform(way);
			}
		}
		out.middle.add(rests[part].x(), rests[part].y(), rests[part].z());
		return true;
	}

	/** For {@link #into}: how the two boxes' ways lean on each other, and how far apart their middles are along each. */
	private static final float[] LEANS = new float[9], SIZES = new float[9], ALONG = new float[3], ACROSS = new float[3];

	/**
	 * How far (pixels) box {@code a} is in {@code b}, 0 if it isn't; {@code up}: see {@link #up}; {@code way}: which way it's the least far out of it, {@code at}:
	 * about where it's in it.
	 */
	static float into(Box a, Box b, @Nullable Vector3f up, Vector3f way, Vector3f at) {
		float x = a.middle.x - b.middle.x, y = a.middle.y - b.middle.y, z = a.middle.z - b.middle.z, round = a.round + b.round;
		if (x * x + y * y + z * z >= round * round) {
			return 0.0F;
		}
		float[] p = a.half, q = b.half, leans = LEANS, sizes = SIZES, along = ALONG, across = ACROSS;
		float least = Float.MAX_VALUE, cost = Float.MAX_VALUE;
		// along each one's own ways
		for (int j = 0; j < 3; j++) {
			Vector3f w = b.ways[j];
			for (int i = 0; i < 3; i++) {
				Vector3f v = a.ways[i];
				float lean = v.x * w.x + v.y * w.y + v.z * w.z;
				leans[i * 3 + j] = lean;
				sizes[i * 3 + j] = Math.abs(lean);
			}
			across[j] = x * w.x + y * w.y + z * w.z;
			float deep = q[j] + p[0] * sizes[j] + p[1] * sizes[3 + j] + p[2] * sizes[6 + j] - Math.abs(across[j]);
			if (deep <= 0.0F) {
				return 0.0F;
			}
		}
		for (int i = 0; i < 3; i++) {
			Vector3f v = a.ways[i];
			along[i] = x * v.x + y * v.y + z * v.z;
			float deep = p[i] + q[0] * sizes[i * 3] + q[1] * sizes[i * 3 + 1] + q[2] * sizes[i * 3 + 2] - Math.abs(along[i]);
			if (deep <= 0.0F) {
				return 0.0F;
			}
			float costs = deep + down(up, v, along[i]);
			if (costs < cost) {
				cost = costs;
				least = deep;
				way.set(v).mul(along[i] < 0.0F ? -1.0F : 1.0F);
			}
		}
		for (int j = 0; j < 3; j++) {
			float deep = q[j] + p[0] * sizes[j] + p[1] * sizes[3 + j] + p[2] * sizes[6 + j] - Math.abs(across[j]), costs = deep + down(up, b.ways[j], across[j]);
			if (costs < cost) {
				cost = costs;
				least = deep;
				way.set(b.ways[j]).mul(across[j] < 0.0F ? -1.0F : 1.0F);
			}
		}
		// and across two of them, one of each
		for (int i = 0; i < 3; i++) {
			int i1 = (i + 1) % 3, i2 = (i + 2) % 3;
			Vector3f v = a.ways[i];
			for (int j = 0; j < 3; j++) {
				int j1 = (j + 1) % 3, j2 = (j + 2) % 3;
				float lean = leans[i * 3 + j], length = 1.0F - lean * lean;
				if (length < 0.0025F) {
					continue;
				}
				Vector3f w = b.ways[j];
				float cx = v.y * w.z - v.z * w.y, cy = v.z * w.x - v.x * w.z, cz = v.x * w.y - v.y * w.x, apart = x * cx + y * cy + z * cz;
				float deep = p[i1] * sizes[i2 * 3 + j] + p[i2] * sizes[i1 * 3 + j] + q[j1] * sizes[i * 3 + j2] + q[j2] * sizes[i * 3 + j1] - Math.abs(apart);
				if (deep <= 0.0F) {
					return 0.0F;
				}
				length = (float) Math.sqrt(length);
				deep /= length;
				if (deep >= cost) {
					continue;
				}
				float sign = (apart < 0.0F ? -1.0F : 1.0F) / length;
				float costs = deep + (up == null ? 0.0F : GROUND * Math.max(0.0F, -(up.x * cx + up.y * cy + up.z * cz) * sign));
				if (costs < cost) {
					cost = costs;
					least = deep;
					way.set(cx, cy, cz).mul(sign);
				}
			}
		}
		// the corner, edge or side of a that's deepest in b, no further along than b reaches
		at.set(a.middle);
		for (int i = 0; i < 3; i++) {
			float lean = a.ways[i].dot(way), to = -along[i], reach = q[0] * sizes[i * 3] + q[1] * sizes[i * 3 + 1] + q[2] * sizes[i * 3 + 2];
			float on = Math.max(-1.0F, Math.min(1.0F, -lean * 8.0F)) * p[i];
			at.fma(Math.max(Math.max(-p[i], to - reach), Math.min(Math.min(p[i], to + reach), on)), a.ways[i]);
		}
		return least;
	}

	/** What going out along {@code way} (or back along it, if {@code apart} is under 0) costs for going down. */
	private static float down(@Nullable Vector3f up, Vector3f way, float apart) {
		return up == null ? 0.0F : GROUND * Math.max(0.0F, apart < 0.0F ? up.dot(way) : -up.dot(way));
	}

	static float reach(Box box, Vector3f way) {
		return box.half[0] * Math.abs(box.ways[0].dot(way)) + box.half[1] * Math.abs(box.ways[1].dot(way)) + box.half[2] * Math.abs(box.ways[2].dot(way));
	}
}
