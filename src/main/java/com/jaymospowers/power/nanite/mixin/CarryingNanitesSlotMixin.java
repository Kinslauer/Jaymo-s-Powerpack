package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Nanites item carrying things (see InsideServer.carry) can't go into a shulker box, as a shulker box can't. */
@Mixin(ShulkerBoxSlot.class)
public abstract class CarryingNanitesSlotMixin {
	@Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
	private void nanotech$notCarryingNanites(final ItemStack stack, final CallbackInfoReturnable<Boolean> cir) {
		if (com.jaymospowers.power.nanite.server.InsideServer.carries(stack)) {
			cir.setReturnValue(false);
		}
	}
}
