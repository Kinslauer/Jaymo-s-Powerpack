package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.Entity;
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

	/** Off their feet: lying in Kitchen's ragdoll (a player's or a mob's). */
	public static boolean tripped(Entity entity) {
		return LivingRagdolls.isLimp(entity) || com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(entity);
	}

	/** Knocked off their feet, into Kitchen's ragdoll; true if they went down. */
	public static boolean knockDown(LivingEntity target, int ticks) {
		if (target instanceof ServerPlayer player) {
			if (!player.isAlive() || player.isSpectator() || LivingRagdolls.vetoed(player)) {
				return false;
			}
			// (their own client lets them go limp, so they aren't yet: asking if they are said no, and they were staggered too)
			LivingRagdolls.knock(player, 0.0, 0.2, 0.0);
			return true;
		}
		return target instanceof net.minecraft.world.entity.Mob mob && com.jaymoskitchen.ragdoll.MobRagdolls.knockedBack(mob, 0.0, 0.2, 0.0);
	}

	/** Kitchen's ragdoll lets go by itself. */
	public static void clear(LivingEntity entity) {
	}
}
