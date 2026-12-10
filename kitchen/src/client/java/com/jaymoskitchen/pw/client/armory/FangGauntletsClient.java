package com.jaymoskitchen.pw.client.armory;

import net.minecraft.world.item.ItemStack;

/** Stand-in for Powers' FangGauntletsClient in Kitchen's port: Vanilla+ has none of it. */
public final class FangGauntletsClient {
	private FangGauntletsClient() {}

	public static boolean isGauntlets(ItemStack stack) { return false; }
}
