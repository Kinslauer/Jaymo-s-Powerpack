package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: the camera this picture is drawn through. */
@Mixin(LevelRenderer.class)
abstract class ViewMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void flesh$camera(final CallbackInfo ci, @Local(argsOnly = true) final CameraRenderState camera) {
		Recorder.camera = camera.pos;
		Recorder.view = new Matrix4f(camera.projectionMatrix).mul(camera.viewRotationMatrix);
	}
}
