package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.ZFighterScenesClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Z Fighter's scene shots ({@link ZFighterScenesClient}: a sense's glance, a foe's arrival) turn the view, and only
 * the view: the camera stays where it is. Just under a beam battle's film, which has the last word.
 */
@Mixin(value = Camera.class, priority = 1900)
abstract class ZFighterSceneCameraMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$sceneShot(float partialTicks, CallbackInfo ci) {
		float[] view = ZFighterScenesClient.view(this.minecraft, partialTicks);
		if (view != null) {
			this.setRotation(view[0], view[1]);
		}
	}
}
