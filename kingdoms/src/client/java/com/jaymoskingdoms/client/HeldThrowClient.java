package com.jaymoskingdoms.client;

import com.jaymoskingdoms.night.vampires.BloodGrab;
import com.jaymoskingdoms.SizeArts;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Right click throws whatever a key put in your hand (Andy: "this should get the right click to throw, but stay as a key
 * to activate"): a vampire's prey held by the throat (Feed grabs, {@link BloodGrab}) and a big Druid's creature in hand
 * (the size key's hold grabs, {@link SizeArts}). While either is held, right click does nothing else.
 */
public final class HeldThrowClient {
	private HeldThrowClient() {
	}

	static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(HeldThrowClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null) {
			return;
		}
		boolean throat = player.hasAttached(BloodGrab.GRABBING);
		Integer sized = player.getAttached(SizeArts.HOLDING);
		Entity inHand = sized == null ? null : player.level().getEntity(sized);
		boolean big = inHand != null && inHand.getVehicle() == player;
		if (!throat && !big) {
			return;
		}
		boolean pressed = false;
		while (minecraft.options.keyUse.consumeClick()) {
			pressed = true;
		}
		minecraft.options.keyUse.setDown(false);
		if (!pressed) {
			return;
		}
		if (throat) {
			ClientPlayNetworking.send(new BloodGrab.Release());
		} else {
			ClientPlayNetworking.send(new SizeArts.Hurl());
		}
	}
}
