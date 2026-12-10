package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The decoy: half your cubes step off as a copy of you (your skin, your name, what you hold and wear) that runs off
 * the way you're looking. Monsters near you or near it go after it instead of you. Until it comes back you're
 * see-through (half your cubes are gone), and mobs more than a few blocks away can't make you out. It comes back when
 * its time is up, when you call it (press the key again) or when it's torn apart: it falls to pieces where it is and
 * the cubes fly back to you, so whatever was chasing it is left over there.
 */
public final class DecoyRules {
	private DecoyRules() {
	}

	/** How long it runs before it comes back by itself (ticks: 12 seconds). */
	public static final int TIME = 12 * 20;
	/** How fast it runs (the same as you sprinting). */
	public static final float SPEED = 0.13F;
	/** Monsters this close to you (blocks) when it sets off, already after you or not, go after it instead. */
	public static final double LURE = 24.0;
	/** Monsters this close to it go after it as it runs past. */
	public static final double DRAW = 16.0;
	/** While it's out, mobs closer than this (blocks) still make you out. */
	public static final double SEEN_WITHIN = 4.0;
	/** The entity tag every decoy carries (one left behind in a saved world is cleared away when it loads). */
	public static final String TAG = "jaymosnanites.decoy";

	/** Does this player have a decoy out right now? */
	public static boolean out(final Player player) {
		return NanoAttachments.decoy(player) != 0;
	}

	/** Has this mob lost sight of a player whose decoy is out (too far away to make them out)? World side only. */
	public static boolean lost(final LivingEntity attacker, final LivingEntity target) {
		if (!(target instanceof Player player) || attacker.level().isClientSide() || !out(player)) {
			return false;
		}
		return attacker.distanceToSqr(player) > SEEN_WITHIN * SEEN_WITHIN;
	}

	/**
	 * The forms you can send a decoy out from: any where you're still yourself, standing, flying, climbing or rolling
	 * (it drops to the ground and runs). Not a block, a boat, a mob copy, a swarm, or a body spread into a wall, a
	 * bridge or letters.
	 */
	public static boolean sendsFrom(final NanoForm form) {
		return switch (form) {
			case HUMAN, GLIDER, THRUST, CLIMB, GRAPPLE, BALL, SQUEEZE, CUSHION -> true;
			default -> false;
		};
	}
}
