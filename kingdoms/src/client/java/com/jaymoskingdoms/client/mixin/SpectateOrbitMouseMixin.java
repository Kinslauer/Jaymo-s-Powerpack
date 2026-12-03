package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.SpectateOrbit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spectating someone ({@link SpectateOrbit}): the mouse swings the camera round them while the right button is held (and
 * turns nothing otherwise), and the wheel brings it in or out.
 */
@Mixin(MouseHandler.class)
abstract class SpectateOrbitMouseMixin {
	@Shadow
	@Final
	private Minecraft minecraft;
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;

	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$orbitTurn(double movementTime, CallbackInfo ci) {
		// (as the game turns the player: its sensitivity curve, in degrees)
		double s = this.minecraft.options.sensitivity().get() * 0.6 + 0.2;
		double scale = s * s * s * 8.0 * 0.15;
		double dx = this.accumulatedDX * scale * (this.minecraft.options.invertMouseX().get() ? -1.0 : 1.0);
		double dy = this.accumulatedDY * scale * (this.minecraft.options.invertMouseY().get() ? -1.0 : 1.0);
		if (SpectateOrbit.turn(dx, dy)) {
			this.accumulatedDX = 0.0;
			this.accumulatedDY = 0.0;
			ci.cancel();
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$orbitZoom(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (window == this.minecraft.getWindow().handle() && SpectateOrbit.scroll(yOffset)) {
			ci.cancel();
		}
	}
}
