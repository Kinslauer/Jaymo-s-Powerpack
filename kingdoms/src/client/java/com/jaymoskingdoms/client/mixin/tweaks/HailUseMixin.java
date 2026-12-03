package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.AskHails;
import com.jaymoskingdoms.client.HailsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right click with the hail wheel up goes back ({@link HailsClient#back}): out of an open topic, the wheel back in place of
 * what you just said, or, on the topics, the wheel closed. Sneaking, or with no wheel up, the click is as it always was,
 * and so is the wheel's own plain right click spoke handed on here ({@link HailsClient#passing}). And a right click on
 * someone with a question waiting on you (and no wheel on them) opens the talk box on it ({@link AskHails#use}).
 */
@Mixin(Minecraft.class)
abstract class HailUseMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hail(CallbackInfo ci) {
		if (HailsClient.passing()) {
			return;
		}
		if (AskHails.use() || HailsClient.back()) {
			ci.cancel();
		}
	}
}
