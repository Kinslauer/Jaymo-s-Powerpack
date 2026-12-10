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

	/** {@link com.jaymoskitchen.pw.core.Dismember}'s bit for {@code part} (head, an arm or a leg), or 0. */
	public static int limb(BodyPart part) {
		return switch (part) {
			case HEAD -> com.jaymoskitchen.pw.core.Dismember.HEAD;
			case RIGHT_ARM -> com.jaymoskitchen.pw.core.Dismember.RIGHT_ARM;
			case LEFT_ARM -> com.jaymoskitchen.pw.core.Dismember.LEFT_ARM;
			case RIGHT_LEG, RIGHT_FOOT -> com.jaymoskitchen.pw.core.Dismember.RIGHT_LEG;
			case LEFT_LEG, LEFT_FOOT -> com.jaymoskitchen.pw.core.Dismember.LEFT_LEG;
			default -> 0;
		};
	}
}
