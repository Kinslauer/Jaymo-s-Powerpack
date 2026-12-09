package com.jaymospowers.power.nanite.form;

import net.minecraft.util.Mth;

/**
 * The superhero landing: hold crouch as you land a big fall and you slam down on one knee, your legs bursting out
 * across the ground as a shockwave that knocks everything near you away (and hurts monsters). The farther you fell,
 * the wider and harder it hits. You take no fall damage from it.
 */
public final class LandingRules {
	private LandingRules() {
	}

	/** A fall has to be longer than this (blocks) to land like that. */
	public static final double MIN_FALL = 4.0;
	/** At this fall (blocks) and beyond, it hits as hard as it can. */
	public static final double FULL_FALL = 20.0;

	/** How hard this fall lands (0 = just enough, 1 = as hard as it gets). */
	public static float power(final double fallDistance) {
		return (float) Mth.clamp((fallDistance - MIN_FALL) / (FULL_FALL - MIN_FALL), 0.0, 1.0);
	}

	/** How far the shockwave reaches (blocks): 3 to 7. */
	public static double radius(final float power) {
		return 3.0 + 4.0 * power;
	}

	/** How hard something {@code near} the middle (1 = right there, 0 = at the edge) is thrown back. */
	public static double push(final float power, final double near) {
		return (0.7 + 1.1 * power) * (0.35 + 0.65 * near);
	}

	/** How high it's thrown (blocks per tick, upward). */
	public static double lift(final float power, final double near) {
		return (0.22 + 0.25 * power) * (0.4 + 0.6 * near);
	}

	/**
	 * The cushion's soft landing (any fall that would hurt, landed standing up): no change of shape, the body just gives at
	 * the knees and a few cubes splash out at the feet. Longer than this (blocks) for it to show.
	 */
	public static final double SOFT_FALL = 3.0;

	/** How deep a soft landing gives (0 = just enough, 1 = from about 15 blocks up). */
	public static float softPower(final double fallDistance) {
		return (float) Mth.clamp((fallDistance - SOFT_FALL) / 12.0, 0.0, 1.0);
	}

	/**
	 * Density on the suit: extra damage for every block fallen (a quarter of a half heart for each level, half what it
	 * adds to a mace's one target, since this hits everything around you), counted up to FULL_FALL, less toward the edge.
	 */
	public static float density(final int level, final double fallDistance, final double near) {
		return level <= 0 ? 0.0F : (float) (0.25 * level * Math.min(fallDistance, FULL_FALL) * (0.3 + 0.7 * near));
	}

	/** Damage to a monster (half hearts): 2 to 8 right next to you, less toward the edge. */
	public static float damage(final float power, final double near) {
		return (float) ((2.0 + 6.0 * power) * (0.3 + 0.7 * near));
	}
}
