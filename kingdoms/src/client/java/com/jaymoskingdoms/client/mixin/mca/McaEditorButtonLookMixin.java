package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (Andy 2026-12-11: "all buttons should take the vanilla look, and vice versa when in reason texturelook") On the vanilla
 * texture look, the pack's own flat buttons on MCA's editor and start-up creator (the 3D hair button, the Life tab's
 * buttons) are drawn as vanilla's, like MCA's own buttons beside them ({@link McaEditorButtonMixin}). On the Reason look they
 * stay flat. Marked as each frame is drawn, so buttons a page adds later are caught too.
 */
@Mixin({VillagerEditorScreen.class, DestinyScreen.class})
abstract class McaEditorButtonLookMixin extends Screen {
	protected McaEditorButtonLookMixin() {
		super(Component.empty());
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void jaymoskingdoms$vanillaFlat(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (!Ui.GREY) {
			return;
		}
		for (GuiEventListener child : children()) {
			if (child instanceof FlatButton flat) {
				flat.vanilla();
			}
		}
	}
}
