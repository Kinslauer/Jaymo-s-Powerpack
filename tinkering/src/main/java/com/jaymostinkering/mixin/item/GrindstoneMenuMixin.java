package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps grindstones from merging two {@link IItemExtension} items that aren't mended that way */
@Mixin(GrindstoneMenu.class)
public abstract class GrindstoneMenuMixin {
  @Inject(method = "mergeItems", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$repairable(ItemStack input, ItemStack additional, CallbackInfoReturnable<ItemStack> cir) {
    if (input.getItem() instanceof IItemExtension extension && !extension.isRepairable(input)) {
      cir.setReturnValue(ItemStack.EMPTY);
    }
  }
}
