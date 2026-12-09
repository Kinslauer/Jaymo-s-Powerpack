package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.look.EchoPour;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An echo isn't drawn while its cubes are still pouring in to make it ({@link EchoPour}). */
@Mixin(EntityRenderer.class)
abstract class EchoPourHiddenMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void nanotech$stillPouring(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (EchoPour.hidden(entity)) {
			cir.setReturnValue(false);
		}
	}
}
