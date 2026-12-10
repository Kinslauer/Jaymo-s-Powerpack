package com.jaymoskitchen.pw.core.finisher;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' Finishers in Kitchen's port: Vanilla+ has none of it. */
public final class Finishers {
	private Finishers() {}

	public static boolean incapacitated(LivingEntity body) { return false; }
	public static boolean questionPerk(Player player, String key) { return false; }
}
