package com.jaymoskitchen.pw.fishing;

import com.jaymoskitchen.pw.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * The tackle box, open ({@link TackleBox}): four places that are the rod itself (what's on its hook, its hook, its line, its
 * float), and the box's two trays under them. The rod's places read and write the rod in the player's own pack, so there is
 * nothing to put back when the box is closed.
 */
public class TackleBoxMenu extends AbstractContainerMenu {
	public static MenuType<TackleBoxMenu> TYPE;
	/** The rod's places, then the trays from {@link #TRAYS}, then the player's own slots. */
	public static final int BAIT = 0, HOOK = 1, LINE = 2, FLOAT = 3, TRAYS = 4, PACK = TRAYS + TackleBox.HOLDS;
	/** Where they are on the screen. */
	public static final int[] ON_ROD_X = {62, 84, 106, 128};
	public static final int ON_ROD_Y = 20, TRAYS_Y = 48, INVENTORY_Y = 98;

	private final Container trays;
	private final Player player;
	/** The player's slot that holds the open box (the off hand's too), or -1 in the player's own game, which leaves it to the server. */
	private final int boxAt;

	static void init() {
		TYPE = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("tackle_box"), new MenuType<>(TackleBoxMenu::new, FeatureFlags.VANILLA_SET));
	}

	/** Client side: the rod's places are filled by what the server sends. */
	public TackleBoxMenu(int id, Inventory inventory) {
		this(id, inventory, new SimpleContainer(TackleBox.HOLDS), new SimpleContainer(TRAYS), -1);
	}

	TackleBoxMenu(int id, Inventory inventory, Trays trays) {
		this(id, inventory, trays, new OnRod(inventory.player), trays.hand == InteractionHand.MAIN_HAND ? inventory.getSelectedSlot() : Inventory.SLOT_OFFHAND);
	}

	private TackleBoxMenu(int id, Inventory inventory, Container trays, Container onRod, int boxAt) {
		super(TYPE, id);
		this.trays = trays;
		this.player = inventory.player;
		this.boxAt = boxAt;
		for (int i = 0; i < TRAYS; i++) {
			this.addSlot(new RodSlot(onRod, i, ON_ROD_X[i], ON_ROD_Y));
		}
		for (int row = 0; row < 2; row++) {
			for (int col = 0; col < 9; col++) {
				this.addSlot(new Slot(trays, col + row * 9, 8 + col * 18, TRAYS_Y + row * 18) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return TackleBox.fits(stack);
					}
				});
			}
		}
		this.addStandardInventorySlots(inventory, 8, INVENTORY_Y);
	}

	/** One of the rod's places: there while there's a rod to hand, and changed only with its line out of the water. */
	private final class RodSlot extends Slot {
		private final int place;

		RodSlot(Container onRod, int place, int x, int y) {
			super(onRod, place, x, y);
			this.place = place;
		}

		@Override
		public boolean isActive() {
			return !TackleBox.rod(TackleBoxMenu.this.player).isEmpty();
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			ItemStack rod = TackleBox.rod(TackleBoxMenu.this.player);
			return !rod.isEmpty() && TackleBoxMenu.this.player.fishing == null && goes(rod, this.place, stack);
		}

		@Override
		public boolean mayPickup(Player player) {
			return player.fishing == null && this.isActive();
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	/** Whether {@code stack} can go in the rod's place {@code place}. */
	static boolean goes(ItemStack rod, int place, ItemStack stack) {
		return switch (place) {
			case BAIT -> HookBait.fits(rod, stack);
			case HOOK -> stack.is(FishTackle.BARBED_HOOK);
			case LINE -> TackleBox.line(stack) != FishTackle.NO_LINE;
			default -> stack.has(DataComponents.DYE);
		};
	}

	/** What is in the rod's place {@code place}, as an item. */
	static ItemStack on(ItemStack rod, int place) {
		if (rod.isEmpty()) {
			return ItemStack.EMPTY;
		}
		FishTackle.Fit fit = FishTackle.fit(rod);
		Item item = switch (place) {
			case BAIT -> rod.has(HookBait.BAIT) ? BuiltInRegistries.ITEM.getOptional(rod.get(HookBait.BAIT)).orElse(null) : null;
			case HOOK -> fit.hook() == FishTackle.BARBED ? FishTackle.BARBED_HOOK : null;
			case LINE -> TackleBox.lineItem(fit.line());
			default -> FishTackle.bead(fit);
		};
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	/** Puts {@code stack} (or nothing) in the rod's place {@code place}. */
	static void put(ItemStack rod, int place, ItemStack stack) {
		if (rod.isEmpty()) {
			return;
		}
		if (place == BAIT) {
			if (stack.isEmpty()) {
				rod.remove(HookBait.BAIT);
			} else {
				rod.set(HookBait.BAIT, BuiltInRegistries.ITEM.getKey(stack.getItem()));
			}
			return;
		}
		FishTackle.Fit was = FishTackle.fit(rod);
		FishTackle.Fit now = switch (place) {
			case HOOK -> new FishTackle.Fit(stack.isEmpty() ? FishTackle.NO_HOOK : FishTackle.BARBED, was.line(), was.bead());
			case LINE -> new FishTackle.Fit(was.hook(), TackleBox.line(stack), was.bead());
			default -> new FishTackle.Fit(was.hook(), was.line(), stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		};
		if (now.isNone()) {
			rod.remove(FishTackle.FIT);
		} else {
			rod.set(FishTackle.FIT, now);
		}
	}

	/** The rod's own places as a container: it holds nothing itself, the rod does. */
	private static final class OnRod extends SimpleContainer {
		private final Player player;

		OnRod(Player player) {
			super(TRAYS);
			this.player = player;
		}

		@Override
		public ItemStack getItem(int place) {
			return on(TackleBox.rod(this.player), place);
		}

		@Override
		public ItemStack removeItem(int place, int count) {
			return count <= 0 ? ItemStack.EMPTY : this.removeItemNoUpdate(place);
		}

		@Override
		public ItemStack removeItemNoUpdate(int place) {
			ItemStack was = this.getItem(place);
			if (!was.isEmpty()) {
				put(TackleBox.rod(this.player), place, ItemStack.EMPTY);
			}
			return was;
		}

		@Override
		public void setItem(int place, ItemStack stack) {
			put(TackleBox.rod(this.player), place, stack);
		}

		@Override
		public boolean isEmpty() {
			for (int i = 0; i < TRAYS; i++) {
				if (!this.getItem(i).isEmpty()) {
					return false;
				}
			}
			return true;
		}
	}

	/** The box in a player's hand, opened: a view onto its trays, written back into the box on every change. */
	static final class Trays extends SimpleContainer {
		private final ItemStack box;
		final InteractionHand hand;

		Trays(ItemStack box, InteractionHand hand) {
			super(TackleBox.HOLDS);
			this.box = box;
			this.hand = hand;
			box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(this.getItems());
		}

		@Override
		public void setChanged() {
			super.setChanged();
			this.box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(this.getItems()));
		}

		@Override
		public boolean stillValid(Player player) {
			return player.getItemInHand(this.hand) == this.box;
		}

		@Override
		public void stopOpen(ContainerUser user) {
			this.setChanged();
		}
	}

	@Override
	public void clicked(int slot, int button, ContainerInput input, Player player) {
		// the open box itself stays where it is
		if (this.boxAt >= 0 && (input == ContainerInput.SWAP && button == this.boxAt
			|| slot >= PACK && slot < this.slots.size() && this.slots.get(slot).getItem() == player.getInventory().getItem(this.boxAt))) {
			return;
		}
		if (slot >= 0 && slot < TRAYS && input == ContainerInput.PICKUP && this.getCarried().getCount() > 1) {
			// a whole stack held over something on the rod: one goes on, and what was there goes back in the box
			Slot place = this.slots.get(slot);
			ItemStack was = place.getItem();
			if (!was.isEmpty() && place.mayPickup(player) && place.mayPlace(this.getCarried()) && !ItemStack.isSameItem(was, this.getCarried())) {
				place.setByPlayer(this.getCarried().split(1));
				if (!this.moveItemStackTo(was, TRAYS, this.slots.size(), false) && !player.level().isClientSide()) {
					player.drop(was, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				return;
			}
		}
		super.clicked(slot, button, input, player);
	}

	@Override
	public boolean stillValid(Player player) {
		return this.trays.stillValid(player);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		if (!player.level().isClientSide()) {
			this.trays.stopOpen(player);
		}
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (!slot.hasItem() || !slot.mayPickup(player)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		if (index < TRAYS) {
			// off the rod: back into the trays, else the pack
			if (!this.moveItemStackTo(stack, TRAYS, this.slots.size(), false)) {
				return ItemStack.EMPTY;
			}
		} else if (index < PACK) {
			// out of the trays: onto the rod where its place is bare, else the pack
			if (!this.toRod(slot, stack) && !this.moveItemStackTo(stack, PACK, this.slots.size(), true)) {
				return ItemStack.EMPTY;
			}
		} else if (!TackleBox.fits(stack) || !this.moveItemStackTo(stack, TRAYS, PACK, false)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		// (once is enough: a stack isn't walked on to the next place)
		return index >= TRAYS && index < PACK || stack.getCount() == moved.getCount() ? ItemStack.EMPTY : moved;
	}

	/** Puts one of {@code stack} on the rod, if it has a bare place for it. */
	private boolean toRod(Slot from, ItemStack stack) {
		for (int i = 0; i < TRAYS; i++) {
			Slot place = this.slots.get(i);
			if (!place.hasItem() && place.isActive() && place.mayPlace(stack)) {
				place.setByPlayer(stack.split(1));
				return true;
			}
		}
		return false;
	}
}
