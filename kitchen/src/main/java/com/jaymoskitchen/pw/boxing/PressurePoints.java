package com.jaymoskitchen.pw.boxing;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' PressurePoints in Kitchen's port: Vanilla+ has none of it. */
public final class PressurePoints {
	private PressurePoints() {}

	public static float exposed(LivingEntity victim, float damage) { return damage; }
}
