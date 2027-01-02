package com.jaymoskitchen.client.mixin;

import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymoskitchen.client.footing.GeoTurn;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A GeckoLib mob's drawn body comes round by degrees where its own is set round at once ({@link GeoTurn}). */
@Mixin(GeoEntityRenderer.class)
abstract class GeoTurnMixin {
	@Inject(method = "extractLivingEntityRenderState", at = @At("TAIL"))
	private void jaymoskitchen$turn(LivingEntity entity, LivingEntityRenderState state, float partialTick, ItemModelResolver items, CallbackInfo ci) {
		GeoTurn.extract(entity, state);
	}
}
