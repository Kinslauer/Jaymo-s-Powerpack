package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.seed.SeedClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seed Nanites' controls (see SeedClient): right-click lifts your own seeded blocks or water (up to 24 blocks away) and
 * sets down what you carry; left-click throws it. When one of those happens, the game does nothing else with the click.
 */
@Mixin(Minecraft.class)
public abstract class SeedInputMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void nanotech$seedUse(final CallbackInfo ci) {
		if (SeedClient.use((Minecraft) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void nanotech$seedAttack(final CallbackInfoReturnable<Boolean> cir) {
		if (SeedClient.attack((Minecraft) (Object) this)) {
			cir.setReturnValue(true);
		}
	}

	/** (Left-click still held from throwing: no digging into whatever's under the crosshair afterwards.) */
	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void nanotech$seedHeld(final boolean down, final CallbackInfo ci) {
		if (SeedClient.attackHeld()) {
			ci.cancel();
		}
	}
}
