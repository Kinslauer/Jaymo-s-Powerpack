package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.StoryFigure;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy 2026-12-18, "model disappeared") the life story's road page drew nothing where you should stand while you were
 * in spectator: the player renderer hides a spectator's body. While {@link StoryFigure} draws you, you read as not
 * spectating, so the figure is drawn whole; nothing else sees it.
 */
@Mixin(Player.class)
abstract class SpectatorFigureMixin {
	@Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$drawnWhole(CallbackInfoReturnable<Boolean> cir) {
		if (StoryFigure.unspectating == (Object)this) {
			cir.setReturnValue(false);
		}
	}
}
