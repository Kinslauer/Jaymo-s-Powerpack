package com.jaymoskitchen.client.ragdoll;

import java.util.Arrays;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lays a body made of bones on the ground rather than in it. The physics knows such a body as a block or a few balls the size of its hitbox; its
 * model is another size, and has wings, tails, legs and staffs past that. What the body mostly is, is set down on its lowest point; what hangs on that
 * (a bone with all on it a small share of the whole) gives instead, turned up about its own joint until it lies along the ground.
 * Whatever is still too low after that lifts it all. A flat body, which goes down on its belly and not on its side, would lie as it stands, on straight
 * legs: those give too, out to its sides, and it comes down between them.
 * <p>
 * Places are blocks, up is y, from anywhere. Nothing is made anew once it's as big as the body asks.
 */
final class GeoSettle {
	/** A bone with all that hangs on it gives if that's no more than this share of the whole body. */
	private static final float HANGS = 0.3F;
	/** How far one is turned up at the most (radians), in how many goes, and how near is near enough (blocks). */
	private static final float MOST = 1.4F, NEAR = 0.01F / 16.0F;
	private static final int TRIES = 6;
	/** What hangs deep in the ground is lifted out sooner, and let down again: by this share of the way for every block that it may be moved anyway. */
	private static final float SOONER = 2.5F;
	/** How far one that stops short of the ground is let down at the most, and from how far over it that's less and less, as it's then in the air (blocks). */
	private static final float LOWERS = 6.0F / 16.0F, IN_AIR = 12.0F / 16.0F;

	/** The belly of a flat one comes down from no higher than this (blocks), and how much its legs go out to the sides over the way they lean. */
	private static final float BELLY = 1.0F, OUTWARD = 1.0F;

	/** One that's turned into another part is turned less: from this much deeper than it was, all the less over that much more (blocks). */
	private static final float BUMPS = 1.0F / 16.0F, BUMPED = 2.0F / 16.0F;
	/** In the one it hangs on it goes that much deeper as it folds (blocks). */
	private static final float FOLDS = 2.0F / 16.0F;
	/** But not one that would be this deep in the ground then, and less and less from that much sooner (blocks): the whole is lifted for what's left. */
	private static final float STAYS = 10.0F / 16.0F, STAYS_LESS = 4.0F / 16.0F;
	/** What's turned by less doesn't count; that's looked for again once it could have turned by this much, about once a tick (radians). */
	private static final float BARELY = 0.05F, LOOKS = 0.2F;

	/** How high the ground is under a spot. */
	interface Ground {
		float at(float x, float z);
	}

	/** How many bones, each one after the one it hangs on ({@link #parent}, -1 for none). */
	int count;
	int[] parent = new int[0];
	/** How big each one's own boxes are, and where its points start in {@link #points} (one more than there are bones). */
	float[] size = new float[0];
	int[] from = new int[1];
	/** Where its points and each one's joint are, before anything is turned. */
	float[] points = new float[0], joint = new float[0];
	/** The way each one's own x, y and z point (nine for each; none as long as nothing). */
	float[] axes = new float[0];
	/** Not drawn. */
	boolean[] hidden = new boolean[0];

	/** Found: how far it's all lifted (less than nothing: let down); how far each bone is turned on top of what those over it are; and all that together. */
	float lift;
	Quaternionf[] turn = new Quaternionf[0], whole = new Quaternionf[0];

	/** How much of the lift is for what hangs; how far over the ground the lowest of what doesn't is. */
	private float extra, heavy;
	/** How far it's let down; how much of that is a flat one's belly between its legs, and where the middle of that is. */
	private float lower, belly, midX, midZ;
	private Ground ground;
	private float[] at = new float[0], hinge = new float[0], under = new float[0];
	private Quaternionf[] wants = new Quaternionf[0];
	private boolean[] trunk = new boolean[0];
	/** How much less each one is turned for another part that's in its way ({@link #bump}), how long ago that was looked for (radians of turning), and whether it is now. */
	private float[] gives = new float[0];
	private float ago = Float.MAX_VALUE;
	private boolean looks;
	private final Quaternionf by = new Quaternionf(), turned = new Quaternionf();
	private final Vector3f v = new Vector3f();

	/** Room for {@code bones} with {@code corners} points between them. */
	void room(int bones, int corners) {
		count = bones;
		if (parent.length != bones) {
			parent = new int[bones];
			size = new float[bones];
			from = new int[bones + 1];
			joint = new float[bones * 3];
			hinge = new float[bones * 3];
			axes = new float[bones * 9];
			hidden = new boolean[bones];
			trunk = new boolean[bones];
			under = new float[bones];
			gives = new float[bones];
			ago = Float.MAX_VALUE;
			turn = quaternions(bones);
			whole = quaternions(bones);
			wants = quaternions(bones);
		}
		if (points.length != corners * 3) {
			points = new float[corners * 3];
			at = new float[corners * 3];
		}
	}

	private static Quaternionf[] quaternions(int n) {
		Quaternionf[] out = new Quaternionf[n];
		Arrays.setAll(out, i -> new Quaternionf());
		return out;
	}

	/**
	 * Finds {@link #lift} and {@link #turn} for that {@code ground}, {@code share} (0 to 1) of it; no bone turns further than {@code step}
	 * (radians) from how it was the last time, and for what hangs the whole is lifted by no more than {@code rise} more or less than it was: a wing
	 * that swings under it is in the ground for a moment, and doesn't throw the body up. While the body comes down by {@code fall} (blocks) it may be held up by that much too.
	 * One that stops a little short of the ground is let down on it, if it {@code lies} and doesn't hover; one that's {@code flat} then, on its belly.
	 */
	void settle(Ground ground, float share, float step, float rise, float fall, boolean lies, boolean flat) {
		this.ground = ground;
		ago += step;
		looks = ago >= LOOKS;
		want(share, lies && flat);
		ago = looks ? 0.0F : ago;
		boolean any = false;
		for (int i = 0; i < count; i++) {
			by.identity().slerp(wants[i], share);
			float off = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(by.dot(turn[i]))));
			if (off <= step) {
				turn[i].set(by);
			} else {
				turn[i].slerp(by, step / off);
			}
			any |= Math.abs(turn[i].w) < 0.999999F;
		}
		float low = Float.MAX_VALUE;
		System.arraycopy(points, 0, at, 0, points.length);
		System.arraycopy(joint, 0, hinge, 0, joint.length);
		for (int i = 0; i < count; i++) {
			int on = parent[i];
			if (on < 0) {
				whole[i].set(turn[i]);
			} else {
				turn[i].mul(whole[on], whole[i]);
			}
			if (any) {
				// where the one it hangs on has carried its joint, and its points about that
				if (on >= 0) {
					whole[on].transform(v.set(joint[i * 3] - joint[on * 3], joint[i * 3 + 1] - joint[on * 3 + 1], joint[i * 3 + 2] - joint[on * 3 + 2]));
					hinge[i * 3] = hinge[on * 3] + v.x;
					hinge[i * 3 + 1] = hinge[on * 3 + 1] + v.y;
					hinge[i * 3 + 2] = hinge[on * 3 + 2] + v.z;
				}
				for (int c = from[i] * 3; c < from[i + 1] * 3; c += 3) {
					whole[i].transform(v.set(points[c] - joint[i * 3], points[c + 1] - joint[i * 3 + 1], points[c + 2] - joint[i * 3 + 2]));
					at[c] = hinge[i * 3] + v.x;
					at[c + 1] = hinge[i * 3 + 1] + v.y;
					at[c + 2] = hinge[i * 3 + 2] + v.z;
				}
			}
			low = Math.min(low, low(i));
		}
		float up = share <= 0.0F || heavy == Float.MAX_VALUE ? 0.0F : Math.max(0.0F, -heavy);
		float hung = share <= 0.0F || low == Float.MAX_VALUE ? 0.0F : Math.max(0.0F, -up - low);
		float more = hung * share - extra, far = Math.abs(more) * Math.min(1.0F, rise * SOONER);
		// (the further it is to go, the sooner)
		extra += Math.clamp(more, -rise - far, rise + fall + far);
		float over = lies && up <= 0.0F && hung <= 0.0F && low != Float.MAX_VALUE ? Math.max(0.0F, low) : 0.0F;
		float sinks = Math.min(over, belly), rest = over - sinks;
		lower += Math.clamp((sinks + near(rest) * Math.min(rest, LOWERS)) * share - lower, -rise, rise);
		// (never into the ground)
		lower = Math.min(lower, over);
		lift = up * share + extra - lower;
	}

	/** How much one that's {@code over} the ground by that is on it: 1, less and less the higher it's in the air. */
	private static float near(float over) {
		return Math.clamp((IN_AIR - over) / LOWERS, 0.0F, 1.0F);
	}

	/** How each bone would be turned ({@link #wants}) if it could be at once. */
	private void want(float share, boolean flat) {
		float all = 0.0F;
		belly = 0.0F;
		heavy = Float.MAX_VALUE;
		int most = 0;
		for (int i = 0; i < count; i++) {
			wants[i].identity();
			trunk[i] = false;
			under[i] = hidden[i] ? 0.0F : size[i];
			all += under[i];
			most = under[i] > under[most] ? i : most;
		}
		if (share <= 0.0F || count == 0) {
			return;
		}
		for (int i = count - 1; i >= 0; i--) {
			if (parent[i] >= 0) {
				under[parent[i]] += under[i];
			}
		}
		for (int i = most; i >= 0; i = parent[i]) {
			trunk[i] = true;
		}
		System.arraycopy(points, 0, at, 0, points.length);
		System.arraycopy(joint, 0, hinge, 0, joint.length);
		for (int i = 0; i < count; i++) {
			trunk[i] |= parent[i] < 0 || under[i] > HANGS * all;
			if (trunk[i]) {
				heavy = Math.min(heavy, low(i));
			}
		}
		float level = Math.min(0.0F, heavy);
		if (flat && heavy > 0.0F && heavy != Float.MAX_VALUE) {
			level = belly = Math.min(heavy, BELLY) * near(Math.max(0.0F, low()));
			middle();
		}
		for (int i = 0; i < count; i++) {
			if (!trunk[i]) {
				raise(i, level);
				bump(i, level);
			}
		}
	}

	/** Where the middle of the trunk is. */
	private void middle() {
		int n = 0;
		midX = midZ = 0.0F;
		for (int i = 0; i < count; i++) {
			for (int c = from[i] * 3; c < from[i + 1] * 3 && trunk[i] && !hidden[i]; c += 3) {
				midX += at[c];
				midZ += at[c + 2];
				n++;
			}
		}
		midX /= Math.max(1, n);
		midZ /= Math.max(1, n);
	}

	/** Bone {@code i} and all on it turned up about its joint until none of its own points is under {@code level} over the ground, or it lies as near level as its joint lets it. */
	private void raise(int i, float level) {
		float x = hinge[i * 3], y = hinge[i * 3 + 1], z = hinge[i * 3 + 2], gone = 0.0F;
		for (int n = 0; n < TRIES && gone < MOST; n++) {
			int c = lowest(i);
			if (c < 0) {
				return;
			}
			float floor = ground.at(at[c], at[c + 2]) + level;
			if (at[c + 1] >= floor - NEAR) {
				return;
			}
			float dx = at[c] - x, dy = at[c + 1] - y, dz = at[c + 2] - z;
			float flat = (float) Math.sqrt(dx * dx + dz * dz), far = (float) Math.sqrt(flat * flat + dy * dy);
			if (far < 1.0E-4F) {
				return;
			}
			if (belly > 0.0F) {
				// (out to its side of the belly, more than the way it leans)
				float ox = x - midX, oz = z - midZ, o = (float) Math.sqrt(ox * ox + oz * oz);
				if (o > 1.0E-3F) {
					float ux = dx / far + ox / o * OUTWARD, uz = dz / far + oz / o * OUTWARD, u = (float) Math.sqrt(ux * ux + uz * uz);
					if (u > 1.0E-3F) {
						ux /= u;
						uz /= u;
						float along = dx * ux + dz * uz, arm = Math.max(1.0E-4F, (float) Math.sqrt(along * along + dy * dy));
						float out = Math.min(MOST - gone, (float) (Math.asin(Math.clamp((floor - y) / arm, -1.0F, 1.0F)) - Math.atan2(dy, along)));
						if (out <= 1.0E-4F) {
							return;
						}
						gone += out;
						by.rotationAxis(out, -uz, 0.0F, ux);
						wants[i].premul(by);
						carry(i, x, y, z, by);
						continue;
					}
				}
			}
			if (flat < 1.0E-5F) {
				return;
			}
			// (one that points straight down could go up any way, and would flip from one to the other: less and less)
			float straight = Math.min(1.0F, flat / far * 4.0F);
			float angle = (float) (Math.asin(Math.clamp((floor - y) / far, -1.0F, 1.0F)) - Math.asin(Math.clamp(dy / far, -1.0F, 1.0F))) * straight;
			angle = Math.min(angle, MOST - gone);
			if (angle <= 1.0E-4F) {
				return;
			}
			gone += angle;
			by.rotationAxis(angle, -dz / flat, 0.0F, dx / flat);
			wants[i].premul(by);
			carry(i, x, y, z, by);
		}
	}

	/** Bone {@code i}, just {@link #raise raised}, turned back by as much as that put it into another part. */
	private void bump(int i, float level) {
		if (hidden[i] || from[i + 1] == from[i] || 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(wants[i].w))) < BARELY) {
			gives[i] = 0.0F;
			return;
		}
		if (looks) {
			gives[i] = bumped(i, level);
		}
		if (gives[i] <= 0.0F) {
			return;
		}
		float x = hinge[i * 3], y = hinge[i * 3 + 1], z = hinge[i * 3 + 2];
		turned.set(wants[i]);
		carry(i, x, y, z, by.set(turned).conjugate());
		int c = lowest(i);
		float under = c < 0 ? 0.0F : ground.at(at[c], at[c + 2]) + level - at[c + 1];
		carry(i, x, y, z, by.identity().slerp(turned, 1.0F - gives[i] * Math.clamp((STAYS - under) / STAYS_LESS, 0.0F, 1.0F)));
		wants[i].set(by);
	}

	/** How much (0 to 1) bone {@code i} went into other parts by being turned. */
	private float bumped(int i, float level) {
		float most = 0.0F;
		for (int j = 0; j < count; j++) {
			// (not what hangs on it or what it hangs on hangs on, nor one that's still to be raised)
			if (j == i || hidden[j] || from[j + 1] == from[j] || j != parent[i] && on(i, j) || j > i && (on(j, i) || !trunk[j] && low(j) < level)) {
				continue;
			}
			float is = deep(at, i, j, true);
			if (is > BUMPS) {
				most = Math.max(most, is - Math.max(deep(points, i, j, false), BUMPS) - (j == parent[i] ? FOLDS : 0.0F));
			}
		}
		float less = Math.clamp((most - BUMPS) / BUMPED, 0.0F, 1.0F);
		return less * less * (3.0F - 2.0F * less);
	}

	/** Whether bone {@code j} hangs on {@code i}, or is it. */
	private boolean on(int j, int i) {
		while (j > i) {
			j = parent[j];
		}
		return j == i;
	}

	/** How deep bones {@code i} and {@code j} are in each other at {@code p}, {@code i} turned as it's wanted or as it was: 0 if they're clear along either's own ways. */
	private float deep(float[] p, int i, int j, boolean wanted) {
		float least = Float.MAX_VALUE;
		for (int k = 0; k < 6; k++) {
			int a = (k < 3 ? i : j) * 9 + k % 3 * 3;
			v.set(axes[a], axes[a + 1], axes[a + 2]);
			if (v.lengthSquared() < 0.5F) {
				continue;
			}
			if (k < 3 && wanted) {
				wants[i].transform(v);
			}
			float lowI = Float.MAX_VALUE, highI = -Float.MAX_VALUE, lowJ = Float.MAX_VALUE, highJ = -Float.MAX_VALUE;
			for (int c = from[i] * 3; c < from[i + 1] * 3; c += 3) {
				float d = p[c] * v.x + p[c + 1] * v.y + p[c + 2] * v.z;
				lowI = Math.min(lowI, d);
				highI = Math.max(highI, d);
			}
			for (int c = from[j] * 3; c < from[j + 1] * 3; c += 3) {
				float d = p[c] * v.x + p[c + 1] * v.y + p[c + 2] * v.z;
				lowJ = Math.min(lowJ, d);
				highJ = Math.max(highJ, d);
			}
			least = Math.min(least, Math.min(highI - lowJ, highJ - lowI));
			if (least <= 0.0F) {
				return 0.0F;
			}
		}
		return least == Float.MAX_VALUE ? 0.0F : least;
	}

	/** Bone {@code i} and all that hangs on it turned {@code by} about x, y, z. */
	private void carry(int i, float x, float y, float z, Quaternionf by) {
		for (int b = i; b < count; b++) {
			int on = b;
			while (on > i) {
				on = parent[on];
			}
			if (on != i) {
				continue;
			}
			for (int c = from[b] * 3; c < from[b + 1] * 3; c += 3) {
				by.transform(v.set(at[c] - x, at[c + 1] - y, at[c + 2] - z));
				at[c] = v.x + x;
				at[c + 1] = v.y + y;
				at[c + 2] = v.z + z;
			}
			by.transform(v.set(hinge[b * 3] - x, hinge[b * 3 + 1] - y, hinge[b * 3 + 2] - z));
			hinge[b * 3] = v.x + x;
			hinge[b * 3 + 1] = v.y + y;
			hinge[b * 3 + 2] = v.z + z;
		}
	}

	private int lowest(int i) {
		int out = -1;
		float least = Float.MAX_VALUE;
		for (int c = from[i] * 3; c < from[i + 1] * 3 && !hidden[i]; c += 3) {
			float over = at[c + 1] - ground.at(at[c], at[c + 2]);
			if (over < least) {
				least = over;
				out = c;
			}
		}
		return out;
	}

	/** How far over the ground the lowest of bone {@code i} is. */
	private float low(int i) {
		int c = lowest(i);
		return c < 0 ? Float.MAX_VALUE : at[c + 1] - ground.at(at[c], at[c + 2]);
	}

	/** How far over the ground its lowest is as it was last found, without the {@link #lift}. */
	float low() {
		float low = Float.MAX_VALUE;
		for (int i = 0; i < count; i++) {
			low = Math.min(low, low(i));
		}
		return low;
	}
}
