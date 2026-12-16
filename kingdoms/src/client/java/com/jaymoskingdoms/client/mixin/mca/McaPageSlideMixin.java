package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.ui.ScreenMotion;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MCA's character creator and editor move from page to page (the start-up creator's steps, the editor's tabs): the new
 * page slides in (Andy, 2026-12-16: "any screen that progresses should animate"), on from the right, back from the left,
 * by the pages' own order. The backdrop stays; the page's figure, words and buttons slide. A page rebuilt in place (the
 * next row of clothes) doesn't.
 */
@Mixin(VillagerEditorScreen.class)
abstract class McaPageSlideMixin extends Screen {
	@Shadow
	protected String page;

	@Shadow
	protected abstract String[] getPages();

	@Unique
	private final ScreenMotion.Slide jaymoskingdoms$slide = new ScreenMotion.Slide();
	@Unique
	private String jaymoskingdoms$was;
	@Unique
	private boolean jaymoskingdoms$sliding;

	protected McaPageSlideMixin(Component title) {
		super(title);
	}

	@Inject(method = "setPage", at = @At("HEAD"))
	private void jaymoskingdoms$rememberPage(String to, CallbackInfo ci) {
		this.jaymoskingdoms$was = this.page;
	}

	@Inject(method = "setPage", at = @At("RETURN"))
	private void jaymoskingdoms$slidePage(String to, CallbackInfo ci) {
		String was = this.jaymoskingdoms$was;
		if (was == null || this.page == null || was.equals(this.page)) {
			return;
		}
		int from = -1, at = -1;
		String[] pages = getPages();
		for (int i = 0; pages != null && i < pages.length; i++) {
			if (pages[i].equals(was)) {
				from = i;
			}
			if (pages[i].equals(this.page)) {
				at = i;
			}
		}
		this.jaymoskingdoms$slide.go(from >= 0 && at >= 0 && at < from ? -1 : 1);
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void jaymoskingdoms$pageIn(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		this.jaymoskingdoms$sliding = this.jaymoskingdoms$slide.moving();
		if (this.jaymoskingdoms$sliding) {
			this.jaymoskingdoms$slide.begin(graphics, 0, 0, this.width, this.height);
		}
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void jaymoskingdoms$pageDone(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		if (this.jaymoskingdoms$sliding) {
			this.jaymoskingdoms$sliding = false;
			this.jaymoskingdoms$slide.end(graphics);
		}
	}
}
