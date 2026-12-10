package com.jaymoskitchen.pw.combat;

import net.minecraft.world.item.ItemStack;

/** Stand-in for Powers' ShieldCraft in Kitchen's port: Vanilla+ has none of it. */
public final class ShieldCraft {
	private ShieldCraft() {}

	public static boolean isShield(ItemStack stack) { return false; }
}
