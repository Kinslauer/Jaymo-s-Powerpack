package com.jaymospowers.mixin;

import com.jaymospowers.fight.AirFight;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Reduces incoming knockback during Cleave's aerial slashes ({@link AirFight#knockbackScale}). */
@Mixin(LivingEntity.class)
abstract class AirFightKnockbackMixin {
	@ModifyVariable(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double jaymospowers$airFightKnockback(double power) {
		return power * AirFight.knockbackScale((LivingEntity) (Object) this);
	}
}
