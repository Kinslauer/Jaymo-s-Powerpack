package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * A corpse in your arms is thrown with sneak + right-click held and let go (MinecraftUseMixin starts the hold and sends
 * its repeats): this sends the let-go, and the server throws it by how long it was held. Letting go of sneak first calls
 * the throw off.
 */
public final class TossHoldClient {
	private static boolean holding;

	private TossHoldClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(TossHoldClient::tick);
	}

	public static void start() {
		holding = true;
	}

	public static boolean holding() {
		return holding;
	}

	private static void tick(Minecraft minecraft) {
		if (!holding) {
			return;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || CorpseEntity.carriedBy(player) == null || !player.isShiftKeyDown()) {
			holding = false;
			return;
		}
		if (!minecraft.options.keyUse.isDown()) {
			holding = false;
			ClientPlayNetworking.send(new Payloads.TossHold(false));
		}
	}
}
