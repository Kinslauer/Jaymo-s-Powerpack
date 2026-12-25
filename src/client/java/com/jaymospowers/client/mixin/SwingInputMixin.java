package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.SwingClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The new fight's swings take the greatsword's click in combat mode, and the use key reaches for a dropped greatsword ({@link SwingClient}). */
@Mixin(value = Minecraft.class, priority = 950)
abstract class SwingInputMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$swing(CallbackInfoReturnable<Boolean> cir) {
		if (SwingClient.attack((Minecraft) (Object) this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noMining(boolean down, CallbackInfo ci) {
		if (SwingClient.holdsAttack((Minecraft) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$pickGreatsword(CallbackInfo ci) {
		if (SwingClient.use((Minecraft) (Object) this)) {
			ci.cancel();
		}
	}
}
