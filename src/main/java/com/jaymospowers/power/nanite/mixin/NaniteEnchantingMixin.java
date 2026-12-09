package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nanites are enchanted one at a time at an enchanting table, never a whole stack for the price of one. */
@Mixin(ItemStack.class)
public abstract class NaniteEnchantingMixin {
	@Inject(method = "isEnchantable", at = @At("RETURN"), cancellable = true)
	private void nanotech$oneAtATime(final CallbackInfoReturnable<Boolean> cir) {
		final ItemStack self = (ItemStack) (Object) this;
		if (cir.getReturnValueZ() && self.getCount() > 1 && self.is(NanoItems.NANITES)) {
			cir.setReturnValue(false);
		}
	}
}
