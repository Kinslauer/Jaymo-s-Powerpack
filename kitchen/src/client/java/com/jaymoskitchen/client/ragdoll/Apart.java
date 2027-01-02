package com.jaymoskitchen.client.ragdoll;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Keeps a lying or rising person's limbs out of its own body. The physics knows a body as a few balls, and the rise's keys
 * know nothing of the head, so an arm as it's drawn could lie in the chest or go through the face. Each limb is turned about
 * its joint, as little as it takes, until its boxes are out of the trunk's and the head's, and of the limb beside it.
 * <p>
 * Everything is in the model's own space (pixels, y down), its trunk where it stands.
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
	}

	private final float[][][] boxes;
	private final PartPose[] rests = new PartPose[6];
	private final Quaternionf[] turns;
	private final float[] bends;
	/** Up, in the model's space, or null if there is no ground to keep out of. */
	private final Vector3f up;

	private Apart(ModelPart root, Quaternionf[] turns, float[] bends, Vector3f up) {
		this.boxes = RiseFloor.boxesOf(root);
		for (int i = 0; i < 6; i++) {
			if (root.hasChild(RiseFloor.PARTS[i])) {
				rests[i] = root.getChild(RiseFloor.PARTS[i]).getInitialPose();
			}
		}
		this.turns = turns;
		this.bends = bends;
		this.up = up;
	}

	/**
	 * Turns the arms of the person under {@code root} out of its trunk, its head and each other; if {@code all}, the legs too, and
	 * the head out of a shoulder.
	 * {@code turns}: head, arms, legs; {@code bends}: how far the arms and legs are folded; {@code up}: see {@link #up}.
	 */
	static void push(ModelPart root, Quaternionf[] turns, float[] bends, Vector3f up, boolean all) {
		Apart apart = new Apart(root, turns, bends, up);
		if (apart.boxes[5].length == 0) {
			return;
		}
		for (int n = 0; n < STEPS; n++) {
			boolean moved = false;
			for (int l = all ? 4 : 2; l >= (all ? 0 : 1); l--) {
				moved |= apart.step(l);
			}
			if (!moved) {
				break;
			}
		}
	}

	/** One step of limb {@code l} away from whatever it's deepest in. True if it was in anything. */
	private boolean step(int l) {
		if (boxes[l].length == 0) {
			return false;
		}
		Vector3f joint = new Vector3f(rests[l].x(), rests[l].y(), rests[l].z()), way = new Vector3f(), at = new Vector3f();
		float deepest = NEAR;
		Vector3f push = null, where = null;
		Box own = new Box(), other = new Box();
		int beside = l < 3 ? 3 - l : 7 - l;
		for (int half = 0; half < 2; half++) {
			if (l == 0 && !head(half, own)) {
				continue;
			}
			for (int o = 0; o < (l == 0 ? 7 : 6); o++) {
				if (l == 0 && o < 3 && (half == 0 || o > 0)) {
					// (the head sits on the trunk; only its nose can be in it)
					continue;
				}
				// (legs side by side have no joint in each other)
				if (l > 0 && !limb(l, half, o == 0 || l < 3, own)) {
					continue;
				}
				boolean there = switch (o) {
					case 0 -> box(5, 0, other);
					// (the arms are kept out of its coat too; the legs are under that)
					case 5 -> l < 3 && (l == 0 ? limb(2, 0, true, other) : coat(other));
					// (a leg that is drawn up to the head is stopped by the belly)
					case 1, 2 -> l < 3 && head(o - 1, other);
					default -> limb(l == 0 ? 1 + (o - 3) / 2 : beside, (o - 3) % 2, l == 1 || l == 2, other);
				};
				if (!there) {
					continue;
				}
				float deep = into(own, other, up, way, at);
				// (two limbs in each other each go half the way)
				deep *= (o == 3 || o == 4) && l > 0 ? 0.5F : 1.0F;
				if (deep > deepest) {
					deepest = deep;
					push = new Vector3f(way);
					where = new Vector3f(at);
				}
			}
		}
		if (push == null) {
			return false;
		}
		Vector3f arm = where.sub(joint), axis = new Vector3f(arm).cross(push);
		float lever = axis.length();
		if (lever < 0.1F) {
			return false;
		}
		turns[l].premul(new Quaternionf().rotationAxis(Math.min(STEP, (deepest + NEAR * 0.5F) / Math.max(SHORT, lever)), axis.div(lever)));
		return true;
	}

	/** Whether box {@code a} has all of {@code b} in it: a second skin over it. */
	private static boolean holds(float[] a, float[] b) {
		return a[0] <= b[0] && a[1] <= b[1] && a[2] <= b[2] && a[3] >= b[3] && a[4] >= b[4] && a[5] >= b[5];
	}

	/** What is worn over the trunk and stands out from it, if that is part of the model (an illager's coat; not a skin's second layer). */
	private boolean coat(Box out) {
		for (int i = 1; i < boxes[5].length; i++) {
			if (boxes[5][i][0] <= boxes[5][0][0] - COAT) {
				return box(5, i, out);
			}
		}
		return false;
	}

	/** So far (pixels). */
	private static final float COAT = 0.4F;

	/** The head (0), or the nose on it (1) if it has one. */
	private boolean head(int i, Box out) {
		return boxes[0].length > i && (i == 0 || !holds(boxes[0][i], boxes[0][0])) && box(0, i, out);
	}

	/** Limb {@code l}'s upper (0) or lower (1) half as it's turned and folded now, less its joint if {@code hangs}. */
	private boolean limb(int l, int half, boolean hangs, Box out) {
		if (boxes[l].length == 0) {
			return false;
		}
		float[] b = boxes[l][0];
		float fold = l < 3 ? LimbFolds.ELBOW : LimbFolds.KNEE, from = hangs ? JOINT * 0.5F * Math.min(b[3] - b[0], b[5] - b[2]) : b[1];
		if (fold >= b[4]) {
			// (too short to fold)
			return half == 0 && set(out, b[0], from, b[2], b[3], b[4], b[5], l, 0.0F, 0.0F);
		}
		return half == 0 ? set(out, b[0], from, b[2], b[3], fold, b[5], l, 0.0F, 0.0F) : set(out, b[0], Math.max(from, fold), b[2], b[3], b[4], b[5], l, bends[l - 1], fold);
	}

	private boolean box(int part, int i, Box out) {
		float[] b = boxes[part].length > i ? boxes[part][i] : null;
		return b != null && set(out, b[0], b[1], b[2], b[3], b[4], b[5], part, 0.0F, 0.0F);
	}

	private boolean set(Box out, float x0, float y0, float z0, float x1, float y1, float z1, int part, float bend, float joint) {
		if (y1 - y0 < 0.01F) {
			return false;
		}
		out.half[0] = (x1 - x0) * 0.5F;
		out.half[1] = (y1 - y0) * 0.5F;
		out.half[2] = (z1 - z0) * 0.5F;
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

	/**
	 * How far (pixels) box {@code a} is in {@code b}, 0 if it isn't; {@code up}: see {@link #up}; {@code way}: which way it's the least far out of it, {@code at}:
	 * about where it's in it.
	 */
	static float into(Box a, Box b, Vector3f up, Vector3f way, Vector3f at) {
		Vector3f off = new Vector3f(a.middle).sub(b.middle), axis = new Vector3f();
		float least = Float.MAX_VALUE, cost = Float.MAX_VALUE;
		for (int i = 0; i < 15; i++) {
			if (i < 3) {
				axis.set(a.ways[i]);
			} else if (i < 6) {
				axis.set(b.ways[i - 3]);
			} else {
				axis.set(a.ways[(i - 6) / 3]).cross(b.ways[(i - 6) % 3]);
				float length = axis.length();
				if (length < 0.05F) {
					continue;
				}
				axis.div(length);
			}
			float apart = off.dot(axis);
			if (apart < 0.0F) {
				axis.negate();
				apart = -apart;
			}
			float deep = reach(a, axis) + reach(b, axis) - apart;
			if (deep <= 0.0F) {
				return 0.0F;
			}
			float costs = deep + (up == null ? 0.0F : GROUND * Math.max(0.0F, -up.dot(axis)));
			if (costs < cost) {
				cost = costs;
				least = deep;
				way.set(axis);
			}
		}
		// the corner, edge or side of a that's deepest in b, no further along than b reaches
		at.set(a.middle);
		for (int i = 0; i < 3; i++) {
			float leans = a.ways[i].dot(way), to = b.middle.dot(a.ways[i]) - a.middle.dot(a.ways[i]);
			float along = Math.max(-1.0F, Math.min(1.0F, -leans * 8.0F)) * a.half[i];
			float most = Math.min(a.half[i], to + reach(b, a.ways[i])), low = Math.max(-a.half[i], to - reach(b, a.ways[i]));
			at.add(new Vector3f(a.ways[i]).mul(Math.max(low, Math.min(most, along))));
		}
		return least;
	}

	static float reach(Box box, Vector3f way) {
		return box.half[0] * Math.abs(box.ways[0].dot(way)) + box.half[1] * Math.abs(box.ways[1].dot(way)) + box.half[2] * Math.abs(box.ways[2].dot(way));
	}
}
