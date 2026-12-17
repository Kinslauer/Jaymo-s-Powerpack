package com.jaymoskitchen.pw.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Andy (2026-12-17): "the left click fires swing often when unintended can you stop it from firing within cutscenes and
 * when you dont have direct control?" Vanilla+'s one scene is the execution camera ({@link
 * com.jaymoskitchen.pw.client.finisher.ExecutionCamera}): while it has the view, attack and use read as up and their
 * presses are spent ({@code mixin.HandsOffKeysMixin}), and nothing swings, digs, uses, eats or places
 * ({@code mixin.HandsOffActionsMixin}). When it ends, a button still held stays dead until it's let go, and (his note:
 * "and for a few seconds after so buffered clicks are swallowed") every click is swallowed for {@link #GRACE_MS} more.
 * Jaymo's Powers has the same for its own scenes; with it loaded this one is off, as the rest of this package.
 */
public final class HandsOff {
	/** How long clicks stay swallowed after the camera lets go (ms, wall clock). */
	public static final long GRACE_MS = 2000L;

	private static boolean on, latched, peeking;
	private static long graceUntil;

	private HandsOff() {
	}

	public static void register() {
		// once a tick, ahead of the keys' handling (the keys are read many times a tick; this is read once)
		ClientTickEvents.START_CLIENT_TICK.register(HandsOff::tick);
	}

	private static void tick(Minecraft minecraft) {
		boolean now = minecraft.player != null && com.jaymoskitchen.pw.client.finisher.ExecutionCamera.running();
		if (on && !now) {
			graceUntil = System.currentTimeMillis() + GRACE_MS;
			latched = true;
		}
		on = now;
	}

	/** Whether the camera has the hands just now, or has only just let them go. */
	public static boolean off() {
		if (peeking) {
			return false;
		}
		if (on) {
			return true;
		}
		if (latched) {
			Minecraft minecraft = Minecraft.getInstance();
			if (raw(minecraft.options.keyAttack) || raw(minecraft.options.keyUse)) {
				return true;
			}
			latched = false;
		}
		return System.currentTimeMillis() < graceUntil;
	}

	/** {@code key} as it really is. */
	public static boolean raw(KeyMapping key) {
		boolean before = peeking;
		peeking = true;
		try {
			return key.isDown();
		} finally {
			peeking = before;
		}
	}
}
