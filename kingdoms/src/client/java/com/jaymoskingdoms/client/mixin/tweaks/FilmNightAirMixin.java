package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.disasters.FireSmoke;
import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The air of a lore film's night ({@link LoreFilmClient#haze}): a moonlit haze, and firelit smoke where its wood burns.
 * It takes the place of the weather's fogs and the fire smoke's own for as long as the film runs, so it comes after
 * them, and before a place's film reads how far the fog lets it see ({@link FilmFogSightMixin}).
 */
@Mixin(value = FogRenderer.class, priority = 2000)
abstract class FilmNightAirMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void jaymoskingdoms$filmNightAir(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount,
		ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		if (camera.getFluidInCamera() == FogType.NONE) {
			LoreFilmClient.haze(cir.getReturnValue(), FireSmoke.haze);
		}
	}
}
