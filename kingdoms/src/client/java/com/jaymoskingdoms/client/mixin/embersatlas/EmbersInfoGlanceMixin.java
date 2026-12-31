package com.jaymoskingdoms.client.mixin.embersatlas;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.tysontheember.embersatlas.client.ClientConfig;
import dev.tysontheember.embersatlas.client.MinimapRenderer;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy's UI overhaul pick m2 (2026-12-30): "Keep the parchment. Hide its coordinates and world id lines; show them only in
 * Glance." While HUD-less play is on (Powers' {@code client.hud.Glance}, through the object share), Ember's Atlas's
 * coordinate and world lines under the minimap show only while the Glance key is held. Without Powers they show as
 * Ember's Atlas's own settings say.
 */
@Mixin(value = MinimapRenderer.class, remap = false)
abstract class EmbersInfoGlanceMixin {
	@WrapOperation(method = "infoLines", at = @At(value = "FIELD", target = "Ldev/tysontheember/embersatlas/client/ClientConfig;showCoords:Z"))
	private static boolean jaymoskingdoms$coordsInGlance(ClientConfig config, Operation<Boolean> original) {
		return original.call(config) && jaymoskingdoms$glancing();
	}

	@WrapOperation(method = "infoLines", at = @At(value = "FIELD", target = "Ldev/tysontheember/embersatlas/client/ClientConfig;showDimension:Z"))
	private static boolean jaymoskingdoms$worldInGlance(ClientConfig config, Operation<Boolean> original) {
		return original.call(config) && jaymoskingdoms$glancing();
	}

	/** Whether the lines may show: HUD-less play off, or Glance held. */
	private static boolean jaymoskingdoms$glancing() {
		Object hudless = FabricLoader.getInstance().getObjectShare().get("jaymos:hudless");
		if (!(hudless instanceof BooleanSupplier on) || !on.getAsBoolean()) {
			return true;
		}
		return FabricLoader.getInstance().getObjectShare().get("jaymos:glance") instanceof DoubleSupplier fade && fade.getAsDouble() > 0.0;
	}
}
