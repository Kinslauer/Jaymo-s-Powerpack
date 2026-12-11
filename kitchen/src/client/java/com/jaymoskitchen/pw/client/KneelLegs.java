package com.jaymoskitchen.pw.client;

/**
 * Kitchen's stand-in for Powers' KneelLegs: Kitchen's player model has no bending knees (Powers' KneeBend), so a kneel stays
 * as it was keyed (the front leg angled up, the back one out behind) and no knee is bent.
 */
public final class KneelLegs {
	private KneelLegs() {
	}

	/** A kneel as keyed: {@code sink} (blocks), each leg's swing, and no knee bend. */
	public record Legs(float sink, float right, float left, float rightKnee, float leftKnee, float down) {
	}

	/** The key's own kneel, unchanged (no knees to bend in Kitchen). */
	public static Legs remap(float sink, float right, float left) {
		return new Legs(sink, right, left, 0.0F, 0.0F, 0.0F);
	}

	/** No knees to bend in Kitchen. */
	public static void want(Object state, float rightKnee, float leftKnee) {
	}
}
