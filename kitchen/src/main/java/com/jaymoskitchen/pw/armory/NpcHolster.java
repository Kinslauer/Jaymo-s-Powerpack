package com.jaymoskitchen.pw.armory;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' NpcHolster in Kitchen's port: Vanilla+ has none of it. */
public final class NpcHolster {
	private NpcHolster() {}

	public static boolean sheathed(LivingEntity body) { return false; }
}
