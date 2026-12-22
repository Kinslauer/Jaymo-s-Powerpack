package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Nanites item carrying things (see InsideServer.carry) can't go into a bundle. */
@Mixin(BundleContents.class)
public abstract class CarryingNanitesBundleMixin {
	@Inject(method = "canItemBeInBundle", at = @At("HEAD"), cancellable = true)
	private static void nanotech$notCarryingNanites(final ItemStack stack, final CallbackInfoReturnable<Boolean> cir) {
		if (com.jaymospowers.power.nanite.server.InsideServer.carries(stack)) {
			cir.setReturnValue(false);
		}
	}
}
