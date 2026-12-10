package com.jaymoskitchen.pw.core.trials;

import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Kitchen stand-in: there are no power trials in Kitchen, so nothing is counted. */
public final class PowerTrials {
	private PowerTrials() {
	}

	public static void count(@Nullable Player player, String trial, int amount) {
	}
}
