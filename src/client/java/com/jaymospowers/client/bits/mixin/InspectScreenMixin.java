package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.client.bits.TooltipInspect;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Screen.class)
abstract class InspectScreenMixin {
	// While a box is pinned the screen is drawn with the mouse where it was at the pin, so hovers and highlights hold still.
	@WrapMethod(method = "extractRenderStateWithTooltipAndSubtitles")
	private void jaymospowers$inspect(GuiGraphicsExtractor graphics, int x, int y, float delta, Operation<Void> original) {
		Screen screen = (Screen)(Object)this;
		TooltipInspect.beginFrame(screen);
		original.call(graphics, TooltipInspect.mouseX(screen, x), TooltipInspect.mouseY(screen, y), delta);
		TooltipInspect.endFrame(graphics);
	}
}
