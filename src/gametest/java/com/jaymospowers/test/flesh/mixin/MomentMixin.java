package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Film;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: while a picture is drawn, its moment is the game's. */
@Mixin(Minecraft.class)
abstract class MomentMixin {
	@Inject(method = "getDeltaTracker", at = @At("HEAD"), cancellable = true)
	private void flesh$moment(final CallbackInfoReturnable<DeltaTracker> cir) {
		if (Film.now != null) {
			cir.setReturnValue(Film.now);
		}
	}
}
