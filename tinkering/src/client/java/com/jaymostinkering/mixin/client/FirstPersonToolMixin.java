package com.jaymostinkering.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import slimeknights.tconstruct.library.client.item.ToolHandTransforms;

/** Holds tinker tools in the first person: drawn at the speed of the tool, and turned for tools being drawn diagonally */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonToolMixin {
  @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemUseAnimation;hasCustomArmTransform()Z"))
  private boolean jaymostinkering$useTool(
    ItemUseAnimation animation, Operation<Boolean> original,
    @Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack poseStack, @Local(argsOnly = true) InteractionHand hand,
    @Local(argsOnly = true) FirstPersonHandsAndItemsRenderState state,
    @Local(argsOnly = true, ordinal = 0) float partialTicks, @Local(argsOnly = true, ordinal = 3) float inverseArmHeight,
    @Local HumanoidArm arm, @Local LocalRef<ItemUseAnimation> animationRef
  ) {
    if (ToolHandTransforms.isTool(stack)) {
      int duration = hand == InteractionHand.MAIN_HAND ? state.mainHandUseDuration : state.offHandUseDuration;
      float timeHeld = duration - (state.useItemRemainingTicks - partialTicks + 1);
      if (ToolHandTransforms.applyUse(animation, stack, poseStack, arm, inverseArmHeight, timeHeld)) {
        // the tool is where it belongs, so the game has nothing left to do
        animationRef.set(ItemUseAnimation.NONE);
        return true;
      }
    }
    return original.call(animation);
  }

  @ModifyExpressionValue(method = "submitArmWithItem", at = @At(value = "CONSTANT", args = "floatValue=65.0"))
  private float jaymostinkering$spinTool(float angle, @Local(argsOnly = true) ItemStack stack) {
    // a trident is drawn upright, tools are diagonal
    return ToolHandTransforms.isTool(stack) ? 105 : angle;
  }
}
