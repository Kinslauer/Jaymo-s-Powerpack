package com.jaymospowers.client.baubles.trinkets;

import com.jaymospowers.client.baubles.BaublesScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Trinkets rejects unrelated slots while its helmet popup is open. Trash Slot calls this same slot
 * test through Balm. Use the screen's own rectangle test before the popup can veto either panel. */
@Mixin(value = AbstractContainerScreen.class, priority = 1100)
abstract class WornSlotHoverMixin {
	@Shadow
	protected abstract boolean isHovering(int left, int top, int width, int height, double x, double y);

	@Inject(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$panelSlot(Slot slot, double x, double y, CallbackInfoReturnable<Boolean> cir) {
		if (slot != null && ((Object)this instanceof BaublesScreen
			|| slot.getClass().getName().equals("net.blay09.mods.trashslot.client.TrashSlotSlot"))) {
			cir.setReturnValue(this.isHovering(slot.x, slot.y, 16, 16, x, y));
		}
	}
}
