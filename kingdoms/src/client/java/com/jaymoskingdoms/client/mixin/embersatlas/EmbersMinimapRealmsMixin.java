package com.jaymoskingdoms.client.mixin.embersatlas;

import com.jaymoskingdoms.client.EmbersRealms;
import com.llamalad7.mixinextras.sugar.Local;
import dev.tysontheember.embersatlas.client.Draw;
import dev.tysontheember.embersatlas.client.MinimapRenderer;
import dev.tysontheember.embersatlas.map.MapWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The realms' borders on Ember's Atlas's minimap ({@link EmbersRealms}): drawn into its terrain where it draws claims and
 * slime chunks, so they turn with it and sit under its markers and frame. Not on the cave view.
 */
@Mixin(value = MinimapRenderer.class, remap = false)
abstract class EmbersMinimapRealmsMixin {
	@Inject(method = "drawMapToTarget", at = @At(value = "INVOKE", target = "Ldev/tysontheember/embersatlas/client/ClientSlimeChunks;shown(Lnet/minecraft/resources/Identifier;)Z"))
	private static void jaymoskingdoms$realms(Minecraft mc, Draw.Target target, MapWorld world, boolean stack, float focus, int pixels, int shown,
		double px, double pz, float yaw, float pixelsPerBlock, boolean rotate, boolean grid, boolean claims, int fog, int rx0, int rx1, int rz0,
		int rz1, CallbackInfo ci, @Local Matrix4f matrix) {
		if (stack || !EmbersRealms.shown(world.dimension)) {
			return;
		}
		double half = pixels / 2.0 / pixelsPerBlock * (rotate ? Mth.SQRT_OF_TWO : 1.0);
		EmbersRealms.draw(matrix, px, pz, half, half, EmbersRealms.MINIMAP_LINE / pixelsPerBlock, true);
	}
}
