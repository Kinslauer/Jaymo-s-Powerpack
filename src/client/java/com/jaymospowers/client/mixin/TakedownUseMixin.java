package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.FinisherClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sneak + use behind one you could take down unseen is the stealth takedown's ({@link FinisherClient#takedownUse}): the
 * click never reaches them as a use (no pickpocketing, no item used), and asks for the takedown only while the prompt
 * shows it.
 */
@Mixin(Minecraft.class)
abstract class TakedownUseMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$takedownUse(CallbackInfo ci) {
		if (FinisherClient.takedownUse((Minecraft) (Object) this)) {
			ci.cancel();
		}
	}
}
