package com.jaymoskitchen.pw.core;

/**
 * The martial-arts moves shadowboxing draws on ({@link Shadowbox}), numbered as Jaymo's Powers' Z Fighter combo numbers
 * them so the poses match: the lead jab (a step in), the reverse punch (hip turned through), the rear elbow, the chi palm
 * (open-hand thrust), the rising knee, the front snap kick, the roundhouse, the leg sweep, the crescent kick, the axe
 * kick, the spinning back kick, the spinning hook kick, the double palm, the flying knee, the flying double kick, the
 * rising dragon fist and the tornado kick. In Kitchen they are only ever thrown at nothing: they hit no one.
 */
public final class ShadowArts {
	public static final int JAB = 0, REVERSE_PUNCH = 1, ELBOW = 2, CHI_PALM = 3, RISING_KNEE = 4, FRONT_KICK = 5, ROUNDHOUSE = 6,
		LEG_SWEEP = 7, CRESCENT_KICK = 8, AXE_KICK = 9, SPIN_BACK_KICK = 10, SPIN_HOOK_KICK = 11, DOUBLE_PALM = 12, FLYING_KNEE = 13,
		FLYING_DOUBLE_KICK = 14, DRAGON_FIST = 15, TORNADO_KICK = 16;
	public static final int MOVES = 17;

	private ShadowArts() {
	}

	/** Thrown with a leg (a heavier swish). */
	public static boolean kick(int move) {
		return switch (move) {
			case RISING_KNEE, FRONT_KICK, ROUNDHOUSE, LEG_SWEEP, CRESCENT_KICK, AXE_KICK, SPIN_BACK_KICK, SPIN_HOOK_KICK, FLYING_KNEE,
				FLYING_DOUBLE_KICK, TORNADO_KICK -> true;
			default -> false;
		};
	}
}
