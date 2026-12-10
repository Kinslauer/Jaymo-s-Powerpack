package com.jaymoskitchen.client.compat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.blay09.mods.trashslot.api.event.RegisterTrashSlotContainerLayoutsEvent;
import net.blay09.mods.trashslot.api.layout.Snap;
import net.blay09.mods.trashslot.api.layout.TrashContainerLayout;
import net.blay09.mods.trashslot.api.layout.TrashSlotAvailability;
import net.blay09.mods.trashslot.api.layout.TrashSlotContainerContext;
import net.blay09.mods.trashslot.client.TrashContainerLayoutManager;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;

/**
 * Trash Slot's own code, reached only when it's installed ({@link TrashSlotSpot}). Trash Slot reads each screen's layout from
 * its data, then lets mods register their own: here the inventory's layout is wrapped so its starting snap is the left edge's
 * top spot ({@value #SPOT}), its other snaps and bounds as Trash Slot made them.
 */
final class TrashSlotLayouts {
	/** The snap the slot starts on: the left edge, level with the helmet. */
	static final String SPOT = "left_top";

	private TrashSlotLayouts() {
	}

	static void register() {
		RegisterTrashSlotContainerLayoutsEvent.EVENT.register(event -> {
			// the data layouts are in by now; the inventory's is wrapped, not replaced
			TrashContainerLayout inventory = TrashContainerLayoutManager.getLayout(TrashContainerLayoutManager.INVENTORY_LAYOUT);
			event.registerLayout(TrashContainerLayoutManager.INVENTORY_LAYOUT, new Beside(inventory));
		});
	}

	/** {@code base} with its starting snap moved to {@link #SPOT} (left as it was if the layout has no such snap). */
	private record Beside(TrashContainerLayout base) implements TrashContainerLayout {
		@Override
		public List<Rect2i> getAllBounds(TrashSlotContainerContext context) {
			return this.base.getAllBounds(context);
		}

		@Override
		public Optional<Rect2i> getBounds(TrashSlotContainerContext context, Identifier identifier) {
			return this.base.getBounds(context, identifier);
		}

		@Override
		public Optional<Snap> getSnap(TrashSlotContainerContext context, Identifier identifier) {
			return this.base.getSnap(context, identifier);
		}

		@Override
		public Map<Identifier, Snap> getSnaps(TrashSlotContainerContext context) {
			return this.base.getSnaps(context);
		}

		@Override
		public Optional<Snap> getDefaultSnap(TrashSlotContainerContext context) {
			// matched by name alone: the data's snap names carry no fixed namespace
			for (Map.Entry<Identifier, Snap> e : this.base.getSnaps(context).entrySet()) {
				if (e.getKey().getPath().equals(SPOT)) {
					return Optional.of(e.getValue());
				}
			}
			return this.base.getDefaultSnap(context);
		}

		@Override
		public TrashSlotAvailability getAvailability() {
			return this.base.getAvailability();
		}
	}
}
