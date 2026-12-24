package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A film made to be recorded ({@code LoreFilmClient.Script#alone}: the teaser's) has the screen to itself. While it
 * plays, the game's readouts and every mod's are left undrawn (a map, a quest's tracker, chat, a title that happens to
 * come up), and only what the film lays over its own picture is drawn: its fades and its card. That is drawn with the
 * readouts switched off too (F1), since a fade that hides a cut is part of the picture. The game's "Saving world" note
 * in the corner is drawn apart from the rest, and is left out as well.
 */
@Mixin(Hud.class)
abstract class FilmOwnScreenMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmOwnScreen(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (LoreFilmClient.alone(graphics, delta)) {
			ci.cancel();
		}
	}

	@Inject(method = "extractSavingIndicator", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmOwnCorner(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (LoreFilmClient.alone()) {
			ci.cancel();
		}
	}
}
