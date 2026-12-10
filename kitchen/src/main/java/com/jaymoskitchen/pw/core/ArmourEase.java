package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Plate slows a climb and a vault (Powers' ArmourEase, cut down): without Powers' armour kinds, iron and netherite
 * pieces count as plate, each slot by its share of the load.
 */
public final class ArmourEase {
	public static final float PLATE_CLIMB = 0.3F, PLATE_VAULT = 0.2F, PLATE_SWIM = 0.2F;
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final float[] SHARES = {0.15F, 0.4F, 0.3F, 0.15F};

	private ArmourEase() {
	}

	public static float plateShare(LivingEntity body) {
		float share = 0.0F;
		for (int i = 0; i < SLOTS.length; i++) {
			if (plate(body.getItemBySlot(SLOTS[i]))) {
				share += SHARES[i];
			}
		}
		return share;
	}

	public static float plateEase(LivingEntity body, float cut) {
		return 1.0F - cut * plateShare(body);
	}

	private static boolean plate(ItemStack stack) {
		return stack.is(Items.IRON_HELMET) || stack.is(Items.IRON_CHESTPLATE) || stack.is(Items.IRON_LEGGINGS) || stack.is(Items.IRON_BOOTS)
			|| stack.is(Items.NETHERITE_HELMET) || stack.is(Items.NETHERITE_CHESTPLATE) || stack.is(Items.NETHERITE_LEGGINGS)
			|| stack.is(Items.NETHERITE_BOOTS);
	}

	/** No plate anywhere on the body. */
	public static boolean light(LivingEntity body) {
		return plateShare(body) == 0.0F;
	}
}
