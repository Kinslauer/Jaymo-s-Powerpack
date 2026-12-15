package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.client.combat.CombatModeClient;
import com.jaymoskitchen.pw.core.TailHold;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The local player's attack key while an animal hangs by its tail from their hand, or a live fish does ({@link TailHold}):
 * it neither swings, hits nor digs (taken before combat mode and the bash read it, and locked in {@code HeldInputMixin});
 * its press and its let-go go to the server ({@link TailHold.Press}), which makes a click a
 * shake and a hold the kill. Kitchen's copy of Powers' TailHoldClient, for Vanilla+.
 */
public final class TailHoldClient {
	/** The press the server was last told of. */
	private static boolean sentDown;

	private TailHoldClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(CombatModeClient.BEFORE_CLASH, TailHoldClient::tick);
	}

	/** Whether attack is this hold's just now: something hangs from the local player's hand. */
	public static boolean active(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		// (with Powers installed this is all Powers' own)
		return com.jaymoskitchen.freerun.KitchenFreerun.enabled() && player != null && player.isAlive() && TailHold.hanging(player) != null;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.gui.screen() != null || !active(minecraft)) {
			if (sentDown) {
				send(false);
			}
			return;
		}
		int clicks = 0;
		while (minecraft.options.keyAttack.consumeClick()) {
			clicks++;
		}
		boolean down = minecraft.options.keyAttack.isDown();
		if (clicks > 0 && !down && !sentDown) {
			// pressed and let go between two ticks: a click all the same
			send(true);
			send(false);
			return;
		}
		if (down != sentDown) {
			send(down);
		}
	}

	private static void send(boolean down) {
		sentDown = down;
		if (ClientPlayNetworking.canSend(TailHold.Press.TYPE)) {
			ClientPlayNetworking.send(new TailHold.Press(down));
		}
	}
}
