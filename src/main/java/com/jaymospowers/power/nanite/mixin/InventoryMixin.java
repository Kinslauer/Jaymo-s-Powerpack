package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nano tools: while your empty hand is a tool, the slot it's in counts as taken. Things you pick up
 * (or that come back to you, like what's left in the crafting grid) go into some other slot, so walking
 * over an item mid-fight doesn't put it in your hand and switch the tool off. If that's the only free
 * slot, it stays on the ground, the same as if your hand were holding something.
 */
@Mixin(Inventory.class)
public abstract class InventoryMixin {
	@Shadow
	@Final
	public Player player;

	@Shadow
	@Final
	private NonNullList<ItemStack> items;

	@Shadow
	public abstract int getSelectedSlot();

	@WrapOperation(
		method = {"addResource(Lnet/minecraft/world/item/ItemStack;)I", "add(ILnet/minecraft/world/item/ItemStack;)Z",
			"placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)V"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;getFreeSlot()I")
	)
	private int nanotech$keepToolHandFree(final Inventory inventory, final Operation<Integer> original) {
		final int slot = original.call(inventory);
		final int hand = this.getSelectedSlot();
		if (slot != hand || !NanoTools.on(this.player)) {
			return slot;
		}
		for (int i = 0; i < this.items.size(); i++) {
			if (i != hand && this.items.get(i).isEmpty()) {
				return i;
			}
		}
		return -1;
	}
}
