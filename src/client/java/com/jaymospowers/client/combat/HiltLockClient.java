package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.combat.HiltLock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Your side of a blade lock ({@link HiltLock}): the clicks don't strike, and each fresh press of jump, Sneak, a walk key
 * or attack is a push against the other blade, sent to the server, which counts them.
 */
public final class HiltLockClient {
	private HiltLockClient() {
	}

	public static void init() {
		ClientPreAttackCallback.EVENT.register(ComboClashClient.BEFORE_CLASH,
			(minecraft, player, clicks) -> HiltLock.locked(player));
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, HiltLockClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !HiltLock.locked(player)) {
			return;
		}
		boolean push = com.jaymospowers.client.StruggleKeys.pressed();
		while (minecraft.options.keyAttack.consumeClick()) {
			push = true;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// dropped
		}
		minecraft.options.keyUse.setDown(false);
		if (push && minecraft.gui.screen() == null) {
			ClientPlayNetworking.send(new HiltLock.Push());
		}
	}
}
