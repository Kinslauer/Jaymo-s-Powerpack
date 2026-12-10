package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.FieryCombat;
import com.jaymoskitchen.pw.combat.Grounded;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fiery Combat's server tick for every living body, and its authoritative no-jump rule during a committed swing. */
@Mixin(LivingEntity.class)
abstract class FieryCombatLivingMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$fieryTick(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.level().isClientSide()) {
			FieryCombat.tick(self);
		}
	}

	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$fieryNoJump(CallbackInfo ci) {
		if (Grounded.active((LivingEntity) (Object) this)) {
			ci.cancel();
		}
	}
}
