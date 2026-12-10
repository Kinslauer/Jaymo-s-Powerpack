package com.jaymoskitchen.pw.power.wind;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' WindStaffSurge in Kitchen's port: Vanilla+ has none of it. */
public final class WindStaffSurge {
	private WindStaffSurge() {}

	public static boolean eligible(Player player) { return false; }
}
