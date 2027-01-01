package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.astronomy.TelescopeClient;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A telescope on its stand brings things as near as a spyglass does: the game only asks that of an item in use. */
@Mixin(AbstractClientPlayer.class)
abstract class TelescopeFovMixin {
	private static final float jaymoskingdoms$NEARER = 0.1F;

	@Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$throughTelescope(boolean firstPerson, float effects, CallbackInfoReturnable<Float> cir) {
		if (firstPerson && TelescopeClient.looking(this)) {
			cir.setReturnValue(jaymoskingdoms$NEARER);
		}
	}
}
