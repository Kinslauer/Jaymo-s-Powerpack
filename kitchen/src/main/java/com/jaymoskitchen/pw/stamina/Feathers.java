package com.jaymoskitchen.pw.stamina;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' stamina feathers: Kitchen has none, so every move can be paid for (hunger costs still apply). */
public final class Feathers {
	private Feathers() {
	}

	public static boolean canSpend(Player player, int feathers) {
		return true;
	}

	public static boolean spend(Player player, int feathers) {
		return true;
	}

	/** No stamina on Vanilla+ (Andy's pick): nothing to pay back, and no recovery pause after a move. */
	public static void refund(net.minecraft.server.level.ServerPlayer player, int amount) {
	}

	public static void act(net.minecraft.server.level.ServerPlayer player, int ticks) {
	}
}
