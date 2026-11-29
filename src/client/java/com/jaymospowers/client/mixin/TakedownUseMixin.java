package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.FinisherClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sneak + a double click of use behind one you could take down unseen is the stealth takedown ({@link
 * FinisherClient#takedownUse}): the second press, and its repeats while held, never reach them as a use. The first press,
 * and a held one, stay a use like any (the pickpocket's).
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
