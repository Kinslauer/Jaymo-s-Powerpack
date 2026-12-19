package com.jaymospowers.core;

import java.util.List;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Keeping a boss bar's viewers true for bars that are shown to whoever is near in one level. */
public final class BossBars {
	private BossBars() {
	}

	/**
	 * Takes off {@code bar} anyone no longer in {@code level}: one who died (respawning makes a new player, and the old one
	 * would keep the bar) or went to another dimension. Call before the loop that adds those near.
	 */
	public static void prune(ServerBossEvent bar, ServerLevel level) {
		for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
			if (player.isRemoved() || player.level() != level) {
				bar.removePlayer(player);
			}
		}
	}
}
