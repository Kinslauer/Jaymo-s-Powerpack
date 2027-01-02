package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.stealth.Senses;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (0.7.111) Mob senses ({@link Senses#factor}): how far a hostile or neutral mob notices a player (its follow range times
 * this) follows the light, sneaking, standing still, where the mob looks, a hood and glowing. At the return, so vanilla's
 * invisibility and mob heads and Jaymo's Powers' Darktide veil have already had their say and this multiplies on top.
 * Every target goal asks {@code getVisibilityPercent} through {@code TargetingConditions}.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityVisibilityMixin {
	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double jaymoskingdoms$senses(double seen, ServerLevel level, Entity targeting) {
		double factor = Senses.factor((LivingEntity) (Object) this, level, targeting);
		if (factor != 1.0) {
			return seen * factor;
		}
		return seen;
	}
}
