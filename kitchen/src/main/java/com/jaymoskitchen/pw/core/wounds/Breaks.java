package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.player.Player;

/**
 * In place of Powers' broken bones (Andy's Vanilla+ pick, 2026-12-10: "No climbing below 3 hearts instead"): legs and
 * arms always work, but nobody can climb, cling, hang from a bar or grab a ledge on less than 3 hearts.
 */
public final class Breaks {
	/** Health (half hearts) a player needs to climb. */
	public static final float CLIMB_HEALTH = 6.0F;

	private Breaks() {
	}

	public static boolean legsUsable(Player player) {
		return true;
	}

	public static boolean armsUsable(Player player) {
		return true;
	}

	public static boolean gripUsable(Player player) {
		return player.getHealth() >= CLIMB_HEALTH || player.isCreative();
	}
}
