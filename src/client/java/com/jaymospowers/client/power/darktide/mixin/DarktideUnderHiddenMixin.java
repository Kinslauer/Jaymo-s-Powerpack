package com.jaymospowers.client.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideUnder;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Whoever is under the water, dragged there or in a bucket isn't drawn at all, whatever they are. */
@Mixin(EntityRenderer.class)
abstract class DarktideUnderHiddenMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$under(Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (DarktideUnder.hidden(entity)) {
			cir.setReturnValue(false);
		}
	}
}
