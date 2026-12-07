package com.jaymospowers.client.mixin;

import com.jaymospowers.client.LookSwitch;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla's red Mojang screen and white-bordered progress bar with a plain dark veil during
 * {@link LookSwitch} reloads, keeping half-rebuilt textures off screen until the atlas swap and fade-out finish.
 */
@Mixin(LoadingOverlay.class)
abstract class LookSwitchOverlayMixin {
	@Unique
	private static final int VEIL_RGB = 0x0B0A09;
	@Unique
	private static final long FADE_IN_MS = 120L;
	@Unique
	private static final long HOLD_AFTER_DONE_MS = 250L;
	@Unique
	private static final long FADE_OUT_MS = 350L;

	@Shadow
	@Final
	private Minecraft minecraft;
	@Shadow
	@Final
	private boolean fadeIn;
	@Shadow
	private long fadeInStart;
	@Shadow
	private long fadeOutStart;

	@Unique
	private boolean jaymospowers$lookSwitch;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void jaymospowers$claim(Minecraft minecraft, ReloadInstance reload, Consumer<Optional<Throwable>> onFinish, boolean fadeIn, CallbackInfo ci) {
		this.jaymospowers$lookSwitch = LookSwitch.claimOverlay();
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$plainVeil(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (!this.jaymospowers$lookSwitch) {
			return;
		}
		long now = Util.getMillis();
		if (this.fadeIn && this.fadeInStart == -1L) {
			this.fadeInStart = now;
		}
		LookSwitch.holdHud();
		float alpha;
		if (this.fadeOutStart > -1L) {
			long elapsed = now - this.fadeOutStart;
			if (elapsed >= HOLD_AFTER_DONE_MS + FADE_OUT_MS) {
				this.minecraft.gui.setOverlay(null);
				ci.cancel();
				return;
			}
			alpha = elapsed < HOLD_AFTER_DONE_MS ? 1.0F : 1.0F - Mth.clamp((elapsed - HOLD_AFTER_DONE_MS) / (float) FADE_OUT_MS, 0.0F, 1.0F);
		} else if (this.fadeIn && this.fadeInStart > -1L) {
			alpha = Mth.clamp((now - this.fadeInStart) / (float) FADE_IN_MS, 0.25F, 1.0F);
		} else {
			alpha = 1.0F;
		}
		int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
		if (a > 0) {
			graphics.nextStratum();
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (a << 24) | VEIL_RGB);
		}
		ci.cancel();
	}
}
