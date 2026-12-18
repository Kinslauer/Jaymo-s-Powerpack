package com.jaymospowers.power.chrono.mixin;

import com.jaymospowers.power.chrono.future.FutureWakeups;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Frostborn lab's cold-proof skin ({@link FutureWakeups}): powder snow and every freeze leave them be. */
@Mixin(LivingEntity.class)
abstract class FutureColdProofMixin {
	@Inject(method = "canFreeze", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$coldProof(CallbackInfoReturnable<Boolean> cir) {
		if (FutureWakeups.coldProof((LivingEntity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
