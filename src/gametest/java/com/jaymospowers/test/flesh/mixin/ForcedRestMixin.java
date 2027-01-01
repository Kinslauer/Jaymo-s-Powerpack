package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: a model put back to rest may have a forced clip played on it once more. */
@Mixin(ModelPart.class)
abstract class ForcedRestMixin {
	@Inject(method = "resetPose", at = @At("HEAD"))
	private void flesh$rest(final CallbackInfo ci) {
		Force.fresh();
	}
}
