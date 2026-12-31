package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Sidearms;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick (2026-12-09): "searching someone downed or tied works the same way as a body". The search screen of someone
 * downed or hogtied ({@link NpcPockets#open}): their belt (the sidearm worn at the hip, slot 0) shows at once, as what a
 * body wears does; their pockets turn up one at a time, each taking {@link BodySearch#ticks} by how rare it is, sneaking
 * slower. What's turned up can be taken while the rest is searched; each player searches for themselves
 * ({@link BodySearch#searchedBy}). Laid out as a two-row chest's, your inventory below.
 */
public class PocketSearchMenu extends AbstractContainerMenu {
	public static ExtendedMenuType<PocketSearchMenu, Integer> MENU;
	/** Their belt and pockets, and where your own inventory starts. */
	public static final int SIZE = 1 + NpcPockets.SLOTS, INVENTORY_Y = 67;

	private final Container container;
	/** The one searched (both sides; null on the client if they aren't here). */
	public final @Nullable LivingEntity body;
	/** How many pockets have turned up, and how far (per cent) into the next the search is: both sides. */
	private final DataSlot found = DataSlot.standalone(), into = DataSlot.standalone();
	/** Server: who's searching, started sneaking, the time each tick counts for, ticks into the next, when it last ran and next rummages. */
	private @Nullable Player searcher;
	private boolean sneaking;
	private double pace = 1.0;
	private int intoTicks;
	private long lastRun, nextRummage;

	static void register() {
		MENU = Registry.register(BuiltInRegistries.MENU, JaymosKingdoms.id("pocket_search"), new ExtendedMenuType<>(PocketSearchMenu::new, ByteBufCodecs.VAR_INT));
	}

	/** Client side. */
	public PocketSearchMenu(int id, Inventory inventory, Integer bodyId) {
		this(id, inventory, new SimpleContainer(SIZE), inventory.player.level().getEntity(bodyId) instanceof LivingEntity living ? living : null);
	}

	/** Server side. */
	PocketSearchMenu(int id, Inventory inventory, Container belongings, Mob body) {
		this(id, inventory, belongings, (LivingEntity) body);
	}

	private PocketSearchMenu(int id, Inventory inventory, Container container, @Nullable LivingEntity body) {
		super(MENU, id);
		checkContainerSize(container, SIZE);
		this.container = container;
		this.body = body;
		container.startOpen(inventory.player);
		for (int i = 0; i < SIZE; i++) {
			addSlot(new Pocket(container, i, 8 + (i % 9) * 18, 18 + (i / 9) * 18));
		}
		addDataSlot(this.found);
		addDataSlot(this.into);
		addStandardInventorySlots(inventory, 8, INVENTORY_Y);
	}

	/** Server, as it opens: {@code player} goes on from the {@code already}-th pocket they'd turned up, sneaking or not. */
	void beginSearch(Player player, int already, boolean sneaking) {
		this.searcher = player;
		this.sneaking = sneaking;
		this.pace = BodySearch.pace(player) * (sneaking ? BodySearch.SNEAK_SLOW : 1.0);
		this.found.set(Math.min(already, SIZE - 1));
		this.into.set(0);
		this.lastRun = player.level().getGameTime();
		this.nextRummage = this.lastRun;
	}

	/** Always searched (their pockets). */
	public boolean searches() {
		return true;
	}

	/** Whether slot {@code index} has turned up: the belt always; pocket n once n have. Both sides. */
	public boolean turnedUp(int index) {
		return index <= 0 || index >= SIZE || index - 1 < this.found.get();
	}

	/** Whether slot {@code index} is the pocket being searched now. */
	public boolean searchingNow(int index) {
		return index >= 1 && index < SIZE && index - 1 == this.found.get();
	}

	/** How far (0-1) into the pocket being searched now. */
	public float searchProgress() {
		return Math.min(1.0F, this.into.get() / 100.0F);
	}

	@Override
	public void broadcastChanges() {
		if (this.searcher != null && this.body instanceof Mob mob && this.found.get() < SIZE - 1
			&& this.searcher.level() instanceof ServerLevel level) {
			long now = level.getGameTime();
			this.intoTicks += (int) Math.max(0L, Math.min(20L, now - this.lastRun));
			this.lastRun = now;
			if (now >= this.nextRummage && this.searcher instanceof net.minecraft.server.level.ServerPlayer player) {
				this.nextRummage = now + BodySearch.RUMMAGE_EVERY;
				BodySearch.rummage(level, player, mob, this.sneaking);
			}
			while (this.found.get() < SIZE - 1) {
				if (restEmpty()) {
					// (Andy, 2026-12-09: "empty slots at the end of the inventory search should fill instantly")
					this.found.set(SIZE - 1);
					this.into.set(0);
					this.intoTicks = 0;
					BodySearch.setSearchedBy(mob, this.searcher, this.found.get());
					break;
				}
				ItemStack there = this.container.getItem(1 + this.found.get());
				int need = Math.max(1, (int) Math.ceil(BodySearch.ticks(there) * this.pace));
				if (this.intoTicks < need) {
					this.into.set(this.intoTicks * 100 / need);
					break;
				}
				this.intoTicks -= need;
				this.found.set(this.found.get() + 1);
				this.into.set(0);
				BodySearch.found(level, this.searcher, mob, there, this.sneaking);
				BodySearch.setSearchedBy(mob, this.searcher, this.found.get());
			}
		}
		super.broadcastChanges();
	}

	/** Server: whether every pocket still to be searched is empty, so they all turn up at once. */
	private boolean restEmpty() {
		for (int i = 1 + this.found.get(); i < SIZE; i++) {
			if (!this.container.getItem(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean stillValid(Player player) {
		return this.container.stillValid(player);
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
		return super.canTakeItemForPickAll(stack, slot) && (slot.index >= SIZE || turnedUp(slot.index));
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (!slot.hasItem() || !slot.mayPickup(player)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		// (as the chest-like screen it was: out of their pockets into yours, or yours into a pocket already searched)
		if (index < SIZE ? !this.moveItemStackTo(stack, SIZE, this.slots.size(), true) : !slipInto(stack)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		slot.onTake(player, moved);
		return moved;
	}

	/**
	 * Shift-click from your own inventory: as much of {@code stack} as goes into their pockets that have turned up (not the
	 * belt: a weapon goes there by hand), onto a stack of the same first, then into an empty one. Each goes in through the
	 * slot, so it's slipped in ({@link NpcPockets.Belongings#slipIn}). Whether any went.
	 */
	private boolean slipInto(ItemStack stack) {
		int before = stack.getCount();
		for (boolean merge : new boolean[] {true, false}) {
			for (int i = 1; i < SIZE && !stack.isEmpty(); i++) {
				Slot slot = this.slots.get(i);
				if (!slot.isActive() || !slot.mayPlace(stack)) {
					continue;
				}
				ItemStack there = slot.getItem();
				int most = Math.min(slot.getMaxStackSize(stack), stack.getMaxStackSize());
				if (merge) {
					if (there.isEmpty() || !ItemStack.isSameItemSameComponents(there, stack) || there.getCount() >= most) {
						continue;
					}
					ItemStack was = there.copy();
					ItemStack grown = there.copy();
					int n = Math.min(most - there.getCount(), stack.getCount());
					grown.grow(n);
					stack.shrink(n);
					slot.setByPlayer(grown, was);
				} else if (there.isEmpty()) {
					slot.setByPlayer(stack.split(Math.min(most, stack.getCount())), ItemStack.EMPTY);
				}
			}
		}
		return stack.getCount() != before;
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.container.stopOpen(player);
	}

	/** One of their belt or pockets: taken from, or put into as before, once it's turned up. */
	private final class Pocket extends Slot {
		Pocket(Container container, int index, int x, int y) {
			super(container, index, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			// (the belt takes what's worn at the hip: a blade, an axe, a bow or a gun; a pocket takes anything)
			return turnedUp(this.index) && super.mayPlace(stack) && (this.index != 0 || Sidearms.beltable(stack));
		}

		@Override
		public int getMaxStackSize() {
			return this.index == 0 ? 1 : super.getMaxStackSize();
		}

		@Override
		public void setByPlayer(ItemStack stack, ItemStack previous) {
			super.setByPlayer(stack, previous);
			// (slipped into their pocket: kept through their next roll, and yours to take back; on top of a stack of theirs it
			// becomes part of it)
			if (this.container instanceof NpcPockets.Belongings belongings && !stack.isEmpty() && this.index >= 1) {
				belongings.slipIn(this.index, !previous.isEmpty() && ItemStack.isSameItemSameComponents(previous, stack));
			}
		}

		@Override
		public boolean mayPickup(Player player) {
			return super.mayPickup(player) && turnedUp(this.index);
		}

		@Override
		public boolean isActive() {
			// (one still to be searched is drawn covered by the screen, never shown, hovered or taken)
			return turnedUp(this.index);
		}
	}
}
