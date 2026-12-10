package com.jaymospowers.client;

import com.jaymospowers.core.wounds.TakenCare;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * The ] wheel's Pull out (Andy, 2026-12-08, his pick: "pick it, then hold or tap use"). Picked, use is the pull's for a few
 * seconds: hold it {@link #HOLD_TICKS} to draw what's stuck in you out, let go sooner to snap an arrow off
 * ({@code TakenCare.pullOwn} on the server). Neither the press nor its hold uses the item in hand or works a block.
 */
public final class PullOutClient {
	/** How long (ticks) after the pick use stays the pull's. */
	static final int ARM_TICKS = 100;
	/** How long (ticks) use is held for a whole pull. */
	static final int HOLD_TICKS = 12;

	private static int armed;
	private static int held;
	/** Use was already down as the pull was armed: it has to be let go first. */
	private static boolean latch;

	private PullOutClient() {
	}

	static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(PullOutClient::swallowClicks);
		ClientTickEvents.END_CLIENT_TICK.register(PullOutClient::tick);
	}

	/** The pick: use is the pull's for {@link #ARM_TICKS}. */
	static void arm() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !ClientPlayNetworking.canSend(TakenCare.Pull.TYPE)) {
			return;
		}
		armed = ARM_TICKS;
		held = 0;
		latch = minecraft.options.keyUse.isDown();
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.ready").withStyle(ChatFormatting.GRAY));
	}

	/** Use belongs to the pull now: no item use, no block worked. */
	public static boolean wantsUse() {
		return armed > 0;
	}

	private static void swallowClicks(Minecraft minecraft) {
		if (armed <= 0 || minecraft.player == null) {
			return;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// (the press is the pull's)
		}
	}

	private static void tick(Minecraft minecraft) {
		if (armed <= 0) {
			return;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || minecraft.gui.screen() != null && held == 0) {
			armed = player == null || !player.isAlive() ? 0 : armed - 1;
			held = 0;
			return;
		}
		boolean use = minecraft.options.keyUse.isDown();
		if (latch) {
			latch = use;
			armed--;
			return;
		}
		if (use) {
			if (++held >= HOLD_TICKS) {
				send(true);
			}
			return;
		}
		if (held > 0) {
			send(false);
			return;
		}
		armed--;
	}

	private static void send(boolean whole) {
		armed = 0;
		held = 0;
		ClientPlayNetworking.send(new TakenCare.Pull(whole));
	}
}
