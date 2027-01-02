package com.jaymospowers.mixin;

import com.jaymospowers.core.ArmourEase;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The distance mobs notice a body at scales with the armour it wears (see {@link ArmourEase#noticed}). Each hook here passes its number on
 * to the next: one that set the answer and stopped would leave the others unheard.
 */
@Mixin(LivingEntity.class)
abstract class LightArmourQuietMixin {
	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double jaymospowers$armourNoise(double seen, ServerLevel level, Entity targeting) {
		return seen * ArmourEase.noticed((LivingEntity) (Object) this);
	}
}
