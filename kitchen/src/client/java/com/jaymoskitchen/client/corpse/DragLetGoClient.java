package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * Andy (2026-12-04): "when dragging right click heaves them a bit infront of you", so letting go of a body you drag without
 * a heave is a tap of left click: it's laid down where it is. While you drag one, left click throws no blow
 * ({@code DragLetGoAttackMixin}).
 */
public final class DragLetGoClient {
	private static boolean attackWasDown;

	private DragLetGoClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(DragLetGoClient::tick);
	}

	/** Whether attack is the drag's just now (no blow, no held swing): dragging a body. */
	public static boolean holdsAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && CorpseEntity.draggedBy(player) != null;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		attackWasDown = down;
		if (player == null || !pressed || minecraft.gui.screen() != null || CorpseEntity.draggedBy(player) == null) {
			return;
		}
		// dragging: a press of left click lets go of it where it lies
		ClientPlayNetworking.send(new Payloads.DropCarried(false));
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
	}
}
