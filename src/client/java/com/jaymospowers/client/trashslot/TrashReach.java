package com.jaymospowers.client.trashslot;

import net.blay09.mods.trashslot.client.TrashSlotGuiHandler;
import net.blay09.mods.trashslot.client.gui.TrashSlotComponent;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/**
 * Where Trash Slot takes what you drop. Its own test is the 16x16 slot in the middle of its frame, so the frame's rim, and
 * all of it while another mod's slot check says no first, took nothing (Andy, 2026-12-29: "I had to move all around the
 * center to find it"). With something in hand the whole frame takes it. Only touched for Trash Slot's own slot, so never
 * loaded without it.
 */
public final class TrashReach {
	private static final String SLOT = "net.blay09.mods.trashslot.client.TrashSlotSlot";

	private TrashReach() {
	}

	/** Whether {@code slot} is Trash Slot's (by name: it may not be installed). */
	public static boolean is(@Nullable Slot slot) {
		return slot != null && slot.getClass().getName().equals(SLOT);
	}

	/** Whether ({@code x}, {@code y}) is on Trash Slot's frame as it's drawn now. */
	public static boolean onFrame(double x, double y) {
		TrashSlotComponent trash = TrashSlotGuiHandler.getTrashSlotComponent();
		return trash != null && trash.isVisible() && trash.isInside((int)Math.floor(x), (int)Math.floor(y));
	}
}
