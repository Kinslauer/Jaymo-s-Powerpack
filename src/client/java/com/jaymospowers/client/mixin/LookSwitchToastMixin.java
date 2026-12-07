package com.jaymospowers.client.mixin;

import com.jaymospowers.client.LookSwitch;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps vanilla and mod toasts (including music now-playing toasts) from piling up during a {@link LookSwitch}. */
@Mixin(ToastManager.class)
abstract class LookSwitchToastMixin {
	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$skipAdd(Toast toast, CallbackInfo ci) {
		if (LookSwitch.quiet()) {
			ci.cancel();
		}
	}

	@Inject(method = "showNowPlayingToast", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$skipNowPlaying(CallbackInfo ci) {
		if (LookSwitch.quiet()) {
			ci.cancel();
		}
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$skipRender(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (LookSwitch.quiet()) {
			ci.cancel();
		}
	}
}
