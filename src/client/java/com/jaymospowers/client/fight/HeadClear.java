package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyRig;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The chin over the arms: a head that looks down goes down into an arm that's held across the chest. It's raised on its neck until it
 * lies on the arm, no further than it's tipped into the chest, so no gap shows under it. Drawing only.
 */
final class HeadClear {
	/** This deep touches and no more; the furthest it's raised, and how far a level one is (pixels). */
	private static final float GRAZE = 0.3F, MOST = 2.6F, LEVEL = 0.6F;
	/** How finely that's looked for (pixels), and how fast it comes and goes (pixels a tick). */
	private static final float STEP = 0.2F, GOES = 0.8F, LOST = 3.0F;
	/** When it's in the arms all the way up, it's raised for so much less (pixels). */
	private static final float WORTH = 0.3F;
	/** Where a box has its top and its lower end. */
	private static final int TOP = 1, END = 4;

	/** A body: how far its head is raised. */
	static final class Track {
		private float up;
		private float seen = Float.NaN;
	}

	private final TurnedBox[] arms = {new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox()};
	private final TurnedBox head = new TurnedBox();
	private final float[] half = new float[6];
	private final Vector3f up = new Vector3f(), corner = new Vector3f();
	private final Quaternionf fore = new Quaternionf();

	/** Arm {@code i} (0 the right) at {@code at}, turned by {@code turn}, its elbow folded ahead by {@code bend}. */
	void arm(int i, float[] box, Vector3f at, Quaternionf turn, float bend) {
		System.arraycopy(box, 0, this.half, 0, 6);
		this.half[END] = BodyRig.ELBOW;
		this.arms[2 * i].set(this.half, at.x, at.y, at.z, turn);
		this.half[TOP] = 0.0F;
		this.half[END] = box[END] - BodyRig.ELBOW;
		Vector3f elbow = turn.transform(this.corner.set(0.0F, BodyRig.ELBOW, 0.0F)).add(at);
		this.arms[2 * i + 1].set(this.half, elbow.x, elbow.y, elbow.z, this.fore.set(turn).rotateX(-bend));
	}

	/** Raises the head at {@code at}, turned by {@code turn}, on a {@code trunk}, at {@code now} (ticks). */
	void raise(Track track, float[] box, Vector3f at, Quaternionf turn, Quaternionf trunk, float now) {
		Vector3f up = trunk.transform(this.up.set(0.0F, -1.0F, 0.0F));
		float to = 0.0F, deep = in(box, at, turn, 0.0F);
		if (deep > GRAZE) {
			float low = 0.0F;
			for (int i = 0; i < 4; i++) {
				low = Math.max(low, -turn.transform(this.corner.set(box[(i & 1) * 3], box[END], box[2 + (i >> 1) * 3])).dot(up));
			}
			float most = Math.min(MOST, low + LEVEL), least = deep - WORTH;
			for (float by = STEP; by <= most; by += STEP) {
				float is = in(box, at, turn, by);
				if (is < least) {
					least = is;
					to = by;
				}
				if (is <= GRAZE) {
					break;
				}
			}
		}
		float passed = now - track.seen;
		track.seen = now;
		track.up = passed >= 0.0F && passed <= LOST ? Mth.clamp(to, track.up - GOES * passed, track.up + GOES * passed) : to;
		at.fma(track.up, up);
	}

	private float in(float[] box, Vector3f at, Quaternionf turn, float by) {
		TurnedBox head = this.head.set(box, at.x + this.up.x * by, at.y + this.up.y * by, at.z + this.up.z * by, turn);
		float deep = 0.0F;
		for (TurnedBox arm : this.arms) {
			deep = Math.max(deep, TurnedBox.into(head, arm));
		}
		return deep;
	}
}
