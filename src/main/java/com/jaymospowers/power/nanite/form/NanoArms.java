package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * The nanites' six arms (Andy's nanite picks D5 and Q6, 2026-12-09): the wall climber is now six arms of nanites grown from
 * the back, walking you up walls, along ceilings and over gaps with the Rig Octo Core's arm walk rules (its client's crawl,
 * slam and stride, {@code RigOctoClient}), drawn with the Octo arms' reach in the nanites' gunmetal and amethyst. They are
 * out while you're in the climber's form ({@link NanoForm#CLIMB}); holding them out costs a trickle of energy
 * ({@link EnergyRules#ARMS}).
 */
public final class NanoArms {
	private NanoArms() {
	}

	/** Whether {@code player}'s nanite arms are out and walking (both sides). */
	public static boolean out(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.form() == NanoForm.CLIMB && state.feature(NanoFeatures.CLIMB) && ClimbRules.canHold(player);
	}
}
