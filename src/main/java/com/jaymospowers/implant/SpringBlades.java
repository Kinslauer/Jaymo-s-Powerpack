package com.jaymospowers.implant;

import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * Spring blades: three steel blades that spring out of a forearm bracer (Dege's picks, steam town implants). They show
 * out of the bracer while their owner is in combat mode with that hand empty (drawn by {@code client.implant.ImplantLayer},
 * first person too). Their moves were the old fight's 4-hit string; they come back with the rebuilt fight (Andy,
 * 2026-12-25).
 */
public final class SpringBlades {
	private SpringBlades() {
	}

	static void init() {
	}

	/** The arm slot of {@code player}'s main hand. */
	public static ImplantSlot mainArm(Player player) {
		return player.getMainArm() == HumanoidArm.RIGHT ? ImplantSlot.RIGHT_ARM : ImplantSlot.LEFT_ARM;
	}

	/** Whether {@code player} fights with the blades: fitted in the main hand's arm, and that hand empty. Both sides. */
	public static boolean out(Player player) {
		return player.getMainHandItem().isEmpty() && Implants.shownKind(player, mainArm(player)) == ImplantKind.BLADES;
	}
}
