package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * For filming a lore film on a machine too slow to draw it at speed: with {@code -Djaymoskingdoms.filmSlow=10} this
 * game's own clock runs ten times slower while a film plays, so a screen recording sped up ten times has every frame.
 * (The server's {@code /tick rate} slows a client too, but not through a tick freeze, which the teaser's frozen field
 * puts on this game for most of its length.) Nothing changes without the flag.
 */
@Mixin(Minecraft.class)
abstract class FilmSlowClockMixin {
	@Inject(method = "getTickTargetMillis", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$filmSlowClock(float defaultMillis, CallbackInfoReturnable<Float> cir) {
		float slow = LoreFilmClient.slowed();
		if (slow > 1.0F) {
			cir.setReturnValue(cir.getReturnValueF() * slow);
		}
	}
}
