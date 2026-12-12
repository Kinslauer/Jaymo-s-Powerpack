package com.jaymospowers.client;

import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A power's own wheel opened from the ] wheel's Utility ring (Andy, 2026-12-12: the toolbelt "should also be accessible from
 * the utility menu when you have the power. same for any power's wheels"). Those wheels pick on letting go of their own
 * key; opened from ], no key of theirs is down, so each asks {@link #claim} as it is made: when the ] wheel has just opened
 * it, it waits for a click instead, and a right click steps back out to the ] wheel ({@link #back}).
 */
public final class WheelMenu {
	/** How long after the ] wheel asks for a menu that menu may still claim it (ms): the next tick, or the server's answer for the soul menu. */
	private static final long CLAIM_MS = 1500L;

	private static @Nullable String pending;
	private static long pendingAt;

	private WheelMenu() {
	}

	/** The ] wheel is about to open its slot {@code id}'s menu. */
	static void opening(String id) {
		pending = id;
		pendingAt = Util.getMillis();
	}

	/**
	 * Called once by a wheel as it's made: the ] wheel slot's name if the ] wheel just opened it (the wheel then picks on a
	 * click, not on its key's release), else null (opened by its own key).
	 */
	public static @Nullable String claim() {
		String id = pending;
		pending = null;
		return id != null && Util.getMillis() - pendingAt <= CLAIM_MS ? id : null;
	}

	/** A right click in a wheel the ] wheel opened ({@code fromWheel}, from {@link #claim}): back to the ] wheel (true; close the wheel). */
	public static boolean back(@Nullable String fromWheel, MouseButtonEvent event) {
		return fromWheel != null && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT
			&& ActionWheelScreen.stepBack(fromWheel);
	}
}
