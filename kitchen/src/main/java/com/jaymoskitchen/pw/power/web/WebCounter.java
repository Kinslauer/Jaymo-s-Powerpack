package com.jaymoskitchen.pw.power.web;

import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' WebCounter in Kitchen's port: Vanilla+ has none of it. */
public final class WebCounter {
	private WebCounter() {}

	public static boolean ready(@Nullable Player player) { return false; }
}
