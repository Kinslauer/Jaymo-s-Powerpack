package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' flight check: in Kitchen only creative flight and an elytra fly. */
public final class FlightRoll {
	private FlightRoll() {
	}

	public static boolean flying(Player player) {
		return player.getAbilities().flying || player.isFallFlying();
	}

	public static boolean powerFlying(Player player) {
		return false;
	}
}
