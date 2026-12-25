package com.jaymoskingdoms.primal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/** What a kiwano gives you (Primal's): whoever strikes you with their own hand, or what's in it, is pricked for it. */
final class Thorned extends MobEffect {
	private static final int COLOUR = 0xE08A1E;
	/** What it does to them, and what each further level adds. */
	static final float PRICK = 2.0F;

	Thorned() {
		super(MobEffectCategory.BENEFICIAL, COLOUR);
	}

	@Override
	public void onMobHurt(ServerLevel level, LivingEntity mob, int amplifier, DamageSource source, float amount) {
		// (their own thorns prick nobody back, or two of them would go on for ever)
		if (source.getDirectEntity() instanceof LivingEntity by && by != mob && by == source.getEntity() && !source.is(net.minecraft.world.damagesource.DamageTypes.THORNS)) {
			by.hurtServer(level, level.damageSources().thorns(mob), PRICK * (amplifier + 1));
		}
	}
}
