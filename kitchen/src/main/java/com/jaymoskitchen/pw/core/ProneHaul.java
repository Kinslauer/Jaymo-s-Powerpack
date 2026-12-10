package com.jaymoskitchen.pw.core;

import net.minecraft.server.level.ServerPlayer;

/** Stand-in for Powers' prone haul (a crawler pulling up a block): not in Kitchen. */
public final class ProneHaul {
	private ProneHaul() {
	}

	public static boolean relaxesMovement(ServerPlayer player) {
		return false;
	}
}
