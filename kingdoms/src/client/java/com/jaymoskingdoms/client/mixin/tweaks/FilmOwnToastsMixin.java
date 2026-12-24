package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The notes that slide in at the top right (an advancement, new recipes, a mod's own) are drawn apart from the game's
 * readouts, so a film that has the screen to itself ({@code LoreFilmClient.Script#alone}: the teaser's) leaves them out
 * here. They are held, not lost: a note that comes while the film plays waits its turn and slides in when the film is
 * over. One already showing when the film begins is cut short.
 */
@Mixin(ToastManager.class)
abstract class FilmOwnToastsMixin {
	@Inject(method = "update", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmHoldsNotes(CallbackInfo ci) {
		if (LoreFilmClient.alone()) {
			ci.cancel();
		}
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmHidesNotes(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (LoreFilmClient.alone()) {
			ci.cancel();
		}
	}
}
