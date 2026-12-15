package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.client.bits.TooltipInspect;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GuiGraphicsExtractor.class)
abstract class InspectTooltipMixin {
	// At the draw call we know which of the queued tooltips won this frame.
	@WrapMethod(method = "tooltip")
	private void jaymospowers$inspect(Font font, List<ClientTooltipComponent> lines, int x, int y,
			ClientTooltipPositioner positioner, Identifier style,
			boolean item, Operation<Void> original) {
		var preview = TooltipInspect.preview(font, lines, style, item, x, y, positioner);
		if (!preview.isEmpty()) {
			original.call(font, preview, x, y, positioner, style, item);
		}
	}
}
