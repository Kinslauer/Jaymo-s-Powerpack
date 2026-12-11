package com.jaymoskingdoms.client.mixin.sailing;

import com.jaymoskingdoms.client.DarkNights;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clearer water in the warm seas (Andy's "Fill the oceans with life" picks, 2026-12-11: "Longer underwater view and a
 * turquoise tint in warm and lukewarm oceans when shaders are off"). Under the water of a warm or lukewarm ocean the
 * game's water fog reaches {@link #FARTHER} times as far and leans toward {@link #TURQUOISE}; it eases in and out over
 * about two seconds as you swim across the line. With a shader pack on, the pack's own water look decides, so this
 * steps aside.
 */
@Mixin(FogRenderer.class)
abstract class WarmWaterClearMixin {
	/** How much farther you see under warm water, and how far the fog leans to turquoise (0..1). */
	@Unique
	private static final float FARTHER = 1.7F, TINT = 0.4F;
	@Unique
	private static final float[] TURQUOISE = {0.1F, 0.62F, 0.66F};
	@Unique
	private static float jaymoskingdoms$warm;

	@Inject(method = "setupFog", at = @At("RETURN"))
	private void jaymoskingdoms$clearWarmWater(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount,
		ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		boolean warm = false;
		if (camera.getFluidInCamera() == FogType.WATER && !DarkNights.shaderPackOn()) {
			Holder<Biome> biome = level.getBiome(BlockPos.containing(camera.position()));
			warm = biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN);
		}
		float step = deltaTracker.getRealtimeDeltaTicks() / 40.0F;
		jaymoskingdoms$warm = Mth.clamp(jaymoskingdoms$warm + (warm ? step : -step), 0.0F, 1.0F);
		float t = jaymoskingdoms$warm;
		if (t <= 0.001F || camera.getFluidInCamera() != FogType.WATER) {
			return;
		}
		FogData fog = cir.getReturnValue();
		fog.environmentalEnd = Mth.lerp(t, fog.environmentalEnd, fog.environmentalEnd * FARTHER);
		float light = Mth.clamp(Math.max(fog.color.x(), Math.max(fog.color.y(), fog.color.z())), 0.05F, 1.0F);
		float k = t * TINT;
		fog.color.set(Mth.lerp(k, fog.color.x(), TURQUOISE[0] * light), Mth.lerp(k, fog.color.y(), TURQUOISE[1] * light),
			Mth.lerp(k, fog.color.z(), TURQUOISE[2] * light), fog.color.w());
	}
}
