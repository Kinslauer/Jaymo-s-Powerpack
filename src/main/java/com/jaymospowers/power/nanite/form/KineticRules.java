package com.jaymospowers.power.nanite.form;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Kinetic charge: hits you take charge your cubes (they glow brighter and turn violet), and crouching and punching lets
 * it all out as a blast in front of you. The more you stored, the farther and harder it hits.
 */
public final class KineticRules {
	private KineticRules() {
	}

	/** The most the nanites can hold (half hearts of damage taken: 10 hearts). */
	public static final int MAX = 20;
	/** A blast needs at least this much. */
	public static final int MIN_RELEASE = 2;
	/** How wide the blast spreads (degrees either side of where you look). */
	public static final double HALF_ANGLE = 50.0;
	/** ...with Multishot on the suit: fanned out wider, nearly half the way round you. */
	public static final double MULTISHOT_HALF_ANGLE = 80.0;
	/** With Channeling in a thunderstorm: the most lightning bolts one blast calls down. */
	public static final int MAX_BOLTS = 8;
	/** ...and only on what's farther from you than this (blocks, sideways): lightning burns everything within 3 blocks of where it strikes. */
	public static final double BOLT_CLEAR = 4.5;

	/** Whether a hit like this charges the nanites: blows, shots and blasts do; burning, drowning and the like don't. */
	public static boolean charges(final DamageSource source) {
		return source.getEntity() != null || source.getDirectEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION)
			|| source.is(DamageTypeTags.IS_FALL);
	}

	/** How much a hit adds (half hearts taken, at least one). */
	public static int gain(final float damageTaken) {
		return Math.max(1, Math.round(damageTaken));
	}

	/** How full (0 to 1). */
	public static float power(final int charge) {
		return Math.min(1.0F, Math.max(0, charge) / (float) MAX);
	}

	/** How far the blast reaches (blocks): 3 to 8. */
	public static double range(final float power) {
		return 3.0 + 5.0 * power;
	}

	/** How hard something is thrown ({@code near}: 1 right in front of you, 0 at the far end). */
	public static double push(final float power, final double near) {
		return (0.5 + 2.0 * power) * (0.5 + 0.5 * near);
	}

	/** How high it's thrown (blocks per tick). */
	public static double lift(final float power, final double near) {
		return (0.2 + 0.3 * power) * (0.5 + 0.5 * near);
	}

	/** Damage to a monster (half hearts): up to 16 right in front of you at full charge. */
	public static float damage(final float power, final double near) {
		return (float) ((1.0 + 15.0 * power) * (0.4 + 0.6 * near));
	}

	/**
	 * The forms you can let the charge out from (crouch + punch): your own body, and in flight, on thrusters (crouch
	 * sinks you there) or gliding. Not on a wall, the grapple or as a ball: crouch lets go or stands you up in those.
	 */
	public static boolean releasesFrom(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.THRUST || form == NanoForm.GLIDER;
	}

	/** Rolling faster than this as a charged ball (blocks a tick) into something lets the charge out into it: bowling. */
	public static final double BOWL_SPEED = 0.25;

	/** What a bowling ball's charge goes off against: living things, not armor stands or decoys and other mannequins. */
	public static boolean bowlsAt(final net.minecraft.world.entity.Entity entity) {
		return entity instanceof net.minecraft.world.entity.LivingEntity && !(entity instanceof net.minecraft.world.entity.decoration.ArmorStand)
			&& !(entity instanceof net.minecraft.world.entity.decoration.Mannequin);
	}
}
