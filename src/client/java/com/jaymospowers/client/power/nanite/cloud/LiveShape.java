package com.jaymospowers.client.power.nanite.cloud;

/**
 * A form whose shape is worked out fresh every frame because it moves with you (the climber's limbs,
 * the rolling ball), instead of a fixed set of spots.
 */
interface LiveShape {
	/**
	 * Every cube's target for this moment: position (relative to the feet, world axes), turn, and half size.
	 * {@code half} is a normal cube's half size.
	 */
	void place(PlayerFrame frame, float time, float half, float[] targetPos, float[] targetRot, float[] targetSize);

	/** Extra nanite light on this cube right now (0 for none): sparkles, flashes where something hit. */
	default float glow(final int i, final float time) {
		return 0.0F;
	}
}
