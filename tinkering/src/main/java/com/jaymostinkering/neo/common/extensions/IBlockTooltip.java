package com.jaymostinkering.neo.common.extensions;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/**
 * A block that adds lines to its item's tooltip. 26.3 blocks no longer get a tooltip hook, so
 * {@code ItemTooltipMixin} calls this for any {@code BlockItem} whose block has it.
 */
public interface IBlockTooltip {
  void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag);
}
