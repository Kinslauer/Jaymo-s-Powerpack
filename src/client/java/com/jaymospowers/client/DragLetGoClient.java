package com.jaymospowers.client;

import com.jaymospowers.core.Carry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * Andy (2026-12-04): "when dragging right click heaves them a bit infront of you", so letting go of someone you drag by the
 * shoulder without a heave is a tap of left click: they're laid down where they are ({@link Carry.DropDrag}). While you
 * drag someone, left click throws no blow ({@link #holdsAttack}, through {@link HeldInput#locksAttack}).
 */
public final class DragLetGoClient {
	private static boolean attackWasDown;

	private DragLetGoClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(DragLetGoClient::tick);
	}

	/** Whether {@code player} is dragging someone by the shoulder. */
	private static boolean dragging(LocalPlayer player) {
		Carry.Carrying carrying = player.getAttached(Carry.CARRYING);
		return carrying != null && carrying.hold() == Carry.DRAG;
	}

	/** Whether attack is the drag's just now (no blow, no held swing, no digging): dragging someone. */
	public static boolean holdsAttack(Minecraft minecraft) {
		return minecraft.player != null && dragging(minecraft.player);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		attackWasDown = down;
		if (player == null || !pressed || minecraft.gui.screen() != null || !dragging(player)) {
			return;
		}
		ClientPlayNetworking.send(new Carry.DropDrag());
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
	}
}
