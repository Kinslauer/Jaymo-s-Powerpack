package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.astronomy.TelescopeClient;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With your eye to a telescope on its stand ({@link TelescopeClient}) you count as looking through a spyglass: its overlay, the slowed mouse, no hands. */
@Mixin(Player.class)
abstract class TelescopeScopingMixin {
	@Inject(method = "isScoping", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$eyeToTelescope(CallbackInfoReturnable<Boolean> cir) {
		if (TelescopeClient.looking(this)) {
			cir.setReturnValue(true);
		}
	}
}
