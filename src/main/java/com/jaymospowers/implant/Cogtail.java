package com.jaymospowers.implant;

import com.jaymospowers.rig.RigImplant;
import net.minecraft.server.level.ServerPlayer;

/**
 * (Andy's Cogtail picks, 2026-12-14) The parts a Cogtail, the Frostborn who fitted themselves out to fight like the
 * Warrior-born, comes into the world with: the tail graft (its spring blade tip built in), a brass eyepiece and a Reactor.
 * Kingdoms calls these through {@code PowersCompat.sprintMove} when a player is given the look ({@code Cogtails}), and marks
 * them fitted on the answer: true once it's been seen to, also when every slot was taken already.
 * A cut-out graft is gone like any part, so a lost tail is fitted again by a tinker, never grown back.
 */
public final class Cogtail {
	private Cogtail() {
	}

	/** Fits the starting parts into the slots that are free. */
	public static boolean starter(ServerPlayer player) {
		graft(player);
		if (Implants.in(player, ImplantSlot.EYES).isEmpty()) {
			Implants.put(player, ImplantSlot.EYES, Implants.make(ImplantKind.EYEPIECE, Finish.BRASS));
		}
		RigImplant.bornWith(player);
		return true;
	}

	/** Fits a black-iron tail graft if the spine is free (a Frostborn who has drifted into a Cogtail). */
	public static boolean graft(ServerPlayer player) {
		if (Implants.in(player, ImplantSlot.SPINE).isEmpty()) {
			Implants.put(player, ImplantSlot.SPINE, Implants.make(ImplantKind.TAIL_GRAFT, Finish.BLACK_IRON));
		}
		return true;
	}
}
