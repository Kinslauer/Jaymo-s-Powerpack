package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.StrongBodyLook;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An illager's axe or crossbow in a fist made thicker by Might keeps its own shape (StrongBodyLook#hand). */
@Mixin(IllagerModel.class)
abstract class StrongIllagerHandMixin {
	@Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$strongHand(IllagerRenderState state, HumanoidArm arm, PoseStack poseStack, CallbackInfo ci) {
		StrongBodyLook.hand(state, poseStack);
	}
}
