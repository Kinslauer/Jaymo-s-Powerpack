package com.jaymoskitchen.pw.baubles;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * Stand-in for Powers' bauble slots: Kitchen has none, so a bauble counts as worn while you carry it anywhere in your
 * inventory (the traceur gloves).
 */
public final class Baubles {
	public enum Kind {
		AMULET, RING, BELT, HEAD, BODY, CHARM, WRIST, HANDS
	}

	private Baubles() {
	}

	public static boolean wears(Player player, Item item) {
		return item != null && player.getInventory().contains(stack -> stack.is(item));
	}
}
