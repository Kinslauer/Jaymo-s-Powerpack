package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Ticks {@link IItemExtension} items in the inventory on both sides with their slot, and spares them when picking a block */
@Mixin(Inventory.class)
public abstract class InventoryMixin {
  @Shadow @Final
  public Player player;

  @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;inventoryTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/EquipmentSlot;)V"))
  private void jaymostinkering$inventoryTick(ItemStack stack, Level level, Entity owner, @Nullable EquipmentSlot slot, Operation<Void> original, @Local int index) {
    original.call(stack, level, owner, slot);
    if (stack.getItem() instanceof IItemExtension extension) {
      extension.inventoryTick(stack, level, owner, index, slot == EquipmentSlot.MAINHAND);
    }
  }

  @WrapOperation(method = "getSuitableHotbarSlot", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isEnchanted()Z"))
  private boolean jaymostinkering$replaceable(ItemStack stack, Operation<Boolean> original, @Local(ordinal = 1) int index) {
    return stack.getItem() instanceof IItemExtension extension ? extension.isNotReplaceableByPickAction(stack, player, index) : original.call(stack);
  }
}
