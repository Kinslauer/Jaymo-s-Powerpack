package com.jaymospowers.client.implant;

import com.jaymospowers.client.combat.BashClient;
import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.implant.ArmTools;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;

/**
 * An arm implant's click on this side ({@link ArmTools}): in combat mode, with that hand empty, the attack click is the
 * main hand's arm implant's and the use click is the off hand's (not at a block in reach). The presses are taken before vanilla's and Combo Clash's
 * tick read them ({@link ComboClashClient#BEFORE_CLASH}), so no punch, dig or right click goes with them. The guard key's
 * clicks (the shove and the kick, {@link BashClient}), sneaking (a takedown) and a click on someone downed or helpless (a
 * finisher) stay what they were.
 */
public final class ArmToolsClient {
	private ArmToolsClient() {
	}

	static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, ArmToolsClient::take);
	}

	/** Whether the attack key is the main arm implant's just now (no swing, no dig). */
	public static boolean holdsAttack(Minecraft minecraft) {
		return free(minecraft) && ArmTools.takes(minecraft.player, false) != null;
	}

	/**
	 * Whether the use key is the off arm implant's just now (nothing is used with it). Not at a block in reach, so doors,
	 * chests and levers still open in combat mode.
	 */
	public static boolean ownsUse(Minecraft minecraft) {
		return free(minecraft) && !(minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.BLOCK)
			&& ArmTools.takes(minecraft.player, true) != null;
	}

	private static boolean free(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && minecraft.gui.screen() == null && !player.isShiftKeyDown() && !BashClient.owns(minecraft)
			&& !FinisherClient.aimingAtHelpless(minecraft);
	}

	private static void take(Minecraft minecraft) {
		if (minecraft.player == null || !ClientPlayNetworking.canSend(ArmTools.Use.TYPE)) {
			return;
		}
		if (holdsAttack(minecraft)) {
			boolean clicked = false;
			while (minecraft.options.keyAttack.consumeClick()) {
				clicked = true;
			}
			if (clicked) {
				ClientPlayNetworking.send(new ArmTools.Use(false));
			}
		}
		if (ownsUse(minecraft)) {
			boolean clicked = false;
			while (minecraft.options.keyUse.consumeClick()) {
				clicked = true;
			}
			if (clicked) {
				ClientPlayNetworking.send(new ArmTools.Use(true));
			}
		}
	}
}
