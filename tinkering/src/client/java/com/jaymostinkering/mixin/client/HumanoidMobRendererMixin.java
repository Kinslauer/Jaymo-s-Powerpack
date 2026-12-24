package com.jaymostinkering.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableCrossbowItem;

/** Arms wind a tinker crossbow at the speed it is drawn */
@Mixin(HumanoidMobRenderer.class)
public abstract class HumanoidMobRendererMixin {
  @ModifyExpressionValue(method = "extractHumanoidRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/CrossbowItem;getChargeDuration(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)I"))
  private static int jaymostinkering$drawtime(int duration, @Local(argsOnly = true) LivingEntity entity) {
    ItemStack stack = entity.getUseItem();
    return stack.getItem() instanceof ModifiableCrossbowItem ? Math.max(1, stack.getOrDefault(TinkerData.DRAWTIME, duration)) : duration;
  }
}
