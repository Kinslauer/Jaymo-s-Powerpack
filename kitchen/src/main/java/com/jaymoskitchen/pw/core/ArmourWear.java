package com.jaymoskitchen.pw.core;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

/**
 * What the combat asks of Powers' armour wear, in Kitchen's port: Vanilla+ keeps vanilla durability (no wear of Powers'
 * own), so a piece is broken only when vanilla says so.
 */
public final class ArmourWear {
	private ArmourWear() {
	}

	/** A worn armour piece that takes damage (not an elytra). */
	public static boolean armour(ItemStack stack) {
		if (stack.isEmpty() || !stack.isDamageableItem() || stack.has(DataComponents.GLIDER)) {
			return false;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
	}

	public static boolean applies(ItemStack stack) {
		return armour(stack);
	}

	public static boolean broken(ItemStack stack) {
		return armour(stack) && stack.isBroken();
	}
}
