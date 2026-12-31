package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.incursion.MoonDrift;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (Andy's Pangaea picks, 2026-12-31) The moon drawn off its way toward a falling world ({@link MoonDrift}). The sun and the stars stay. */
@Mixin(SkyRenderer.class)
abstract class MoonDriftSkyMixin {
	/** How far along its way the moon is this frame (radians). */
	@Unique
	private static float jaymospowers$moonAngle;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymospowers$moonsPlace(ClientLevel level, float partialTick, Camera camera, SkyRenderState state, CallbackInfo ci) {
		jaymospowers$moonAngle = state.moonAngle;
	}

	@ModifyArg(method = "renderMoon", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/SkyRenderer;applyCelestialBodyTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FF)Lorg/joml/Matrix4f;"),
		index = 0)
	private PoseStack jaymospowers$moonDrifts(PoseStack pose) {
		double[] way = MoonDrift.drawn(Minecraft.getInstance().level, jaymospowers$moonAngle);
		if (way == null) {
			return pose;
		}
		// (one of its own, so whoever turns the sky back again after it finds it as it was)
		PoseStack own = new PoseStack();
		own.last().set(pose.last());
		own.rotate(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) way[0], (float) way[1], (float) way[2]));
		return own;
	}
}
