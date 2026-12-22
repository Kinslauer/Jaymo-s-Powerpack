package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.wild.NaniteCold;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nanites frozen through can't move or think (see wild.NaniteCold). */
@Mixin(LivingEntity.class)
public abstract class NaniteColdMixin {
	@Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
	private void nanotech$frozenStiff(final CallbackInfoReturnable<Boolean> cir) {
		if (NaniteCold.frozen((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
