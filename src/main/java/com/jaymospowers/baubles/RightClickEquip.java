package com.jaymospowers.baubles;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Andy (2026-12-17): "right clicking equippables in the inventory screen should equip them". A right-click with nothing on
 * the cursor, on something you can wear in your pack, hotbar or off hand, in the survival inventory or the bauble screen,
 * puts one of it on instead of picking up half the stack:
 * <ul>
 * <li>a harness piece goes in its own place of Jaymo's Kingdoms' harness, as shift-click puts it ({@code HarnessQuickEquip});</li>
 * <li>a bauble goes in a free bauble slot that takes it ({@link BaublesQuickEquip#rightClick}), lanterns and other
 * placeable blocks included (shift-click leaves those to sorting), and the screen stays as it is;</li>
 * <li>armour, an elytra, a carved pumpkin or a head goes in its armour slot, and a shield in the off hand; a lone piece
 * swaps with what was worn there, which comes back into the slot it came from.</li>
 * </ul>
 * In that order, the order shift-click tries them in. Nothing that would go on stays where it is and a right-click does
 * what it always did. A short line says when every bauble slot that takes it is full, as for shift-click.
 *
 * <p>The client runs the same click first: moves within the menu (armour, the bauble screen's own slots) it makes as the
 * server will; the survival inventory's baubles and the harness change on the server alone, the client only holding back
 * its own half-stack pickup, and they sync back as they do for shift-click.
 */
public final class RightClickEquip {
	/** The off hand's place in the player's {@link Inventory}. */
	private static final int OFFHAND = Inventory.SLOT_OFFHAND;

	private RightClickEquip() {
	}

	/** {@code AbstractContainerMenu.clicked} ({@code mixin.RightClickEquipMixin}): true when the click put something on, or will. */
	public static boolean clicked(AbstractContainerMenu menu, int index, int button, ContainerInput input, Player player) {
		if (input != ContainerInput.PICKUP || button != 1 || !(menu instanceof InventoryMenu || menu instanceof BaublesMenu)
			|| !menu.getCarried().isEmpty() || !menu.isValidSlotIndex(index) || index < 0 || player.isSpectator()) {
			return false;
		}
		Slot slot = menu.getSlot(index);
		ItemStack stack = slot.getItem();
		// (only what is carried: the pack, the hotbar and the off hand, not what is already worn or the crafting grid)
		if (stack.isEmpty() || slot.container != player.getInventory() || !carried(slot.getContainerSlot()) || !slot.mayPickup(player)) {
			return false;
		}
		if (KingdomsCompat.quickEquipHarness(player, slot)) {
			return true;
		}
		if (menu instanceof BaublesMenu baubles ? baubles.wearFrom(slot) : BaublesQuickEquip.rightClick(player, slot)) {
			return true;
		}
		return wearInPlace(menu, slot, player);
	}

	/** Whether {@code at} (a place in the player's {@link Inventory}) is the pack, the hotbar or the off hand. */
	private static boolean carried(int at) {
		return at >= 0 && at < Inventory.INVENTORY_SIZE || at == OFFHAND;
	}

	/** Armour (and the like) into its armour slot, a shield into the off hand: one of a stack, or a lone piece swapped. */
	private static boolean wearInPlace(AbstractContainerMenu menu, Slot from, Player player) {
		ItemStack stack = from.getItem();
		EquipmentSlot place = player.getEquipmentSlotForItem(stack);
		int at;
		if (place.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
			at = place.getIndex(Inventory.INVENTORY_SIZE);
		} else if (place == EquipmentSlot.OFFHAND && from.getContainerSlot() != OFFHAND) {
			at = OFFHAND;
		} else {
			return false;
		}
		Slot to = null;
		for (Slot s : menu.slots) {
			if (s.container == player.getInventory() && s.getContainerSlot() == at) {
				to = s;
				break;
			}
		}
		if (to == null || !to.mayPlace(stack)) {
			return false;
		}
		if (!to.hasItem()) {
			to.setByPlayer(stack.split(1));
			from.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
			return true;
		}
		// (what is worn comes off into the slot the new piece came from, so only a lone piece swaps)
		if (stack.getCount() != 1 || !to.mayPickup(player)) {
			return false;
		}
		ItemStack worn = to.getItem();
		if (!from.mayPlace(worn)) {
			return false;
		}
		to.setByPlayer(stack);
		from.setByPlayer(worn);
		return true;
	}
}
