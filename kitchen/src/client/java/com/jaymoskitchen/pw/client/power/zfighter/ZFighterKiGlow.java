package com.jaymoskitchen.pw.client.power.zfighter;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' ZFighterKiGlow in Kitchen's port: Vanilla+ has none of it. */
public final class ZFighterKiGlow {
	private ZFighterKiGlow() {}

	public static int color(Player player, int form) { return 0; }
}
