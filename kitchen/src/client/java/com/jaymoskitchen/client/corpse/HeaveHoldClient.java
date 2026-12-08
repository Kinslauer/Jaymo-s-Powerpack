package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * Andy (2026-12-04 picks): dragging a body, right-click held charges a heave, "the longer you hold, the further they go, up
 * to their weight's reach" (MinecraftUseMixin starts the hold and sends its repeats): this sends the let-go, and the server
 * heaves it by how long it was held. Sneaking, or no longer dragging, calls it off.
 */
public final class HeaveHoldClient {
	private static boolean holding;

	private HeaveHoldClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(HeaveHoldClient::tick);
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
		if (player == null || CorpseEntity.draggedBy(player) == null || player.isShiftKeyDown()) {
			holding = false;
			return;
		}
		if (!minecraft.options.keyUse.isDown()) {
			holding = false;
			ClientPlayNetworking.send(new Payloads.HeaveDragged(false));
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
		}
	}
}
