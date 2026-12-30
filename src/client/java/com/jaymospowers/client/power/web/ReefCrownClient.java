package com.jaymospowers.client.power.web;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.web.ReefCrown;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbioteWings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;

/**
 * The wings of whoever has the Reef King's place ({@link ReefCrown}): Jump again as you fall spreads them, and with Sneak held folds
 * them; out, they're flown as a symbiote's are ({@link WebSymbioteWingsClient}).
 */
final class ReefCrownClient {
	/** Falling this fast (blocks a tick), a press of Jump spreads them. */
	private static final double FALLING = -0.12;

	private static boolean held;

	private ReefCrownClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.isPaused()) {
				return;
			}
			boolean jump = player.input.keyPresses.jump(), pressed = jump && !held;
			held = jump;
			if (!ReefCrown.has(player) || !player.isAlive() || player.isSpectator() || player.isPassenger()) {
				return;
			}
			boolean out = WebSymbioteWings.out(player);
			if (pressed && out && player.input.keyPresses.shift()) {
				ClientPlayNetworking.send(new ReefCrown.Wings(false));
				return;
			}
			if (pressed && !out && !player.onGround() && !player.isInWater() && !player.isInLava() && !player.onClimbable() && !player.getAbilities().flying && !player.isFallFlying()
				&& player.getDeltaMovement().y < FALLING && !KingdomsCompat.flying(player)) {
				ClientPlayNetworking.send(new ReefCrown.Wings(true));
				return;
			}
			// (with the Web power the swing's own tick flies them)
			if (out && !Powers.has(player, WebPower.INSTANCE) && WebSymbioteWingsClient.flying(player)) {
				WebSymbioteWingsClient.tick(player);
			}
		});
	}
}
