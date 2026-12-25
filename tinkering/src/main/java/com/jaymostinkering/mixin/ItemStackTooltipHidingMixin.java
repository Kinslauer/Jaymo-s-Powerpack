package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.extensions.ITooltipHidingItem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Hides the tooltip parts an {@link ITooltipHidingItem} asks to hide */
@Mixin(ItemStack.class)
public abstract class ItemStackTooltipHidingMixin {
  @ModifyVariable(method = "getTooltipLines", at = @At("STORE"), ordinal = 0)
  private TooltipDisplay jaymostinkering$hideParts(TooltipDisplay display) {
    ItemStack self = (ItemStack) (Object) this;
    if (self.getItem() instanceof ITooltipHidingItem item) {
      for (DataComponentType<?> type : item.getHiddenTooltipParts(self)) {
        display = display.withHidden(type, true);
      }
    }
    return display;
  }
}
