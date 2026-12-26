package com.jaymospowers.mixin;

import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Guard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With the shield module on, vanilla's 180-degree block may only have a blow that meets the shield's real face, or one with
 * no line to judge by, such as a blast ({@link Guard#vanillaMayBlock}). What went under or round the shield lands.
 */
@Mixin(LivingEntity.class)
abstract class ShieldVanillaBlockMixin {
	@Inject(method = "applyItemBlocking", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$realFaceOnly(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
		if (amount > 0.0F && FightModules.shieldsOn() && !Guard.vanillaMayBlock((LivingEntity) (Object) this, source)) {
			cir.setReturnValue(0.0F);
		}
	}
}
