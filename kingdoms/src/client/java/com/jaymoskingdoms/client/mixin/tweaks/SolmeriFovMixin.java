package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.SolmeriView;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Solmeri flight widens your view with the throttle (see {@link SolmeriView}). */
@Mixin(AbstractClientPlayer.class)
abstract class SolmeriFovMixin {
	@ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
	private float jaymoskingdoms$solmeriFov(float original, boolean firstPerson, float effectScale) {
		return SolmeriView.fov((AbstractClientPlayer)(Object)this, original, effectScale);
	}
}
