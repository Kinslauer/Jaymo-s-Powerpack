package com.jaymoskingdoms.mixin.gritshell;

import com.jaymoskingdoms.gritshell.Mudding;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A slot of your own inventory that the gritshell's mud mucked up ({@link Mudding}) can't be taken from or put into. */
@Mixin(Slot.class)
abstract class MuddySlotMixin {
	@Shadow
	@Final
	public Container container;

	@Shadow
	public abstract int getContainerSlot();

	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$muddyPickup(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (this.container instanceof Inventory inventory && inventory.player == player && Mudding.slotMucky(player, this.getContainerSlot())) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$muddyPlace(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (this.container instanceof Inventory inventory && Mudding.slotMucky(inventory.player, this.getContainerSlot())) {
			cir.setReturnValue(false);
		}
	}
}
