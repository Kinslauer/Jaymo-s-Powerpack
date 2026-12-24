package com.jaymospowers.tinkering.mixin;

import com.jaymospowers.tinkering.StarMetals;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What worn star metals take off a blow ({@link StarMetals#taken}), after armour and magic have had their share. */
@Mixin(LivingEntity.class)
abstract class StarMetalArmourMixin {
	@Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$starMetals(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(StarMetals.taken((LivingEntity) (Object) this, source, cir.getReturnValueF()));
	}
}
