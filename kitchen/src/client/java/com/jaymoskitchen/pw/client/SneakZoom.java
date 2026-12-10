package com.jaymoskitchen.pw.client;

import net.minecraft.client.player.LocalPlayer;

/** Stand-in for Powers' Sneak + Alt zoom: Kitchen has no zoom of its own, so Alt is always the dodge's; a spyglass still counts as zoomed. */
public final class SneakZoom {
	private SneakZoom() {
	}

	public static boolean ownsAlt() {
		return false;
	}

	public static boolean zoomed(LocalPlayer player) {
		return player.isScoping();
	}
}
