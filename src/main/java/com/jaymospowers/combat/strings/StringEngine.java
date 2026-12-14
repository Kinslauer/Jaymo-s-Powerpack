package com.jaymospowers.combat.strings;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Reason's own string engine (docs/Within-Strings-Plan.md): runs the string of blows in place of Combo Clash's. Being
 * built; for now it only keeps the short steps of the Footings stance ({@link Footings#step}).
 */
public final class StringEngine {
	/** Each player's step under way: the game time it ends. */
	private static final Map<UUID, Long> STEPPING = new HashMap<>();

	private StringEngine() {
	}

	/** Whether {@code player} is in a blow of the string or a step just now: no step starts. */
	public static boolean busy(ServerPlayer player) {
		Long until = STEPPING.get(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	/** {@code player} stepped to another footing: no blow starts for {@code ticks}. */
	static void stepped(ServerPlayer player, int ticks) {
		STEPPING.put(player.getUUID(), player.level().getGameTime() + ticks);
	}
}
