package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MCA's character editor opened in the world ({@link VillagerEditorScreen}, not the start-up creator) is drawn in the
 * pack's look too ({@link McaCreatorStyle}). It keeps vanilla's {@link Screen#extractBackground}, so that is where its
 * backdrop is swapped; every other screen is left alone.
 */
@Mixin(Screen.class)
abstract class McaEditorScreenBgMixin {
	@Shadow
	public int width;

	@Shadow
	public int height;

	@Shadow
	protected Font font;

	@Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$editorBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (!((Object)this instanceof VillagerEditorScreen) || (Object)this instanceof DestinyScreen) {
			return;
		}
		McaEditorPageAccessor editor = (McaEditorPageAccessor)this;
		String page = editor.jaymoskingdoms$page();
		boolean selection = page != null && (page.equals("clothing") || page.equals("hair") || page.equals("skin") || editor.jaymoskingdoms$layeredHairPage());
		McaCreatorStyle.drawBackground(graphics, this.font, this.width, this.height, page, false, selection, !selection);
		// (vanilla's background ends with the subtitles: kept)
		Minecraft.getInstance().gui.hud.extractDeferredSubtitles();
		ci.cancel();
	}
}
