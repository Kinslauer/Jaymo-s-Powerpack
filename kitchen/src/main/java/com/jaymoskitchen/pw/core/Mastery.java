package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' power mastery: none in Kitchen. */
public final class Mastery {
	private Mastery() {
	}

	public static int unlocked(Player player) {
		return 0;
	}
}
