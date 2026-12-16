package com.jaymoskingdoms.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/**
 * Whether the player means to run (Andy, 2026-12-16: the Wheel pick key takes Left Ctrl, and the moves that read the
 * sprint key "work while you're running instead of needing the key"). True while the sprint key is held (wherever it's
 * bound, toggle sprint too), while the player is sprinting, or while W is held after a double tap, which is how you
 * run on a mount or in flight, where the game itself doesn't sprint you. Jaymo's Kingdoms's moves that once read the sprint key
 * read this instead.
 */
public final class Running {
	/** Two presses of W this close (ticks) are a double tap, as the game's own sprint counts them. */
	static final int DOUBLE_TAP_TICKS = 7;

	private static boolean forwardWas, doubleTapped;
	private static int sincePress = Integer.MAX_VALUE;

	private Running() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(Running::tick);
	}

	private static void tick(Minecraft minecraft) {
		boolean forward = minecraft.player != null && minecraft.gui.screen() == null && minecraft.options.keyUp.isDown();
		if (sincePress < Integer.MAX_VALUE) {
			sincePress++;
		}
		if (forward && !forwardWas) {
			doubleTapped = sincePress <= DOUBLE_TAP_TICKS;
			sincePress = 0;
		} else if (!forward) {
			doubleTapped = false;
		}
		forwardWas = forward;
	}

	/** Whether the player is running, or means to: see the class's note. */
	public static boolean held(Minecraft minecraft) {
		return minecraft.options.keySprint.isDown() || doubleTapped || minecraft.player != null && minecraft.player.isSprinting();
	}
}
