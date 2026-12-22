package com.jaymospowers.power.nanite.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ...nor be put into a placed shulker box by a hopper. */
@Mixin(ShulkerBoxBlockEntity.class)
public abstract class CarryingNanitesBoxMixin {
	@Inject(method = "canPlaceItemThroughFace", at = @At("HEAD"), cancellable = true)
	private void nanotech$notCarryingNanites(final int slot, final ItemStack stack, final Direction direction, final CallbackInfoReturnable<Boolean> cir) {
		if (com.jaymospowers.power.nanite.server.InsideServer.carries(stack)) {
			cir.setReturnValue(false);
		}
	}
}
