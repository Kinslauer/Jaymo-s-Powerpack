package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.util.compat.ButtonWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MCA's buttons ({@link ButtonWidget} and the icon and tooltip buttons built on it) on its editor and start-up creator
 * get the pack's flat plate in place of vanilla's stone sprite. Only the plate changes: MCA still draws the label (shrunk
 * to fit) or icon over it. MCA's buttons on other screens, and every other button, keep their look.
 */
@Mixin(AbstractButton.class)
abstract class McaEditorButtonMixin {
	@Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$flatPlate(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (!((Object)this instanceof ButtonWidget) || !(Minecraft.getInstance().gui.screen() instanceof VillagerEditorScreen)) {
			return;
		}
		AbstractButton self = (AbstractButton)(Object)this;
		McaCreatorStyle.drawButtonPlate(graphics, self.getX(), self.getY(), self.getWidth(), self.getHeight(), self.isHoveredOrFocused(), self.active);
		ci.cancel();
	}
}
