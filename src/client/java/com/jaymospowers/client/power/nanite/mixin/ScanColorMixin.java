package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.client.power.nanite.look.ScanPulse;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A scanned creature's outline color: red if it would hurt you, green if not, gold for players (real glowing keeps its own). */
@Mixin(EntityRenderer.class)
public abstract class ScanColorMixin {
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I"))
	private int nanotech$scanColor(final Entity entity, final Operation<Integer> original) {
		if (entity.isCurrentlyGlowing()) {
			return original.call(entity);
		}
		if (ScanPulse.lit(entity)) {
			return ScanPulse.color(entity);
		}
		return com.jaymospowers.client.power.nanite.gadget.TrackerClient.shows(entity) ? com.jaymospowers.client.power.nanite.gadget.TrackerClient.color(entity) : original.call(entity);
	}
}
