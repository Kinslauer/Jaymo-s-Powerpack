package com.jaymospowers.client;

import com.jaymospowers.mortal.gravitas.Pursuit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/** Attack, while someone this Solmeri sent flying is still in the air and out of arm's reach: after them ({@link Pursuit}), and no swing. */
public final class PursuitClient {
	private PursuitClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, PursuitClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		Integer id = player == null || minecraft.gui.screen() != null ? null : player.getAttached(Pursuit.QUARRY);
		if (id == null) {
			return;
		}
		Entity quarry = player.level().getEntity(id);
		if (quarry == null || quarry.onGround() || quarry.distanceTo(player) < Pursuit.NEAR || quarry.distanceTo(player) > Pursuit.FAR
			|| !ClientPlayNetworking.canSend(Pursuit.Go.TYPE)) {
			return;
		}
		boolean pressed = false;
		while (minecraft.options.keyAttack.consumeClick()) {
			pressed = true;
		}
		if (pressed) {
			ClientPlayNetworking.send(new Pursuit.Go());
		}
	}
}
