package com.wope.armorrebalance.core.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.wope.armorrebalance.core.client.Hands;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * First-person Model draws one's whole body in one's own view, arms and all, and then keeps the hands in front of the eye away. While
 * those are ours to draw they stay, and the body's arms go. Applies only if that mod is there.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
abstract class WholeBodyMixin {
   @ModifyReturnValue(
      method = "showVanillaHands(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), remap = false, require = 0
   )
   private boolean darkscythe$hands(boolean shown, ItemStack main, ItemStack off) {
      return shown || Hands.take();
   }

   @ModifyReturnValue(
      method = "hideArmsAndItems(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
      at = @At("RETURN"), remap = false, require = 0
   )
   private boolean darkscythe$arms(boolean hidden, LivingEntity entity, ItemStack main, ItemStack off) {
      return hidden || entity == Minecraft.getInstance().player && Hands.take();
   }
}
