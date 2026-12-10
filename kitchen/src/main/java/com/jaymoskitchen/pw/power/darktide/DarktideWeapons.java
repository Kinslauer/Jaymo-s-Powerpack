package com.jaymoskitchen.pw.power.darktide;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Stand-in for Powers' DarktideWeapons in Kitchen's port: Vanilla+ has none of it. */
public final class DarktideWeapons {
	private DarktideWeapons() {}

	public static boolean canGuard(Player player) { return false; }
	public static boolean isKatana(ItemStack stack) { return false; }
}
