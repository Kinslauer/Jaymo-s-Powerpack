package com.jaymoskitchen.pw.client.mixin.geo;

import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymoskitchen.pw.client.combat.HitWeightClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A GeckoLib body struck flashes white too (HitWeightClient): its renderer works out its own overlay. */
@Mixin(value = GeoEntityRenderer.class, remap = false)
abstract class HitFlashGeoMixin {
	@ModifyReturnValue(method = "getPackedOverlay(Lnet/minecraft/world/entity/Entity;Ljava/lang/Void;FF)I", at = @At("RETURN"))
	private int jaymoskitchen$hitFlashOverlay(int overlay, Entity entity, Void data, float u, float partialTick) {
		return HitWeightClient.overlay(entity, overlay);
	}
}
