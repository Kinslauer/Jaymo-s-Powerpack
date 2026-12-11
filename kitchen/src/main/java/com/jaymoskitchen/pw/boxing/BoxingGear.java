package com.jaymoskitchen.pw.boxing;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Stand-in for Powers' BoxingGear in Kitchen's port: Vanilla+ has none of it. */
public final class BoxingGear {
	private BoxingGear() {}

	public static float blockShare(Item item, float otherwise) { return otherwise; }
	public static boolean isGear(ItemStack stack) { return false; }
	/** No boxing gear here: -1 (not gear) for everything, as Powers' answers for anything but its wraps and cestus. */
	public static int wornIndex(ItemStack stack) { return -1; }
}
