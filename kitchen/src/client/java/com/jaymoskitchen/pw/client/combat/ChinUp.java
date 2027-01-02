package com.jaymoskitchen.pw.client.combat;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * The chin over the arms in a finisher whose two hands hold one thing: a head that looks down goes into arms held across the chest, and those
 * can't go wide without the hands coming off it. Worked out once for a move. Only what's drawn.
 */
public final class ChinUp {
	/** A move's pose at a tick: the right arm's and the left arm's x, y and z turns, and the head's tip (radians). */
	@FunctionalInterface
	public interface Arms {
		float[] at(float t);
	}

	/** This deep touches and no more; the furthest the head goes up, and how finely that's looked for (pixels). */
	private static final float GRAZE = 0.3F, UP = 2.0F, FINER = 0.1F;
	/** In a tick of the move there are so many steps; an arm comes so many of them behind its pose, and this many are smoothed over on either side. */
	private static final int FINE = 2, LATE = 4, EARLY = 2, SMOOTH = 3;
	private static final float[] HEAD = {-4, -8, -4, 4, 0, 4}, RIGHT = {-3, -2, -2, 1, 10, 2}, LEFT = {-1, -2, -2, 3, 10, 2};

	/** How far up it goes (pixels). */
	private final float[] up;

	public ChinUp(float end, Arms arms) {
		int n = Mth.ceil(end * FINE) + 1;
		float[] least = new float[n], wide = new float[n];
		TurnedBox head = new TurnedBox();
		TurnedBox[] limbs = {new TurnedBox(), new TurnedBox()};
		Quaternionf turn = new Quaternionf();
		boolean any = false;
		for (int i = 0; i < n; i++) {
			float[] pose = arms.at((float) i / FINE);
			limbs[0].set(RIGHT, -5.0F, 2.0F, 0.0F, turn.rotationZYX(pose[2], pose[1], pose[0]));
			limbs[1].set(LEFT, 5.0F, 2.0F, 0.0F, turn.rotationZYX(pose[5], pose[4], pose[3]));
			turn.rotationX(pose[6]);
			float up = 0.0F;
			while (up <= UP && deep(head.set(HEAD, 0.0F, -up, 0.0F, turn), limbs) > GRAZE) {
				up += FINER;
			}
			// (not out of arms that go up past it: those go round it)
			least[i] = up > UP ? 0.0F : up;
			any |= least[i] > 0.0F;
		}
		this.up = new float[any ? n : 1];
		if (!any) {
			return;
		}
		for (int i = 0; i < n; i++) {
			for (int j = Math.max(0, i - LATE); j <= Math.min(n - 1, i + EARLY); j++) {
				wide[i] = Math.max(wide[i], least[j]);
			}
		}
		for (int i = 0; i < n; i++) {
			float sum = 0.0F, of = 0.0F;
			for (int j = -SMOOTH; j <= SMOOTH; j++) {
				float share = SMOOTH + 1 - Math.abs(j);
				sum += share * wide[Mth.clamp(i + j, 0, n - 1)];
				of += share;
			}
			this.up[i] = sum / of;
		}
	}

	private static float deep(TurnedBox head, TurnedBox[] limbs) {
		return Math.max(TurnedBox.into(head, limbs[0]), TurnedBox.into(head, limbs[1]));
	}

	/** How far up the head is at tick {@code t} (pixels). */
	public float at(float t) {
		float i = Mth.clamp(t * FINE, 0.0F, this.up.length - 1.0F);
		int from = (int) i;
		return Mth.lerp(i - from, this.up[from], this.up[Math.min(from + 1, this.up.length - 1)]);
	}
}
