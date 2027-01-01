package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshClock;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: while filming, every frame the game runs is one tick long, however slowly it's drawn. */
@Mixin(Minecraft.class)
abstract class ClockMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void flesh$tick(final boolean advance, final CallbackInfo ci) {
		FleshClock.step();
	}
}
