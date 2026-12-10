package com.jaymoskitchen.pw.power.web;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' symbiote suit (only its pose lengths are read here): nobody wears one in Kitchen. */
public final class WebSymbiote {
	public static final int SPIKE_POSE_TICKS = 20, ROAR_TICKS = 40;

	private WebSymbiote() {
	}

	public static boolean suitShown(Player player) {
		return false;
	}

	public static boolean crawlTendrils(Player player) {
		return false;
	}
}
