package com.jaymoskingdoms.client.mixin.spellengine;

import com.jaymoskingdoms.client.NetRender;
import com.jaymoskingdoms.client.SpellEngineNets;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.spell_engine.client.render.SpellProjectileRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces Rogues &amp; Warriors' static {@code rogues:throw_net} projectile model with Kingdoms' animated 3D weighted
 * rope net ({@link NetRender#submitFlying}).
 */
@Mixin(SpellProjectileRenderer.class)
public abstract class SpellProjectileNetMixin {
	@Inject(method = "submit(Lnet/spell_engine/client/render/SpellProjectileRenderer$State;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$renderThrowNet(SpellProjectileRenderer.State state, PoseStack poseStack,
		SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		if (SpellEngineNets.isThrowNet(state.projectile)) {
			NetRender.submitFlying(poseStack, collector, state.projectile.getDeltaMovement(),
				state.projectile.tickCount + state.tickDelta, state.lightCoords);
			ci.cancel();
		}
	}
}
