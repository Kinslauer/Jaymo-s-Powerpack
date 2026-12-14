package com.jaymospowers.client.mixin;

import com.jaymospowers.client.PowerControls;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Consume Shift + grave before the backpack or combat key can also take it. */
@Mixin(KeyboardHandler.class)
abstract class PowerControlsKeyMixin {
	@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$toggleControls(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (event.key() != InputConstants.KEY_GRAVE || !event.hasShiftDown() || action == InputConstants.RELEASE) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if ((window == 0 || window == minecraft.getWindow().handle()) && minecraft.player != null && minecraft.gui.screen() == null) {
			if (action == InputConstants.PRESS) {
				PowerControls.toggle();
			}
			ci.cancel();
		}
	}
}
