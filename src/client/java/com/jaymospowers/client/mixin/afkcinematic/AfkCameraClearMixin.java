package com.jaymospowers.client.mixin.afkcinematic;

import com.jaymospowers.client.AfkCameraClear;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ji AFK Cinematic's frame, kept from staring into a block ({@link AfkCameraClear}). Only with that mod loaded. */
@Mixin(targets = "com.ji.afkcinematic.cinematic.CameraController", remap = false)
abstract class AfkCameraClearMixin {
	@Shadow
	private static Vec3 exactFramePos;
	@Shadow
	private static float exactFramePitch;
	@Shadow
	private static float exactFrameYaw;
	@Shadow
	private static float exactFrameRoll;
	@Shadow
	private static int currentShotIndex;

	@Inject(method = "evaluateFrame", at = @At("RETURN"), remap = false)
	private static void jaymospowers$keepClear(float partialTick, float delta, CallbackInfo ci) {
		AfkCameraClear.View view = AfkCameraClear.check(currentShotIndex, exactFramePos, exactFramePitch, exactFrameYaw);
		if (view != null) {
			exactFramePos = view.pos();
			exactFramePitch = view.pitch();
			exactFrameYaw = view.yaw();
			exactFrameRoll = 0.0F;
		}
	}
}
