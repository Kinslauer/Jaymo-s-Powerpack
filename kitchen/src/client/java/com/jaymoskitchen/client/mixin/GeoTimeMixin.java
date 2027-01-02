package com.jaymoskitchen.client.mixin;

import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymoskitchen.client.footing.GeoTime;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A GeckoLib creature's time never goes back a part of a tick ({@link GeoTime}). */
@Mixin(GeoEntityRenderer.class)
abstract class GeoTimeMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
			shift = At.Shift.AFTER))
	private void jaymoskitchen$time(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		GeoTime.extract(entity, state, partialTicks);
	}
}
