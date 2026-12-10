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
	/**
	 * The scroll wheel while dragging a body (not sneaking: sneak and scroll is the ledge grab's) pushes it out in front of
	 * you or brings it back (Ragdoll Deaths' hold distance, see CorpseEntity#scrollHold), instead of changing the hotbar slot.
	 */
	public static boolean scrollHold(double amount) {
		Minecraft minecraft = Minecraft.getInstance();
		net.minecraft.client.player.LocalPlayer player = minecraft.player;
		if (player == null || amount == 0.0 || player.isShiftKeyDown() || minecraft.gui.screen() != null
			|| CorpseEntity.draggedBy(player) == null) {
			return false;
		}
		ClientPlayNetworking.send(new Payloads.HoldScroll(amount > 0 ? 1 : -1));
		return true;
	}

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
