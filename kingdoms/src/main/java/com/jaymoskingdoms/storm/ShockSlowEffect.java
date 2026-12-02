package com.jaymoskingdoms.storm;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The short slow a shock puts on what it can't stun (a great foe, a player): {@link #SLOW} off their speed while it lasts.
 * Hidden (no icon, no swirl). Ported from Stormcaller's ShockSlowEffect (MIT, Drehverschluss); the amount is a constant
 * here instead of a config value.
 */
public final class ShockSlowEffect extends MobEffect {
	/** The share of speed taken. */
	static final double SLOW = 0.5;

	ShockSlowEffect() {
		super(MobEffectCategory.HARMFUL, StormSpells.COLOR);
		addAttributeModifier(Attributes.MOVEMENT_SPEED, StormSpells.id("shock_slow"), -SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}
}
