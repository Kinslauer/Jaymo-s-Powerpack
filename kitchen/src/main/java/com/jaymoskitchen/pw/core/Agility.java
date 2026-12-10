package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.freerun.Practice;
import net.minecraft.world.entity.player.Player;

/**
 * In place of Kingdoms' Agility attribute: it grows with freerun practice ({@link Practice}), 4 points a level up to 100,
 * and quickens traversal the same way (100 points: 1.15 times as fast).
 */
public final class Agility {
	private Agility() {
	}

	public static int points(Player player) {
		return Math.min(100, Practice.level(player) * 4);
	}

	public static double factor(Player player) {
		return 1.0 + 0.15 * points(player) / 100.0;
	}
}
