package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.GolemGear;
import com.jaymoskingdoms.GolemOrders;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A town golem's gear at work ({@link GolemGear}), and the orders of one a player built ({@link GolemOrders}). */
@Mixin(IronGolem.class)
abstract class GolemGearMixin {
	/** Its health as a blow comes in. */
	@Unique
	private float jaymoskingdoms$before;

	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$block(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		IronGolem self = (IronGolem)(Object)this;
		this.jaymoskingdoms$before = self.getHealth();
		if (GolemGear.block(self, source, amount)) {
			cir.setReturnValue(false);
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$plate(float amount, ServerLevel level, DamageSource source) {
		return GolemGear.taken((IronGolem)(Object)this, source, amount);
	}

	@Inject(method = "hurtServer", at = @At("RETURN"))
	private void jaymoskingdoms$pieces(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			GolemGear.hurt((IronGolem)(Object)this, level, this.jaymoskingdoms$before);
		}
	}

	@Inject(method = "getAttackDamage", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$strength(CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(GolemGear.strength((IronGolem)(Object)this, cir.getReturnValueF()));
	}

	@Inject(method = "doHurtTarget", at = @At("RETURN"))
	private void jaymoskingdoms$struck(ServerLevel level, Entity target, CallbackInfoReturnable<Boolean> cir) {
		GolemGear.struck((IronGolem)(Object)this, level, target, cir.getReturnValueZ());
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void jaymoskingdoms$gearTick(CallbackInfo ci) {
		IronGolem self = (IronGolem)(Object)this;
		GolemGear.tick(self);
		GolemOrders.tick(self);
	}
}
