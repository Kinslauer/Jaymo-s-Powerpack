package com.jaymostinkering.mixin.client;

import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import slimeknights.tconstruct.library.client.armor.TinkerArmorRenderer;

/** A cape hangs clear of tinker chestplates and gives way to their wings, as it does with the game's own */
@Mixin(CapeLayer.class)
public abstract class CapeLayerMixin {
  @Inject(method = "hasLayer", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$tinkerArmor(ItemStack stack, LayerType type, CallbackInfoReturnable<Boolean> cir) {
    if (TinkerArmorRenderer.get(stack) != null) {
      cir.setReturnValue(type == LayerType.WINGS ? TinkerArmorRenderer.hasWings(stack) : type == LayerType.HUMANOID);
    }
  }
}
