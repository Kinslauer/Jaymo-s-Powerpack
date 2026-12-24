package com.jaymostinkering.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableCrossbowItem;

/** Loaded tinker crossbows are held up like the game's own */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
  @ModifyReturnValue(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;", at = @At("RETURN"))
  private static ArmPose jaymostinkering$holdCrossbow(ArmPose pose, Avatar avatar, ItemStack stack, InteractionHand hand) {
    if (pose == ArmPose.ITEM && !avatar.isSwinging() && stack.getItem() instanceof ModifiableCrossbowItem && stack.has(TinkerData.CROSSBOW_AMMO)) {
      return ArmPose.CROSSBOW_HOLD;
    }
    return pose;
  }
}
