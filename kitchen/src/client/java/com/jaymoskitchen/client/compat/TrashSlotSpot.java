package com.jaymoskitchen.client.compat;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Trash Slot's slot in the survival inventory sits on the inventory's left edge beside the helmet (Andy, 2026-12-10: "take up
 * that pesky bauble slot on the left of the inventory"), where Trinkets' empty side panel used to be drawn, in Jaymo's Powers'
 * pack and on Vanilla+ alike. Only the starting spot is ours: players can still drag it to another edge, and Trash Slot
 * remembers that. Jaymo's Powers moves its powers tab down below it ({@code PowerInventoryTab}).
 */
public final class TrashSlotSpot {
	private TrashSlotSpot() {
	}

	/** Whether Trash Slot is installed. */
	public static boolean installed() {
		return FabricLoader.getInstance().isModLoaded("trashslot");
	}

	public static void init() {
		if (installed()) {
			TrashSlotLayouts.register();
		}
	}
}
