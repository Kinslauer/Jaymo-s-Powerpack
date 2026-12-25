package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Answers Fabric's questions about held item animations from an {@link IItemExtension} item */
@Mixin(Item.class)
public abstract class ItemAnimationMixin implements FabricItem {
  @Override
  public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
    if (this instanceof IItemExtension extension) {
      return extension.shouldCauseReequipAnimation(oldStack, newStack, false);
    }
    return FabricItem.super.allowComponentsUpdateAnimation(player, hand, oldStack, newStack);
  }

  @Override
  public boolean allowContinuingBlockBreaking(Player player, ItemStack oldStack, ItemStack newStack) {
    if (this instanceof IItemExtension extension) {
      return !extension.shouldCauseBlockBreakReset(oldStack, newStack);
    }
    return FabricItem.super.allowContinuingBlockBreaking(player, oldStack, newStack);
  }
}
