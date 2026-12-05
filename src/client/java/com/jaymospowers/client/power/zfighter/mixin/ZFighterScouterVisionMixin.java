package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.ZFighterScouterModesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lifts low light on the wearer's screen while the Scouter is in Detective Mode or Forensic Mode. */
@Mixin(LightmapRenderStateExtractor.class)
abstract class ZFighterScouterVisionMixin {
	@Inject(method = "extract", at = @At("TAIL"))
	private void jaymospowers$scouterVision(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		float lift = ZFighterScouterModesClient.visionLift(player);
		if (lift > 0.0F) {
			state.nightVisionEffectIntensity = Math.max(state.nightVisionEffectIntensity, lift);
		}
	}
}
