package com.jaymospowers.client.mixin;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.resources.SplashManager;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The yellow line beside the title logo is the pack's own, never vanilla's random splashes (nor its Christmas, New Year
 * and Halloween lines). The first title screen after the game starts always reads the pack's caption, "what's yours";
 * every title screen after that (back from a world or a server) picks one of {@link #LINES}, never the one just shown.
 * "Dedicated to all firefighters" keeps Peterwolf's Forest Fire's dedication now that the mod has left the pack.
 */
@Mixin(SplashManager.class)
abstract class ReasonSplashMixin {
	@Unique
	private static final int SPLASH_YELLOW = 0xFFFF00;
	@Unique
	private static final String CAPTION = "what's yours";
	@Unique
	private static final List<String> LINES = List.of(
		"Avast ye",
		"'least i always have some pmeh to smoke",
		"Dedicated to all firefighters",
		"Dedicated to MOST white women",
		"Dedicated to the game",
		"Nick cannon got nayn on me");
	/** The line shown last ({@code -1}: none yet, so the caption is next). */
	@Unique
	private static int jaymospowers$last = -1;

	@Inject(method = "getSplash", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$reasonCaption(CallbackInfoReturnable<SplashRenderer> cir) {
		String line;
		if (jaymospowers$last < 0) {
			line = CAPTION;
			jaymospowers$last = LINES.size();
		} else {
			int pick = ThreadLocalRandom.current().nextInt(LINES.size() - (jaymospowers$last < LINES.size() ? 1 : 0));
			if (jaymospowers$last < LINES.size() && pick >= jaymospowers$last) {
				pick++;
			}
			jaymospowers$last = pick;
			line = LINES.get(pick);
		}
		cir.setReturnValue(new SplashRenderer(Component.literal(line).withColor(SPLASH_YELLOW)));
	}
}
