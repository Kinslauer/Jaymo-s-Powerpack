package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.ScenePose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's share of a move two bodies act out together ({@link ScenePose}), read once everything else has been. */
@Mixin(value = AvatarRenderer.class, priority = 2600)
abstract class SceneAvatarRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$sceneState(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		ScenePose.extract(entity, state, partialTicks);
	}
}
