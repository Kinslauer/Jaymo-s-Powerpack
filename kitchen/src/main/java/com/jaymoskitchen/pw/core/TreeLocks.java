package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.player.Player;

/**
 * Stand-in for Powers' class-tree locks. Kitchen has no class trees: every move is open, and the freerun ranks rise
 * with practice instead ({@link com.jaymoskitchen.freerun.Practice}).
 */
public final class TreeLocks {
	public static final String SLIDE = "slide", UP_RUN = "up_run", LONG_JUMP = "long_jump", CHARGE_JUMP = "charge_jump",
		TRICK_JUMP = "trick_jump", SWIM_BURST = "swim_burst", BREACH = "breach", COYOTE_TIME = "coyote_time",
		ANGLER = "angler";

	private TreeLocks() {
	}

	public static boolean has(Player player, String lock) {
		return true;
	}

	public static boolean check(Player player, String lock) {
		return true;
	}

	public static void refuse(Player player, String lock) {
	}
}
