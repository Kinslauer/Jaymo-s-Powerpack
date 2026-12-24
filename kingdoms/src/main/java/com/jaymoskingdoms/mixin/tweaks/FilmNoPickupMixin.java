package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.films.LoreFilms;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player whose lore film is playing picks no items up ({@link LoreFilms#watching}). A film that carries its viewer
 * under the camera sets them down all over a town, on top of whatever lies on its ground; without this they came out of
 * the film with it in their pack (and a "new recipes" note came up over the film). The items lie where they lay.
 */
@Mixin(ItemEntity.class)
abstract class FilmNoPickupMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmPicksNothingUp(Player player, CallbackInfo ci) {
		if (!player.level().isClientSide() && LoreFilms.watching(player)) {
			ci.cancel();
		}
	}
}
