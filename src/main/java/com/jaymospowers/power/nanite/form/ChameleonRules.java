package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The chameleon: crouch and hold still, and after a moment your cubes take on the colors of whatever is behind
 * them, from each viewer's own angle. You nearly vanish: mobs more than a few blocks away lose you (one right
 * next to you still makes you out). Moving, standing up, swinging, using an item or getting hurt ends it.
 */
public final class ChameleonRules {
	private ChameleonRules() {
	}

	/** Ticks of crouching still before you blend in (1.5 seconds). */
	public static final int STILL_TICKS = 30;
	/** Mobs closer than this (blocks) still make you out while you're blending in. */
	public static final double SEEN_WITHIN = 4.0;

	/**
	 * The shapes you can blend in as: your own body (crouched and still) and the wall climber (still on the wall: your
	 * cubes take on the wall around you, like something waiting on a cave wall).
	 */
	public static boolean blendsIn(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.CLIMB;
	}

	/** Is this player blended in right now? */
	public static boolean blending(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.blending() && blendsIn(state.form()) && state.feature(NanoFeatures.CHAMELEON);
	}

	/** Has this mob lost sight of a blended-in player (too far away to make them out)? World side only. */
	public static boolean lost(final LivingEntity attacker, final LivingEntity target) {
		if (!(target instanceof Player player) || attacker.level().isClientSide() || !blending(player)) {
			return false;
		}
		return attacker.distanceToSqr(player) > SEEN_WITHIN * SEEN_WITHIN;
	}
}
