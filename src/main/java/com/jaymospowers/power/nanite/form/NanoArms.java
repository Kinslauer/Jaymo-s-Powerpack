package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * The legs form's six legs (Andy 2026-12-10: "a passive form that turns your lower half into nanites, and when you activate you
 * go into an elevated arm walk mode like the octo arms and tendrils, 6 legs extending from your waist, and when you encounter a
 * wall, some arms move to your back"). In the legs form ({@link NanoForm#LEGS}) your lower half is nanites and you walk as
 * ever; risen ({@link NanoForm#RISEN}) the nanite legs flow into six legs from your waist and walk you by the Rig Octo Core's
 * arm walk ({@code RigOcto.armWalk}, {@code RigOctoClient}): up walls, along ceilings and over gaps, two blocks up and quicker
 * than a Core's (pick r2). At a wall three of them move round to your back and reach up over your shoulders while three push
 * from your waist; under a ceiling all six go to your back. Each one roots on whichever side of you its foot is, so you can
 * look all round while they hold on (Andy's note on r3). Up on them costs a trickle of energy ({@link EnergyRules#ARMS}); the
 * legs form on the ground is free.
 */
public final class NanoArms {
	private NanoArms() {
	}

	/** Whether {@code player} is up on the six legs, walking on them (both sides). */
	public static boolean out(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.form() == NanoForm.RISEN && state.feature(NanoFeatures.LEGS) && ClimbRules.canHold(player);
	}

	/** Whether {@code player}'s lower half is nanites: in the legs form, on the ground or risen (both sides). */
	public static boolean legs(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && (state.form() == NanoForm.LEGS || state.form() == NanoForm.RISEN) && state.feature(NanoFeatures.LEGS);
	}

	/** A nanite leg's footstep: a soft crystal tick, quiet enough to creep by (Andy's pick l4). */
	public static void softStep(final Player player) {
		if (!player.isSilent()) {
			player.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_STEP, 0.12F, 1.3F + player.getRandom().nextFloat() * 0.2F);
		}
	}

	/** Whether this form is the legs form, on the ground or risen. */
	public static boolean legsForm(final NanoForm form) {
		return form == NanoForm.LEGS || form == NanoForm.RISEN;
	}
}
