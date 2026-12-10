package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.HitWeightClient;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every hit the server tells this client about, felt here (HitWeightClient): the flash, the light hold, the hurt side, the music. */
@Mixin(LivingEntity.class)
abstract class HitWeightDamageEventMixin {
	@Inject(method = "handleDamageEvent", at = @At("HEAD"))
	private void jaymoskitchen$struck(DamageSource source, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.level().isClientSide()) {
			HitWeightClient.struck(self, source);
		}
	}
}
