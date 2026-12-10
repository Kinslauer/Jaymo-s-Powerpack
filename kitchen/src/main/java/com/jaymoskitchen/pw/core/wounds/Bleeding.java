package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' Bleeding in Kitchen's port: Vanilla+ has none of it. */
public final class Bleeding {
	private Bleeding() {}

	public static final ResourceKey<DamageType> BLEEDING_DAMAGE = null;
	public static void open(LivingEntity entity, BodyPart part, boolean dirty) {}
}
