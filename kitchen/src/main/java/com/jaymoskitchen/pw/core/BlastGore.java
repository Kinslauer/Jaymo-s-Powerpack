package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' BlastGore in Kitchen's port: Vanilla+ has none of it. */
public final class BlastGore {
	private BlastGore() {}

	public static final double MAN_BULK = 0.6 * 0.6 * 1.8;
	public static double bulk(LivingEntity e) { return (double) e.getBbWidth() * e.getBbWidth() * e.getBbHeight(); }
}
