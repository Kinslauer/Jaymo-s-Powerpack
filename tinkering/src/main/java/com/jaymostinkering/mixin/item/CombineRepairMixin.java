package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps anvils from merging two {@link IItemExtension} items that aren't mended that way */
@Mixin(AnvilMenu.class)
public abstract class CombineRepairMixin {
  @WrapOperation(method = "createResult", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isDamageableItem()Z"))
  private boolean jaymostinkering$repairable(ItemStack stack, Operation<Boolean> original) {
    return original.call(stack) && (!(stack.getItem() instanceof IItemExtension extension) || extension.isRepairable(stack));
  }
}
