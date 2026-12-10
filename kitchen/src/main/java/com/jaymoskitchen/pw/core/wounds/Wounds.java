package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' Wounds in Kitchen's port: Vanilla+ has none of it. */
public final class Wounds {
	private Wounds() {}

	public static @Nullable BodyPlan plan(LivingEntity entity) { return BodyPlan.of(entity); }
}
