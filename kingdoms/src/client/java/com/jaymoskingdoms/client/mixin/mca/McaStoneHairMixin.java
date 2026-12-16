package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.StoneLook;
import com.mojang.blaze3d.vertex.PoseStack;
import net.conczin.mca.client.render.layer.HairLayer;
import net.conczin.mca.client.render.layer.VillagerLayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (Andy's pick, 2026-12-11: "Stoneborn hair hidden") A Stoneborn's head is stone: the crown stones take the place of hair,
 * so MCA's hair layer draws nothing on one ({@link StoneLook}). Immersive Hair Growth's hair is drawn from the same layer
 * and goes with it.
 */
@Mixin(VillagerLayer.class)
abstract class McaStoneHairMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$stoneHead(PoseStack pose, SubmitNodeCollector collector, int light, HumanoidRenderState state, float yRot,
		float xRot, CallbackInfo ci) {
		if ((Object)this instanceof HairLayer<?, ?> && StoneLook.hidesHair(state)) {
			ci.cancel();
		}
	}
}
