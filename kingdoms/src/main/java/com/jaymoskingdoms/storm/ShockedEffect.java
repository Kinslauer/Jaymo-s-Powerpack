package com.jaymoskingdoms.storm;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Shocked: each stage (the amplifier plus one) makes lightning hurt more ({@link StormShock#bonus}). With Spell Engine it
 * is synced to everyone near, as Stormcaller had it. Ported from Stormcaller's ShockedEffect (MIT, Drehverschluss).
 */
public final class ShockedEffect extends MobEffect {
	ShockedEffect() {
		super(MobEffectCategory.HARMFUL, StormSpells.COLOR);
	}
}
