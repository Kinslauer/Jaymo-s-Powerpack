package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.FirstSteps;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Toasts wait for the player's first steps after joining, and for the end of any film ({@link FirstSteps}): a toast added
 * meanwhile is held, and a recipe or system toast that updates the one already up finds the held one to add to.
 */
@Mixin(ToastManager.class)
abstract class HeldToastsMixin {
	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$holdToast(Toast toast, CallbackInfo ci) {
		if (FirstSteps.hold(toast)) {
			ci.cancel();
		}
	}

	@Inject(method = "getToast", at = @At("RETURN"), cancellable = true)
	private <T extends Toast> void jaymoskingdoms$heldToast(Class<? extends T> kind, Object token, CallbackInfoReturnable<T> cir) {
		if (cir.getReturnValue() == null) {
			Toast held = FirstSteps.heldToast(kind, token);
			if (held != null) {
				@SuppressWarnings("unchecked")
				T found = (T)held;
				cir.setReturnValue(found);
			}
		}
	}
}
