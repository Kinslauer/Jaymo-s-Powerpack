package com.jaymospowers.client.mixin;

import com.jaymospowers.client.HandsOff;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a scene or someone else has the hands ({@link HandsOff}): no swing, no digging, nothing used, eaten or placed, even
 * by a key the scene keeps live (a beam clash's timing press) or a blow sent from code. Ahead of the default priority so
 * Better Combat doesn't take the click first, as with {@code HeldInputMixin}.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HandsOffActionsMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handsOffAttack(CallbackInfoReturnable<Boolean> cir) {
		if (HandsOff.off()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handsOffHold(boolean down, CallbackInfo ci) {
		if (HandsOff.off()) {
			Minecraft minecraft = (Minecraft)(Object)this;
			if (minecraft.gameMode != null && minecraft.gameMode.isDestroying()) {
				minecraft.gameMode.stopDestroyBlock();
			}
			ci.cancel();
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handsOffUse(CallbackInfo ci) {
		if (HandsOff.off()) {
			ci.cancel();
		}
	}
}
