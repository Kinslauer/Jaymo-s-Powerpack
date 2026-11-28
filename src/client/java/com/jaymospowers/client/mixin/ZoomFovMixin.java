package com.jaymospowers.client.mixin;

import com.jaymospowers.client.SneakZoom;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The Shift + Left Alt zoom ({@link SneakZoom#fovFactor}) narrows the field of view the camera builds its projection from,
 * as {@code Camera#update} hands it to {@code setupPerspective}: after {@code calculateFov} and every mod's change to it.
 * Andy (2026-11-28): applied as the last change inside {@code calculateFov} (priority 3000) it did "nothing at all", and
 * OK Zoomer's own zoom (rebound to C) still scaled the HUD with no zoom of the world, so something in the pack undoes a
 * zoom made there. This is past all of that. It multiplies, so the sprint widening, a punch's kick and the rest still show
 * through it. While fully zoomed the log says once a hold what came in and what went out ({@link SneakZoom#noteFov}).
 */
@Mixin(Camera.class)
abstract class ZoomFovMixin {
	@ModifyArg(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"), index = 2)
	private float jaymospowers$sneakZoom(float fov) {
		float factor = SneakZoom.fovFactor(SneakZoom.partialTicks());
		float out = factor < 1.0F ? fov * factor : fov;
		SneakZoom.noteFov(fov, out);
		return out;
	}
}
