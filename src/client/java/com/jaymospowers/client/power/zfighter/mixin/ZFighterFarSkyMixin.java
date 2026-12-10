package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.core.Solar;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The sky over the far worlds (Andy's solar-day-7 picks). The game's moon is not drawn over the Pale Moon (you stand on
 * it; home hangs in its sky instead), Rustfall, Glacia or the giant's ring, which have none; it stays over the Verdant
 * World. The sun is drawn at its true size for the world's distance from it ({@link Solar#sunSize}).
 */
@Mixin(SkyRenderer.class)
abstract class ZFighterFarSkyMixin {
	@Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noMoon(RenderPass pass, MoonPhase phase, float alpha, PoseStack poseStack, CallbackInfo ci) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		ResourceKey<Level> here = level.dimension();
		if (here == Solar.MOON || here == Solar.RUSTFALL || here == Solar.GLACIA || here == Solar.RING) {
			ci.cancel();
		}
	}

	@ModifyArg(method = "renderSun", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/SkyRenderer;applyCelestialBodyTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FF)Lorg/joml/Matrix4f;"),
		index = 2)
	private float jaymospowers$sunSize(float scale) {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? scale : scale * (float)Solar.sunSize(level.dimension());
	}
}
