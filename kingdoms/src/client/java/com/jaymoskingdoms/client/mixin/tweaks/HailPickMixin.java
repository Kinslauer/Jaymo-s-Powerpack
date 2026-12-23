package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.HailsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Left click with the hail wheel up picks its lit spoke ({@link HailsClient#pick}): a topic, Back, words to say, an answer,
 * or the plain right click. Holding it then neither swings nor digs. With no wheel up, or sneaking, the click is as it
 * always was. Ahead of the default priority so Better Combat doesn't take the click first. The click is first read in
 * {@link HailsClient#PICK_PHASE}, before Jaymo's Powers' own left clicks (which would put combat mode on and swing); a
 * click taken there is held here ({@link HailsClient#pickHeld}), so it's picked once.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HailPickMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hailPick(CallbackInfoReturnable<Boolean> cir) {
		if (HailsClient.pick()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hailPickHeld(boolean down, CallbackInfo ci) {
		if (HailsClient.pickHeld()) {
			ci.cancel();
		}
	}
}
