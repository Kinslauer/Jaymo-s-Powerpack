package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.GroundStab;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The local player's brace for the ground stab ({@link GroundStab}): right-click or the guard key held on your feet with a
 * blade in hand, told to the server as it changes. It takes nothing from those keys: the guard and the weapon's own
 * right-click go on as before, and a push that lands meanwhile digs the blade in.
 */
public final class GroundStabClient {
	private static boolean sent;

	private GroundStabClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(GroundStabClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean held = player != null && minecraft.gui.screen() == null && player.isAlive()
			&& (minecraft.options.keyUse.isDown() || GuardKeyClient.down()) && GroundStab.canBrace(player);
		if (player == null) {
			sent = false;
			return;
		}
		if (held != sent && ClientPlayNetworking.canSend(GroundStab.Brace.TYPE)) {
			sent = held;
			ClientPlayNetworking.send(new GroundStab.Brace(held));
		}
	}
}
