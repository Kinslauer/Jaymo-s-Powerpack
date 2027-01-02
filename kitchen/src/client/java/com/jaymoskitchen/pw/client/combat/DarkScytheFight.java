package com.jaymoskitchen.pw.client.combat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Dark Scythe (ports/dark-scythe) has blows of its own, and so do bare hands in the Suit of Death: while either is
 * out, combat mode stands aside, as both would answer the same click. So it does on the giant's shoulder, whatever is
 * in hand: a click is his. Told by name, so nothing is needed of the mod.
 */
public final class DarkScytheFight {
	private static final String MOD = "darkscythe";
	private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private DarkScytheFight() {
	}

	/** Whether the next blow of {@code player} is the scythe's own, the suit's, or the giant's. */
	public static boolean fights(Player player) {
		if (player.getVehicle() != null && BuiltInRegistries.ENTITY_TYPE.getKey(player.getVehicle().getType()).getNamespace().equals(MOD)) {
			return true;
		}
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty()) {
			return ours(main);
		}
		for (EquipmentSlot slot : WORN) {
			if (ours(player.getItemBySlot(slot))) {
				return true;
			}
		}
		return false;
	}

	private static boolean ours(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(MOD);
	}
}
