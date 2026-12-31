package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.world.hunters.MutationGifts;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A necrotic body is counted among the dead: undead mobs let it be unless it hurt them lately ({@link MutationGifts#ignores}). */
@Mixin(Mob.class)
abstract class MutationMobMixin {
	@Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$deadLetBe(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
		if (MutationGifts.ignores((Mob) (Object) this, target)) {
			cir.setReturnValue(false);
		}
	}
}
