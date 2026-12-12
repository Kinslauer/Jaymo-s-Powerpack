package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import com.jaymoskingdoms.client.Ui;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.client.gui.widget.GeneSliderWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MCA's gene sliders ({@link GeneSliderWidget}) on its editor and start-up creator, drawn in the pack's look on the Reason
 * texture look; on the vanilla look they keep vanilla's, as the buttons there do ({@link McaEditorButtonMixin}).
 */
@Mixin(AbstractSliderButton.class)
abstract class McaEditorSliderMixin {
	@Shadow
	protected double value;

	@Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$reasonSlider(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		if (Ui.GREY || !((Object)this instanceof GeneSliderWidget slider) || !(minecraft.gui.screen() instanceof VillagerEditorScreen)) {
			return;
		}
		McaCreatorStyle.drawSlider(graphics, minecraft.font, slider.getX(), slider.getY(), slider.getWidth(), slider.getHeight(), slider.getMessage(),
			this.value, slider.isHoveredOrFocused(), slider.active);
		ci.cancel();
	}
}
