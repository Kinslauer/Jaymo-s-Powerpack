package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' ascension: nobody ascends in Kitchen. */
public final class Fate {
	private Fate() {
	}

	public static boolean isAscended(Player player) {
		return false;
	}
}
