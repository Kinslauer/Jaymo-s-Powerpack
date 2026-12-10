package com.jaymoskitchen.pw.core.wounds;

import com.jaymoskitchen.ragdoll.LivingRagdolls;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** In place of Powers' trips: a slide tackle sweeps a player into Kitchen's ragdoll, and slows anything else a moment. */
public final class Tripped {
	private Tripped() {
	}

	public static boolean sweep(LivingEntity target, int ticks) {
		if (target instanceof ServerPlayer player) {
			LivingRagdolls.knock(player, 0.0, 0.2, 0.0);
			return true;
		}
		target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, ticks, 3));
		return true;
	}
}
