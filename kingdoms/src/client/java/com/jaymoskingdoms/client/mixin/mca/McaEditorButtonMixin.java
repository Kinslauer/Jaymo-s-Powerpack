package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import com.jaymoskingdoms.client.Ui;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * On the Reason texture look, every button on MCA's editor and start-up creator (MCA's own {@code ButtonWidget}s, and the
 * vanilla buttons the pack adds there: the creator's Back, the Beard button) gets the pack's flat plate in place of
 * vanilla's stone sprite. Only the plate changes: the button still draws its label (MCA's shrunk to fit) or icon over it.
 * (Andy 2026-12-11: "all buttons should take the vanilla look, and vice versa when in reason texturelook") On the vanilla
 * look they all keep vanilla's sprite, and the pack's own flat buttons there are drawn as vanilla's too
 * ({@link McaEditorButtonLookMixin}). Buttons on every other screen keep their look.
 */
@Mixin(AbstractButton.class)
abstract class McaEditorButtonMixin {
	@Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$flatPlate(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (Ui.GREY || !(Minecraft.getInstance().gui.screen() instanceof VillagerEditorScreen)) {
			return;
		}
		AbstractButton self = (AbstractButton)(Object)this;
		McaCreatorStyle.drawButtonPlate(graphics, self.getX(), self.getY(), self.getWidth(), self.getHeight(), self.isHoveredOrFocused(), self.active);
		ci.cancel();
	}
}
