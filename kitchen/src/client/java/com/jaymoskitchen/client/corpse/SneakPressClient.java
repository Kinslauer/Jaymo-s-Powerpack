package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Vanilla+ (no Jaymo's Powers body menu), Andy 2026-12-12: "a shift right click while dragging or lifting should open the
 * inventory too", with his pick "Tap opens, hold places". Sneak + right-click on a body you drag or carry waits to see
 * whether it's a tap or a hold (MinecraftUseMixin starts it): a tap lets go of it and opens its inventory (the server's
 * {@code CorpseEntity#doubleTapped}); a hold sets a dragged one down where you look, or starts the throw of a carried one
 * ({@link TossHoldClient}), as before.
 */
public final class SneakPressClient {
	/** How long sneak + right-click has to be held to be a hold (ticks). */
	public static final int HOLD_TICKS = 8;
	private static int body = -1, at, ticks;
	private static boolean carried, swallow;

	private SneakPressClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SneakPressClient::tick);
	}

	/** A sneak + right-click pressed on {@code held}, which the player drags or (when {@code carried}) carries. */
	public static void start(Entity held, boolean carried) {
		body = held.getId();
		SneakPressClient.carried = carried;
		at = ticks;
		swallow = true;
	}

	/** Whether the rest of the press should do nothing (it's being timed, or it already did its job). */
	public static boolean swallowing() {
		return swallow;
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		if (!swallow) {
			return;
		}
		boolean down = minecraft.options.keyUse.isDown();
		if (body < 0) {
			// the press did its job: the rest of it does nothing until it's let go
			swallow = down;
			return;
		}
		LocalPlayer player = minecraft.player;
		Entity held = player == null ? null : carried ? CorpseEntity.carriedBy(player) : CorpseEntity.draggedBy(player);
		if (held == null || held.getId() != body) {
			body = -1;
			swallow = down;
			return;
		}
		if (!down) {
			// a tap: let go of it and search it
			body = -1;
			swallow = false;
			if (ClientPlayNetworking.canSend(Payloads.TapBody.TYPE)) {
				ClientPlayNetworking.send(new Payloads.TapBody(held.getId(), true));
				player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			}
			return;
		}
		if (ticks - at < HOLD_TICKS || !player.isShiftKeyDown()) {
			if (!player.isShiftKeyDown()) {
				body = -1;
			}
			return;
		}
		body = -1;
		if (carried) {
			// a hold: the throw winds up from here, and goes when it's let go (TossHoldClient)
			swallow = false;
			ClientPlayNetworking.send(new Payloads.TossHold(true));
			TossHoldClient.start();
		} else {
			// a hold: set it down where you look, or where it lies at the air (the server says if it's too heavy)
			Vec3 spot = spot(minecraft.hitResult);
			ClientPlayNetworking.send(spot != null ? Payloads.DropCarried.at(spot) : new Payloads.DropCarried(false));
			player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		}
	}

	/** The same spot MinecraftUseMixin sets a body down on: on the block's top, or just off the side clicked. */
	private static Vec3 spot(HitResult hit) {
		if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		net.minecraft.core.Direction face = block.getDirection();
		return block.getLocation().add(face.getStepX() * 0.35, face == net.minecraft.core.Direction.UP ? 0.05 : face.getStepY() * 0.35, face.getStepZ() * 0.35);
	}
}
