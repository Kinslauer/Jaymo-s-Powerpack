package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' BladeBlood in Kitchen's port: Vanilla+ has none of it. */
public final class BladeBlood {
	private BladeBlood() {}

	public static boolean bleeds(LivingEntity target) { return false; }
}
