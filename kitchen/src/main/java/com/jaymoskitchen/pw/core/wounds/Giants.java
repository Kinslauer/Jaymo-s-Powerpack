package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' giants: a body this big can't be tripped (wider than 1.4 or taller than 2.6 blocks). */
public final class Giants {
	private Giants() {
	}

	public static boolean giant(LivingEntity entity) {
		return entity.getBbWidth() > 1.4F || entity.getBbHeight() > 2.6F;
	}
}
