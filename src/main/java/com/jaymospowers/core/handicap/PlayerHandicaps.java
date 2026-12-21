package com.jaymospowers.core.handicap;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;
import net.minecraft.world.entity.player.Player;

/**
 * A player's {@link Handicaps} (our own code; the rules are Limb by Limb's): read the same on both sides, since the missing
 * parts, the fitted limbs and the nanite form are all synced. A fitted prosthetic counts as the limb, and so do nanite legs
 * (the lower half is the swarm's). A creative or spectating player, and a transformed Xenoform (the alien body is its own),
 * have no handicap.
 */
public final class PlayerHandicaps {
	private PlayerHandicaps() {
	}

	/** The parts {@code player} has lost with nothing standing in for them (Dismember bits). */
	public static int bare(Player player) {
		int gone = Dismember.missing(player) & ~Prosthetics.fitted(player) & (Dismember.ARMS | Dismember.LEGS);
		if ((gone & Dismember.LEGS) != 0 && com.jaymospowers.power.nanite.form.NanoArms.legs(player)) {
			gone &= ~Dismember.LEGS;
		}
		return gone;
	}

	/** {@code player}'s handicaps right now ({@link Handicaps#WHOLE} when none apply). */
	public static Handicaps of(Player player) {
		if (player.isCreative() || player.isSpectator() || com.jaymospowers.power.xenoform.XenoformState.transformed(player)) {
			return Handicaps.WHOLE;
		}
		return Handicaps.of(bare(player));
	}

	/** Whether {@code player} can't move themselves at all: no arms and no legs (carrying them still moves them). */
	public static boolean immobile(Player player) {
		return !of(player).canMove();
	}
}
