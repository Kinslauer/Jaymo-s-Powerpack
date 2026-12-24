package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.jaymostinkering.neo.common.CommonHooks;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Asks {@link IItemExtension} items which enchantments may be put on them */
@Mixin(Enchantment.class)
public abstract class EnchantmentMixin {
  @Inject(method = {"canEnchant", "isSupportedItem"}, at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$supports(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
    if (stack.getItem() instanceof IItemExtension extension) {
      cir.setReturnValue(extension.supportsEnchantment(stack, jaymostinkering$holder()));
    }
  }

  /** The registered holder, which knows this enchantment's tags */
  @Unique
  private Holder<Enchantment> jaymostinkering$holder() {
    Enchantment self = (Enchantment) (Object) this;
    HolderLookup.RegistryLookup<Enchantment> lookup = CommonHooks.enchantments();
    if (lookup != null) {
      for (Holder.Reference<Enchantment> holder : lookup.listElements().toList()) {
        if (holder.value() == self) {
          return holder;
        }
      }
    }
    return Holder.direct(self);
  }
}
