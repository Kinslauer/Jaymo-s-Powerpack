package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.ZFighterRiteSky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Unlocked Potential rite's night run fast on your screen ({@link ZFighterRiteSky}), and the dark green sky while the
 * Eternal Dragon is up: only what the sky draws changes.
 */
@Mixin(SkyRenderer.class)
abstract class ZFighterRiteSkyMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymospowers$riteNight(ClientLevel level, float partialTick, Camera camera, SkyRenderState state, CallbackInfo ci) {
		ZFighterRiteSky.apply(level, partialTick, state);
		// (the wish orbs) the sky goes dark green while the dragon is up
		com.jaymospowers.client.power.zfighter.ZFighterDragonSky.apply(partialTick, state);
		// The Long Dark, a sigil wreath's
		com.jaymospowers.client.wreaths.WreathShapesClient.sky(partialTick, state);
	}
}
