package com.jaymostinkering.neo.common.extensions;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * Items that hide parts of their own tooltip, as NeoForge's default tooltip hide flags: the parts are added to the
 * stack's tooltip display when the tooltip is built, see {@code ItemStackTooltipHidingMixin}.
 */
public interface ITooltipHidingItem {
  /** Components whose tooltip lines are hidden for this stack right now */
  Set<DataComponentType<?>> getHiddenTooltipParts(ItemStack stack);
}
