package com.jaymospowers.client.baubles.trinkets;

import com.jaymospowers.client.baubles.BaublesScreen;
import com.jaymospowers.client.trashslot.TrashReach;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Trinkets rejects unrelated slots while one of its groups is open, in this slot test. Trash Slot calls the same test
 * through Balm. The whole test is wrapped, Trinkets' own check inside it included, so that check can't answer first for
 * either panel (as an inject at the head of the method it ran after Trinkets' and never got a say). With something in hand
 * all of Trash Slot's frame counts ({@link TrashReach}); empty-handed only its slot does, so the rim can still be dragged.
 */
@Mixin(AbstractContainerScreen.class)
abstract class WornSlotHoverMixin {
	@Shadow
	protected abstract boolean isHovering(int left, int top, int width, int height, double x, double y);

	@Shadow
	@Final
	protected AbstractContainerMenu menu;

	@WrapMethod(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z")
	private boolean jaymospowers$panelSlot(Slot slot, double x, double y, Operation<Boolean> original) {
		boolean trash = TrashReach.is(slot);
		if (trash && !this.menu.getCarried().isEmpty()) {
			return TrashReach.onFrame(x, y);
		}
		if (trash || slot != null && (Object)this instanceof BaublesScreen) {
			return this.isHovering(slot.x, slot.y, 16, 16, x, y);
		}
		return original.call(slot, x, y);
	}
}
