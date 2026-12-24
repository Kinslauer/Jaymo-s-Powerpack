package com.jaymoskitchen.mixin;

import com.jaymoskitchen.climate.ColdHands;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Weak footing in the cold ({@link ColdHands#knockback}): a freezing player is knocked back further by a blow. */
@Mixin(LivingEntity.class)
abstract class ColdKnockbackMixin {
	@ModifyVariable(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double jaymoskitchen$coldFooting(double power) {
		return power * ColdHands.knockback((LivingEntity) (Object) this);
	}
}
