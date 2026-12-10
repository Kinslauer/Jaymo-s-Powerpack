package com.jaymoskitchen.pw.power.web;

import net.minecraft.server.level.ServerPlayer;

/** Stand-in: the web's cling stamina (no web slingers in Kitchen). */
public final class WebStamina {
	private WebStamina() {
	}

	public static boolean canCling(ServerPlayer player) {
		return true;
	}

	public static boolean cling(ServerPlayer player) {
		return true;
	}
}
