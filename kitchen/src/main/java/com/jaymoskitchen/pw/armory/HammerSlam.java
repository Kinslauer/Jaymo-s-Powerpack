package com.jaymoskitchen.pw.armory;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/** Stand-in for Powers' HammerSlam in Kitchen's port: Vanilla+ has none of it. */
public final class HammerSlam {
	private HammerSlam() {}

	public static boolean charging(LivingEntity entity) { return false; }
	public static boolean isWarhammer(Item item) { return false; }
}
