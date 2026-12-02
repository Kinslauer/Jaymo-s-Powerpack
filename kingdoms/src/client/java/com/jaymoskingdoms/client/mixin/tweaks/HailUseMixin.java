package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.AskHails;
import com.jaymoskingdoms.client.HailsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right click with the social lock on someone and something picked to say (greet, compliment, antagonize...): it's said
 * ({@link HailsClient#use}), ahead of anything else the click would do. With the plain right click picked, or sneaking, the
 * click is as it always was. And a right click on someone with a question waiting on you (and no wheel on them) opens the
 * talk box on it ({@link AskHails#use}).
 */
@Mixin(Minecraft.class)
abstract class HailUseMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hail(CallbackInfo ci) {
		if (AskHails.use() || HailsClient.use()) {
			ci.cancel();
		}
	}
}
