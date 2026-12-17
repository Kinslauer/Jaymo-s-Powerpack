package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.ui.ScreenMotion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A book's page slides in when it turns (Andy, 2026-12-16: "any screen that progresses should animate"): forward comes in
 * from the right, back from the left, inside the book; the book itself, its arrows and Done stay put. Every written book
 * (lore books, tales, the aim page's book) reads through this screen.
 */
@Mixin(BookViewScreen.class)
public abstract class BookPageSlideMixin {
	/** The book's picture is this big (the game's own book texture). */
	@Unique
	private static final int jaymoskingdoms$BOOK = 192;

	@Shadow
	private int currentPage;

	@Shadow
	private int backgroundLeft() {
		throw new AssertionError();
	}

	@Shadow
	private int backgroundTop() {
		throw new AssertionError();
	}

	@Unique
	private final ScreenMotion.Slide jaymoskingdoms$slide = new ScreenMotion.Slide();
	@Unique
	private int jaymoskingdoms$was;
	@Unique
	private boolean jaymoskingdoms$sliding;

	@Inject(method = "setPage", at = @At("HEAD"))
	private void jaymoskingdoms$rememberPage(int page, CallbackInfoReturnable<Boolean> cir) {
		this.jaymoskingdoms$was = this.currentPage;
	}

	@Inject(method = "setPage", at = @At("RETURN"))
	private void jaymoskingdoms$slidePage(int page, CallbackInfoReturnable<Boolean> cir) {
		if (this.currentPage != this.jaymoskingdoms$was) {
			this.jaymoskingdoms$slide.go(this.currentPage > this.jaymoskingdoms$was ? 1 : -1);
		}
	}

	@Inject(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/screens/inventory/BookViewScreen;visitText(Lnet/minecraft/client/gui/ActiveTextCollector;Z)V"))
	private void jaymoskingdoms$pageIn(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		this.jaymoskingdoms$sliding = this.jaymoskingdoms$slide.moving();
		if (this.jaymoskingdoms$sliding) {
			int x = backgroundLeft(), y = backgroundTop();
			this.jaymoskingdoms$slide.begin(graphics, x + 16, y + 8, x + jaymoskingdoms$BOOK - 24, y + jaymoskingdoms$BOOK - 16);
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
