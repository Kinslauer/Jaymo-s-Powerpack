package com.jaymoskitchen.pw.gear.shield;

import net.minecraft.server.level.ServerPlayer;

/** Stand-in for Powers' ShieldMoves in Kitchen's port: Vanilla+ has none of it. */
public final class ShieldMoves {
	private ShieldMoves() {}

	public static void hurl(ServerPlayer player, float charge) {}
	public static boolean shieldUp(ServerPlayer player) { return false; }
}
