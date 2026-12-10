package com.jaymoskitchen.pw.client;

import net.minecraft.client.player.LocalPlayer;

/** Stand-in for Powers' prone haul (dragging yourself up onto a ledge flat): not in Kitchen. */
public final class ProneHaulClient {
	private ProneHaulClient() {
	}

	public static boolean active() {
		return false;
	}

	public static void travel(LocalPlayer player) {
	}
}
