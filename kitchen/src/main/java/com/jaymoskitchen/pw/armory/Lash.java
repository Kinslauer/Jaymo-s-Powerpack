package com.jaymoskitchen.pw.armory;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Stand-in for Powers' Lash in Kitchen's port: Vanilla+ has none of it. */
public final class Lash {
	private Lash() {}

	public static boolean isFlail(Item item) { return false; }
	public static boolean isWhip(ItemStack stack) { return false; }
}
