package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Ticks {@link IItemExtension} items a player wears or has in the off hand; the main hand is ticked by the inventory */
@Mixin(EntityEquipment.class)
public abstract class EntityEquipmentMixin {
  @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;inventoryTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/EquipmentSlot;)V"))
  private void jaymostinkering$inventoryTick(ItemStack stack, Level level, Entity owner, @Nullable EquipmentSlot slot, Operation<Void> original) {
    original.call(stack, level, owner, slot);
    if (slot != null && slot != EquipmentSlot.MAINHAND && owner instanceof Player && stack.getItem() instanceof IItemExtension extension) {
      extension.inventoryTick(stack, level, owner, slot.getIndex(), false);
    }
  }
}
