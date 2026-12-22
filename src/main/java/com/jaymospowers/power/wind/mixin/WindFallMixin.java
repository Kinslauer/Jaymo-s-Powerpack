package com.jaymospowers.power.wind.mixin;

import com.jaymospowers.power.wind.WindFall;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (0.15.54) A Wind user's fall damage: none once mastered enough, else scaled by the landing speed (see WindFall). It passes
 * the number on instead of returning early, or the nanites' own softening (nanite LivingEntityMixin) never gets asked.
 */
@Mixin(LivingEntity.class)
abstract class WindFallMixin {
	@ModifyReturnValue(method = "calculateFallDamage", at = @At("RETURN"))
	private int jaymospowers$windFall(int damage) {
		return (Object)this instanceof ServerPlayer player ? WindFall.damage(player, damage) : damage;
	}
}
