package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.stealth.BodyThuds;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A body coming down (the game reckons the fall as anything lands): one down or dead thuds for those near to hear ({@link BodyThuds#fell}). */
@Mixin(LivingEntity.class)
abstract class BodyThudMixin {
	@Inject(method = "causeFallDamage", at = @At("HEAD"))
	private void jaymoskingdoms$thud(double fallDistance, float damageModifier, DamageSource source, CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.level().isClientSide()) {
			BodyThuds.fell(self, fallDistance);
		}
	}
}
