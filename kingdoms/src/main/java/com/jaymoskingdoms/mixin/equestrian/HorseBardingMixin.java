package com.jaymoskingdoms.mixin.equestrian;

import com.jaymoskingdoms.equestrian.Barding;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Snow and knight's barding ({@link Barding}): snow's speed in snow, and the knight's cut to arrows and blasts. */
@Mixin(AbstractHorse.class)
abstract class HorseBardingMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$bardingFooting(CallbackInfo ci) {
		AbstractHorse self = (AbstractHorse)(Object)this;
		if (!self.level().isClientSide() && self.tickCount % Barding.CHECK_TICKS == 0) {
			Barding.tick(self);
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$knightBarding(float amount, @Local(argsOnly = true) DamageSource source) {
		return Barding.incoming((AbstractHorse)(Object)this, source, amount);
	}
}
