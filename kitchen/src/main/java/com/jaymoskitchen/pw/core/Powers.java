package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.api.Power;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' power lookup: in Kitchen nobody has a power. */
public final class Powers {
	private Powers() {
	}

	public static @Nullable Power of(Player player) {
		return null;
	}

	public static boolean has(Player player, @Nullable Power power) {
		return false;
	}

	public static boolean paused(net.minecraft.server.level.ServerPlayer player) {
		return false;
	}
}
