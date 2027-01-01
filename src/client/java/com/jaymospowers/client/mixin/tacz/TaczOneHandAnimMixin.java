package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With a player animation mod in, TaCZ poses every player's gun with its rifle animation and never asks for the display's own
 * hold, so a pistol came up in both hands. One held our way ({@link TaczOneHand#ours}) is posed by our hold instead.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat", remap = false)
abstract class TaczOneHandAnimMixin {
	@Inject(method = "hasPlayerAnimator3rd", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private static void jaymospowers$ourHold(LivingEntity entity, @Coerce Object display, CallbackInfoReturnable<Boolean> cir) {
		if (TaczOneHand.ours(entity, display)) {
			cir.setReturnValue(false);
		}
	}
}
