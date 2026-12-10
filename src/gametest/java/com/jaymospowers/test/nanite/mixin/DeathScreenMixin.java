package com.jaymospowers.test.nanite.mixin;

import com.jaymospowers.test.nanite.FixedCamera;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.DeathScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: hides the red death screen while a test films the player's own death (the screen stays open underneath). */
@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void nanotechTest$hideText(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (FixedCamera.hideDeathScreen) {
			ci.cancel();
		}
	}

	@Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
	private void nanotechTest$hideBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		if (FixedCamera.hideDeathScreen) {
			ci.cancel();
		}
	}
}
