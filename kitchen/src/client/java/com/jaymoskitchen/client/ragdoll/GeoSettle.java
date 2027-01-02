package com.jaymoskitchen.client.ragdoll;

import java.util.Arrays;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lays a body made of bones on the ground rather than in it. The physics knows such a body as a block or a few balls the size of its hitbox; its
 * model is another size, and has wings, tails, legs and staffs past that. What the body mostly is, is set down on its lowest point; what hangs on that
 * (a bone with all on it a small share of the whole) gives instead, turned up about its own joint until it lies along the ground.
 * Whatever is still too low after that lifts it all.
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
	/** Not drawn. */
	boolean[] hidden = new boolean[0];

	/** Found: how far it's all lifted (less than nothing: let down); how far each bone is turned on top of what those over it are; and all that together. */
	float lift;
	Quaternionf[] turn = new Quaternionf[0], whole = new Quaternionf[0];

	/** How much of the lift is for what hangs; how far over the ground the lowest of what doesn't is. */
	private float extra, heavy;
	/** How far it's let down. */
	private float lower;
	private Ground ground;
	private float[] at = new float[0], hinge = new float[0], under = new float[0];
	private Quaternionf[] wants = new Quaternionf[0];
	private boolean[] trunk = new boolean[0];
	private final Quaternionf by = new Quaternionf();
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
			hidden = new boolean[bones];
			trunk = new boolean[bones];
			under = new float[bones];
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
	 * One that stops a little short of the ground is let down on it, if it {@code lies} and doesn't hover.
	 */
	void settle(Ground ground, float share, float step, float rise, float fall, boolean lies) {
		this.ground = ground;
		want(share);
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
		lower += Math.clamp(Math.min(over, LOWERS) * Math.clamp((IN_AIR - over) / LOWERS, 0.0F, 1.0F) * share - lower, -rise, rise);
		// (never into the ground)
		lower = Math.min(lower, over);
		lift = up * share + extra - lower;
	}

	/** How each bone would be turned ({@link #wants}) if it could be at once. */
	private void want(float share) {
		float all = 0.0F;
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
		for (int i = 0; i < count; i++) {
			if (!trunk[i]) {
				raise(i, level);
			}
		}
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
			if (far < 1.0E-4F || flat < 1.0E-5F) {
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
			carry(i, x, y, z);
		}
	}

	/** Bone {@code i} and all that hangs on it turned {@link #by} about x, y, z. */
	private void carry(int i, float x, float y, float z) {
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
