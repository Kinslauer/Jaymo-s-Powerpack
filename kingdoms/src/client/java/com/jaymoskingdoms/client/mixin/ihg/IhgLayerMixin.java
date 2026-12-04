package com.jaymoskingdoms.client.mixin.ihg;

import com.mojang.blaze3d.vertex.PoseStack;
import de.immersivehairgrowth.client.HairLayer;
import net.conczin.mca.client.render.VillagerStateHolder;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Hair Growth's own hair layer stays off a player drawn with MCA's look: the hair is drawn on MCA's hair layer
 * there ({@code IhgMcaHairMixin}), so it isn't drawn twice. A player on a plain skin keeps the mod's own.
 */
@Mixin(HairLayer.class)
abstract class IhgLayerMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
		at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$onMca(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot,
		CallbackInfo ci) {
		if (state instanceof VillagerStateHolder holder && holder.mca$isVillagerRendererActive()) {
			ci.cancel();
		}
	}
}
