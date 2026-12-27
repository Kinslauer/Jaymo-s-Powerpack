package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fx.EarthDrillRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Worldmaw boring under the ground isn't drawn until it comes up ({@link EarthDrillRenderer}). */
@Mixin(EntityRenderer.class)
abstract class EarthDrillHiddenMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$underTheGround(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (EarthDrillRenderer.hidden(entity)) {
			cir.setReturnValue(false);
		}
	}
}
