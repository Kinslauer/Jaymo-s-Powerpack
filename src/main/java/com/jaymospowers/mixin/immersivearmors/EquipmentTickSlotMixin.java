package com.jaymospowers.mixin.immersivearmors;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * An Immersive Armors piece ticked without a slot, while it is the very stack worn, is ticked as worn in the slot it is
 * worn in.
 *
 * <p>The game's {@code ItemStack.inventoryTick} passes a null slot for anything not ticked as worn, and MCA ticks a
 * villager's own inventory that way ({@code UpdatableInventory.update}). That inventory holds the armour the villager
 * wears, the same stacks as its armour slots. Immersive Armors' {@code ExtendedArmorItem.equipmentTick} then finds the stack
 * worn and calls {@code slot.ordinal()} on the null slot, which crashed the server (Deck, 2026-12-06 6:52 PM). Kingdoms
 * dresses its MCA guards and raiders in Immersive Armors sets, so any of them could do it. Skipped cleanly when Immersive
 * Armors is not installed.
 */
@Pseudo
@Mixin(targets = "immersive_armors.item.ExtendedArmorItem", remap = false)
abstract class EquipmentTickSlotMixin {
	@ModifyVariable(method = "equipmentTick", at = @At("HEAD"), argsOnly = true, require = 0)
	private @Nullable EquipmentSlot jaymospowers$wornSlot(@Nullable EquipmentSlot slot, ItemStack stack, Level world,
		LivingEntity entity, @Nullable EquipmentSlot given) {
		if (slot != null) {
			return slot;
		}
		for (EquipmentSlot worn : EquipmentSlot.values()) {
			if (entity.getItemBySlot(worn) == stack) {
				return worn;
			}
		}
		// not worn: Immersive Armors does nothing with the slot then
		return null;
	}
}
