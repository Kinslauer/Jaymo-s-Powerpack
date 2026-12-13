package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.client.bits.TooltipInspect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class InspectScreenMixin {
	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
	private void jaymospowers$begin(GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo ci) {
		TooltipInspect.beginFrame((Screen)(Object)this);
	}

	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
	private void jaymospowers$end(GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo ci) {
		TooltipInspect.endFrame(graphics);
	}
}
