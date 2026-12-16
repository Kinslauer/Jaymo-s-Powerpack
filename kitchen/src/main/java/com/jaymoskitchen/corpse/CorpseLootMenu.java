package com.jaymoskitchen.corpse;

import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-20): "a screen that opens like a chest when you loot enemies". A body's loot screen
 * ({@link CorpseEntity#openLoot}): its armour down the left as the inventory's are, the body itself drawn beside it (the
 * screen draws it), its held things and any body armour beside that, its pockets on the right, and your inventory below.
 * Everything on the body can be taken, a slot at a time or shift-clicked. Andy (2026-12-16): "you should be able to put
 * items back into corpse inventories": things go back on it too, dropped in a slot that has turned up or shift-clicked
 * from your inventory ({@link #putOn}), where the body takes them ({@link CorpseLoot#canPlaceItem}).
 * <p>
 * Andy: "when players are killed, they should keep the loot on their corpse like npcs do, now accessed with a right
 * click". A player's body has all they carried: the screen is wider, their armour and off hand where a mob's are, and
 * their inventory in a 9 by 4 grid beside the body (the hotbar its bottom row), then what else it was left wearing (harness,
 * baubles, web shooters, hidden blades) in a block beside that, your own inventory centred below.
 * <p>
 * A mob's body that wore harness (Jaymo's Kingdoms' folk, knights and guards: {@link CorpseHarness}) has the screen widened
 * for a block of its own to the right of the pockets, one slot a place, and your inventory centred below it. A body that wore
 * none has the plain screen.
 */
public class CorpseLootMenu extends AbstractContainerMenu {
	/** Where the slots sit (as the screen draws them). */
	public static final int ARMOUR_X = 8, HANDS_X = 98, POCKETS_X = 118, TOP = 18, INVENTORY_Y = 106;
	/** A player's body: the screen's width, and where its inventory grid and your own inventory start. */
	public static final int PLAYER_POCKETS_X = 120, PLAYER_EXTRAS_X = PLAYER_POCKETS_X + 162 + 4, PLAYER_EXTRAS_COLUMNS = 6,
		PLAYER_WIDTH = PLAYER_EXTRAS_X + PLAYER_EXTRAS_COLUMNS * 18 + 8,
		PLAYER_INVENTORY_X = (PLAYER_WIDTH - 162) / 2;
	/** The body's well, between the armour and the hands. */
	public static final int BODY_X = 26, BODY_Y = 17, BODY_W = 70, BODY_H = 72;
	/** A mob's body that wore harness: where the block of its pieces starts, its columns, the screen's width, and where your inventory starts. */
	public static final int MOB_HARNESS_X = POCKETS_X + 3 * 18 + 4, MOB_HARNESS_COLUMNS = 5, MOB_HARNESS_WIDTH = MOB_HARNESS_X + MOB_HARNESS_COLUMNS * 18 + 8,
		MOB_HARNESS_INVENTORY_X = (MOB_HARNESS_WIDTH - 162) / 2;
	private static final int ROW = 18, POCKET_COLUMNS = 3;
	/** Empty-slot outlines, in {@code CorpseEntity.GEAR} order (head, chest, legs, feet, body, main hand, off hand). */
	private static final @Nullable Identifier[] ICONS = {sprite("helmet"), sprite("chestplate"), sprite("leggings"), sprite("boots"),
		null, sprite("sword"), sprite("shield")};
	/** Where each gear slot sits, in the same order. */
	private static final int[][] GEAR_AT = {{ARMOUR_X, TOP}, {ARMOUR_X, TOP + ROW}, {ARMOUR_X, TOP + ROW * 2}, {ARMOUR_X, TOP + ROW * 3},
		{HANDS_X, TOP + ROW}, {HANDS_X, TOP + ROW * 2}, {HANDS_X, TOP + ROW * 3}};
	private static final int BODY_ARMOUR = 4, MAIN_HAND = 5;

	private final Container container;
	/** Client: the body, by its network id, for drawing (null if it isn't here). */
	public final @Nullable CorpseEntity corpse;
	/**
	 * How many slots the block beside the pockets shows: the places of harness, then the pieces of the Frostborn's work or
	 * a smith's limbs it wore ({@link #fitted} of them). 0: none, the plain screen. Decided when it opens, the same on both sides.
	 */
	public final int harnessPlaces;
	/** How many of {@link #harnessPlaces} are the pieces it wore of the Frostborn's work or a smith's limbs ({@link CorpseFitted}). */
	public final int fitted;
	/** Whether a Reactor Implant is still in the body: worked out on the server, sent to the screen. */
	private final net.minecraft.world.inventory.DataSlot reactor = net.minecraft.world.inventory.DataSlot.standalone();
	/**
	 * Andy (2026-12-09: "search should take some time ... like tarkov or arc raiders"): the body's slots that are searched, in
	 * the order they turn up (its pockets, then its harness and fitted pieces; never what it wears or holds, which shows at
	 * once, and nothing on a player's body). Worked out the same on both sides from the slots shown.
	 */
	private final int[] order;
	/** Each slot's place in {@link #order}, -1 for one that isn't searched. */
	private final int[] orderAt;
	/** How many of {@link #order} have turned up, and how far (per cent) into the next the search is: both sides. */
	private final net.minecraft.world.inventory.DataSlot found = net.minecraft.world.inventory.DataSlot.standalone(),
		into = net.minecraft.world.inventory.DataSlot.standalone();
	/** Server: who's searching, started sneaking, their skill's share, ticks into the next slot, when it last ran and next rummages. */
	private @Nullable Player searcher;
	private boolean sneaking;
	private double pace = 1.0;
	private int intoTicks;
	private long lastRun, nextRummage;

	/** Client side. */
	public CorpseLootMenu(int id, Inventory inventory, Integer corpseId) {
		this(id, inventory, new SimpleContainer(CorpseLoot.SIZE),
			inventory.player.level().getEntity(corpseId) instanceof CorpseEntity c ? c : null);
	}

	/** Server side. */
	CorpseLootMenu(int id, Inventory inventory, CorpseLoot loot) {
		this(id, inventory, loot, loot.corpse);
	}

	private CorpseLootMenu(int id, Inventory inventory, Container container, @Nullable CorpseEntity corpse) {
		super(Corpses.LOOT_MENU, id);
		checkContainerSize(container, CorpseLoot.SIZE);
		this.container = container;
		this.corpse = corpse;
		container.startOpen(inventory.player);
		boolean player = isPlayer(corpse);
		this.fitted = !player && corpse != null ? corpse.fittedCount() : 0;
		this.harnessPlaces = !player && corpse != null ? Math.min(corpse.harnessPlaces() + this.fitted, CorpseEntity.EXTRA_SLOTS) : 0;
		for (int i = 0; i < CorpseLoot.GEAR; i++) {
			// (a player's held item is in its hotbar row, and a player wears no body armour)
			boolean shown = !player || i != MAIN_HAND && i != BODY_ARMOUR;
			addSlot(new Taken(container, i, GEAR_AT[i][0], GEAR_AT[i][1], ICONS[i], i == BODY_ARMOUR, shown));
		}
		for (int i = 0; i < CorpseLoot.PLAYER_POCKETS; i++) {
			if (player) {
				addSlot(new Taken(container, CorpseLoot.GEAR + i, PLAYER_POCKETS_X + (i % 9) * ROW, TOP + (i / 9) * ROW, null, false, true));
			} else {
				// a mob's body has only the first few pockets
				int shown = Math.min(i, CorpseLoot.POCKETS - 1);
				addSlot(new Taken(container, CorpseLoot.GEAR + i, POCKETS_X + (shown % POCKET_COLUMNS) * ROW, TOP + (shown / POCKET_COLUMNS) * ROW,
					null, false, i < CorpseLoot.POCKETS));
			}
		}
		for (int i = 0; i < com.jaymoskitchen.corpse.CorpseEntity.EXTRA_SLOTS; i++) {
			if (player) {
				addSlot(new Taken(container, CorpseLoot.HARNESS + i, PLAYER_EXTRAS_X + (i % PLAYER_EXTRAS_COLUMNS) * ROW,
					TOP + (i / PLAYER_EXTRAS_COLUMNS) * ROW, null, false, true));
			} else {
				// a mob's harness: one slot a place it had, in a block of its own
				addSlot(new Taken(container, CorpseLoot.HARNESS + i, MOB_HARNESS_X + (i % MOB_HARNESS_COLUMNS) * ROW,
					TOP + (i / MOB_HARNESS_COLUMNS) * ROW, null, false, i < this.harnessPlaces));
			}
		}
		this.reactor.set(!inventory.player.level().isClientSide() && corpse != null && corpse.reactorIn() ? 1 : 0);
		addDataSlot(this.reactor);
		// (Andy's picks: worn gear and hands show at once; a player's body shows everything at once)
		java.util.List<Integer> searched = new java.util.ArrayList<>();
		this.orderAt = new int[CorpseLoot.SIZE];
		java.util.Arrays.fill(this.orderAt, -1);
		if (!player && corpse != null) {
			for (int i = CorpseLoot.GEAR; i < CorpseLoot.SIZE; i++) {
				if (this.slots.get(i) instanceof Taken taken && taken.shown) {
					this.orderAt[i] = searched.size();
					searched.add(i);
				}
			}
		}
		this.order = searched.stream().mapToInt(Integer::intValue).toArray();
		addDataSlot(this.found);
		addDataSlot(this.into);
		addStandardInventorySlots(inventory, player ? PLAYER_INVENTORY_X : this.harnessPlaces > 0 ? MOB_HARNESS_INVENTORY_X : 8, INVENTORY_Y);
	}

	/**
	 * Server, as the screen opens: {@code player} goes on searching from the {@code already}-th slot they'd turned up before
	 * ({@link CorpseSearch}), started sneaking or not.
	 */
	void beginSearch(Player player, int already, boolean sneaking) {
		this.searcher = player;
		this.sneaking = sneaking;
		this.pace = CorpseSearch.paceOf(player) * (sneaking ? CorpseSearch.SNEAK_SLOW : 1.0);
		this.found.set(Math.min(already, this.order.length));
		this.into.set(0);
		this.lastRun = player.level().getGameTime();
		this.nextRummage = this.lastRun;
	}

	/** Whether this body is searched slot by slot (a mob's, with anything to search). */
	public boolean searches() {
		return this.order.length > 0;
	}

	/** Whether slot {@code index} has turned up (or is never searched). Both sides. */
	public boolean turnedUp(int index) {
		return this.orderAt == null || index < 0 || index >= this.orderAt.length || this.orderAt[index] < 0 || this.orderAt[index] < this.found.get();
	}

	/** Whether slot {@code index} is one that's searched (turned up or not). Both sides. */
	public boolean searched(int index) {
		return index >= 0 && index < this.orderAt.length && this.orderAt[index] >= 0;
	}

	/** Whether slot {@code index} is the one being searched now (the screen's turning mark). Both sides. */
	public boolean searchingNow(int index) {
		return index >= 0 && index < this.orderAt.length && this.orderAt[index] >= 0 && this.orderAt[index] == this.found.get();
	}

	/** How far (0-1) into the slot being searched now. */
	public float searchProgress() {
		return Math.min(1.0F, this.into.get() / 100.0F);
	}

	/** Server, every tick (the game sends a menu's changes each tick): the search goes on, a slot at a time. */
	@Override
	public void broadcastChanges() {
		if (this.searcher != null && this.container instanceof CorpseLoot loot && this.found.get() < this.order.length
			&& this.searcher.level() instanceof net.minecraft.server.level.ServerLevel level) {
			long now = level.getGameTime();
			this.intoTicks += (int) Math.max(0L, Math.min(20L, now - this.lastRun));
			this.lastRun = now;
			if (now >= this.nextRummage) {
				this.nextRummage = now + CorpseSearch.RUMMAGE_EVERY;
				CorpseSearch.rummage(level, this.searcher, loot.corpse, this.sneaking);
			}
			while (this.found.get() < this.order.length) {
				if (restEmpty()) {
					// (Andy, 2026-12-09: "empty slots at the end of the inventory search should fill instantly")
					this.found.set(this.order.length);
					this.into.set(0);
					this.intoTicks = 0;
					loot.corpse.setSearchedBy(this.searcher, this.found.get());
					break;
				}
				ItemStack there = this.container.getItem(this.order[this.found.get()]);
				int need = Math.max(1, (int) Math.ceil(CorpseSearch.ticks(there) * this.pace));
				if (this.intoTicks < need) {
					this.into.set(this.intoTicks * 100 / need);
					break;
				}
				this.intoTicks -= need;
				this.found.set(this.found.get() + 1);
				this.into.set(0);
				CorpseSearch.found(level, this.searcher, loot.corpse, there, this.sneaking);
				loot.corpse.setSearchedBy(this.searcher, this.found.get());
			}
		}
		super.broadcastChanges();
	}

	/** Server: whether every slot still to be searched is empty, so they all turn up at once. */
	private boolean restEmpty() {
		for (int i = this.found.get(); i < this.order.length; i++) {
			if (!this.container.getItem(this.order[i]).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
		return super.canTakeItemForPickAll(stack, slot) && (slot.index >= CorpseLoot.SIZE || turnedUp(slot.index));
	}

	/** The screen's width: wide for a player's body, wider for a mob's that wore harness. */
	public int width(int plain) {
		return isPlayer(this.corpse) ? PLAYER_WIDTH : this.harnessPlaces > 0 ? MOB_HARNESS_WIDTH : plain;
	}

	/** Where your own inventory (and its label) starts across the screen. */
	public int inventoryX() {
		return isPlayer(this.corpse) ? PLAYER_INVENTORY_X : this.harnessPlaces > 0 ? MOB_HARNESS_INVENTORY_X : 8;
	}

	/** Whether this is a player's body (the wide screen). */
	public static boolean isPlayer(@Nullable CorpseEntity corpse) {
		return corpse != null && corpse.isPlayerCorpse();
	}

	private static Identifier sprite(String name) {
		return Identifier.withDefaultNamespace("container/slot/" + name);
	}

	@Override
	public boolean stillValid(Player player) {
		// (Andy's pick: a search stops when you walk out of reach)
		return container.stillValid(player) && (!searches() || this.corpse == null || player.isWithinEntityInteractionRange(this.corpse, 1.0));
	}

	/** The parts a body can lose, in the order the screen lists them (button ids {@code CUT + i}). */
	public static final int[] PARTS = {CorpseEntity.PART_HEAD, CorpseEntity.PART_RIGHT_ARM, CorpseEntity.PART_LEFT_ARM,
		CorpseEntity.PART_RIGHT_LEG, CorpseEntity.PART_LEFT_LEG};
	/** Button ids: cut off {@link #PARTS}{@code [id - CUT]}; cut off the part a gear slot's attached piece is on ({@code CUT_GEAR + slot}). */
	public static final int CUT = 0, CUT_GEAR = 10;
	/** Button id: take everything that can be taken off the body (Andy's Visceral pick, "Take all"). */
	public static final int TAKE_ALL = 50;
	/** Button id: cut out the Reactor Implant (Jaymo's Powers) still in the body. */
	public static final int CUT_REACTOR = 60;
	/** Button id: pull an arrow out of the body (Andy, 2026-12-09: "you can pull them from there"). */
	public static final int PULL_ARROW = 70;
	/** The arrow button: in the body's well, its bottom right corner, a slot's size. */
	public static final int ARROWS_X = BODY_X + BODY_W - 19, ARROWS_Y = BODY_Y + BODY_H - 19;

	/** Arrows still stuck in the body (both sides: the count is synced on the body). */
	public int arrowsIn() {
		return corpse == null ? 0 : corpse.arrowsIn();
	}

	/** Whether parts can be cut off this body here. */
	public boolean canCutOff() {
		return corpse != null && corpse.canCutOff();
	}

	/** Whether a Reactor Implant is still in the body (both sides), to be cut out from the screen. */
	public boolean reactor() {
		return this.reactor.get() != 0;
	}

	/** Whether the screen offers anything to cut: parts off a body, or a Reactor Implant out of any body. */
	public boolean canCut() {
		return canCutOff() || reactor();
	}

	/** What the gear in {@code slot} is attached to ({@link CorpseEntity#attachedParts}): -1 when it can be taken. */
	public int attached(int slot) {
		return corpse == null || slot < 0 || slot >= CorpseLoot.GEAR ? -1 : corpse.attachedParts(this.slots.get(slot).getItem());
	}

	/** The part cutting {@code slot}'s attached piece free takes off: the first of its parts still on, or 0. */
	public int partFor(int slot) {
		int on = attached(slot);
		if (on <= 0 || corpse == null) {
			return 0;
		}
		for (int part : PARTS) {
			if ((on & part) != 0 && (corpse.missing() & part) == 0) {
				return part;
			}
		}
		return 0;
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (!(container instanceof CorpseLoot loot) || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)
			|| !container.stillValid(player)) {
			return false;
		}
		if (id == TAKE_ALL) {
			return takeAll(player);
		}
		if (id == PULL_ARROW) {
			// whole or snapped, as each was rolled when it went in; a whole one goes in the puller's inventory
			boolean pulled = loot.corpse.pullArrowFromScreen(player);
			if (pulled) {
				broadcastChanges();
			}
			return pulled;
		}
		int part = id == CUT_REACTOR ? CorpseEntity.PART_REACTOR : !canCutOff() ? 0 : id >= CUT && id < CUT + PARTS.length ? PARTS[id - CUT] : id >= CUT_GEAR && id < CUT_GEAR + CorpseLoot.GEAR ? partFor(id - CUT_GEAR) : 0;
		if (part == 0 || !loot.corpse.pickCut(part, player)) {
			return false;
		}
		// picked: the screen closes, and use held on the body with the blade cuts it off
		if (player instanceof net.minecraft.server.level.ServerPlayer server) {
			server.closeContainer();
		}
		return true;
	}

	/**
	 * Everything on the body that can be taken (not a piece bolted on, not a hidden slot) goes into the taker's inventory,
	 * as a shift-click on each would. What doesn't fit stays on the body. True if anything moved.
	 */
	private boolean takeAll(Player player) {
		boolean moved = container instanceof CorpseLoot loot && loot.corpse.isPlayerCorpse()
			&& loot.corpse.owner().filter(player.getUUID()::equals).isPresent() && putBack(player, loot.corpse);
		for (int i = 0; i < CorpseLoot.SIZE && i < this.slots.size(); i++) {
			Slot slot = this.slots.get(i);
			if (slot.isActive() && slot.hasItem() && (i >= CorpseLoot.GEAR || attached(i) < 0)) {
				moved |= !quickMoveStack(player, i).isEmpty();
			}
		}
		if (moved) {
			broadcastChanges();
		}
		return moved;
	}

	/**
	 * Your own body (Andy, 2026-12-11: "take all on a corpse should put all the gear back on the way you had it"): each
	 * thing goes back to the slot it had when you died (armour worn again, the off hand, the hotbar and inventory places),
	 * where that slot is free or holds more of the same, and the hotbar slot you had picked is picked again. What can't go
	 * back (something else is in its place now) is taken after, as on any other body. What other mods left on the body
	 * (harness, baubles) goes into the inventory as before. True if anything went back.
	 */
	private boolean putBack(Player player, CorpseEntity body) {
		boolean moved = false;
		net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
		for (int i = 0; i < CorpseLoot.SIZE && i < this.slots.size(); i++) {
			Slot slot = this.slots.get(i);
			int at = CorpseLoot.inventorySlot(i);
			if (at < 0 || at >= CorpseEntity.INVENTORY_SLOTS || !slot.isActive() || !slot.hasItem() || !slot.mayPickup(player)) {
				continue;
			}
			ItemStack stack = slot.getItem();
			ItemStack there = inventory.getItem(at);
			int room = there.isEmpty() ? stack.getCount()
				: ItemStack.isSameItemSameComponents(there, stack) ? Math.max(0, there.getMaxStackSize() - there.getCount()) : 0;
			int count = Math.min(room, stack.getCount());
			if (count <= 0) {
				continue;
			}
			ItemStack taken = slot.remove(count);
			if (taken.isEmpty()) {
				continue;
			}
			if (there.isEmpty()) {
				inventory.setItem(at, taken);
			} else {
				there.grow(taken.getCount());
			}
			slot.onTake(player, taken);
			moved = true;
		}
		int selected = body.selectedSlot();
		if (moved && net.minecraft.world.entity.player.Inventory.isHotbarSlot(selected)
			&& player instanceof net.minecraft.server.level.ServerPlayer server) {
			inventory.setSelectedSlot(selected);
			server.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(selected));
		}
		if (moved) {
			inventory.setChanged();
		}
		return moved;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		if (index >= CorpseLoot.SIZE) {
			return index < this.slots.size() ? putOn(player, this.slots.get(index)) : ItemStack.EMPTY;
		}
		Slot slot = this.slots.get(index);
		if (!slot.hasItem() || !slot.mayPickup(player)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack moved = stack.copy();
		if (!this.moveItemStackTo(stack, CorpseLoot.SIZE, this.slots.size(), true)) {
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
	 * Shift-click from your own inventory: armour (or a harness piece) to its own slot on the body when that's free, the
	 * rest (and what didn't go on) into its pockets, filling a stack of the same first. Only slots that have turned up.
	 * What doesn't fit stays where it was. Returns what moved, as {@link #quickMoveStack} does.
	 */
	private ItemStack putOn(Player player, Slot from) {
		if (!from.hasItem() || !from.mayPickup(player) || !(this.container instanceof CorpseLoot)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = from.getItem();
		ItemStack moved = stack.copy();
		boolean wearable = stack.has(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		if (wearable) {
			// (its own armour slot only: the hands take what's dragged there)
			into(stack, 0, BODY_ARMOUR + 1, false);
		}
		if (!stack.isEmpty()) {
			into(stack, CorpseLoot.HARNESS, CorpseLoot.SIZE, false);
		}
		if (!stack.isEmpty()) {
			into(stack, CorpseLoot.GEAR, CorpseLoot.HARNESS, true);
			into(stack, CorpseLoot.GEAR, CorpseLoot.HARNESS, false);
		}
		if (stack.getCount() == moved.getCount()) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			from.setByPlayer(ItemStack.EMPTY);
		} else {
			from.setChanged();
		}
		return moved;
	}

	/** Puts as much of {@code stack} as goes into the body's slots {@code [from, to)}: onto a stack of the same ({@code merge}), or into an empty one. */
	private void into(ItemStack stack, int from, int to, boolean merge) {
		for (int i = from; i < to && i < this.slots.size() && !stack.isEmpty(); i++) {
			Slot slot = this.slots.get(i);
			if (!slot.isActive() || !slot.mayPlace(stack)) {
				continue;
			}
			ItemStack there = slot.getItem();
			int most = slot.getMaxStackSize(stack);
			if (merge ? !there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < most : there.isEmpty()) {
				int n = Math.min(stack.getCount(), most - there.getCount());
				if (n <= 0) {
					continue;
				}
				ItemStack put = stack.split(n);
				if (there.isEmpty()) {
					slot.setByPlayer(put);
				} else {
					there.grow(n);
					slot.setChanged();
				}
			}
		}
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		container.stopOpen(player);
	}

	/** A slot on the body: take only, and only once it's turned up ({@link #turnedUp}). */
	private final class Taken extends Slot {
		private final @Nullable Identifier icon;
		private final boolean onlyWhenFull, shown;

		Taken(Container container, int index, int x, int y, @Nullable Identifier icon, boolean onlyWhenFull, boolean shown) {
			super(container, index, x, y);
			this.icon = icon;
			this.onlyWhenFull = onlyWhenFull;
			this.shown = shown;
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			// (only where it shows, once it's turned up, and where the body takes it)
			return this.shown && turnedUp(this.index) && (!this.onlyWhenFull || hasItem()) && (this.container instanceof CorpseLoot
				? this.container.canPlaceItem(getContainerSlot(), stack)
				: CorpseLoot.takes(isPlayer(corpse), harnessPlaces - fitted, getContainerSlot(), stack));
		}

		@Override
		public int getMaxStackSize(ItemStack stack) {
			// (a piece of armour or harness at a time)
			int at = getContainerSlot();
			return at < BODY_ARMOUR + 1 || at >= CorpseLoot.HARNESS ? 1 : super.getMaxStackSize(stack);
		}

		@Override
		public void setByPlayer(ItemStack stack, ItemStack previous) {
			super.setByPlayer(stack, previous);
			if (this.container instanceof CorpseLoot loot && !stack.isEmpty()) {
				int at = getContainerSlot();
				loot.corpse.lootGiven(at < CorpseLoot.GEAR || at >= CorpseLoot.HARNESS);
			}
		}

		@Override
		public boolean mayPickup(Player player) {
			// gear attached to the body comes off only with the part under it (cut off from the screen)
			CorpseEntity body = container instanceof CorpseLoot loot ? loot.corpse
				: player.containerMenu instanceof CorpseLootMenu menu ? menu.corpse : null;
			return super.mayPickup(player) && turnedUp(this.index)
				&& (getContainerSlot() >= CorpseLoot.GEAR || body == null || body.attachedParts(getItem()) < 0);
		}

		@Override
		public @Nullable Identifier getNoItemIcon() {
			return icon;
		}

		@Override
		public boolean isActive() {
			// a horse's or a wolf's body armour, shown only when it wears some
			// (one still to be searched is drawn covered by the screen, never shown, hovered or taken)
			return shown && (!onlyWhenFull || hasItem()) && turnedUp(this.index);
		}

		@Override
		public void onTake(Player player, ItemStack stack) {
			super.onTake(player, stack);
			if (container instanceof CorpseLoot loot && !stack.isEmpty()) {
				loot.corpse.lootTaken(player, getContainerSlot() < CorpseLoot.GEAR || getContainerSlot() >= CorpseLoot.HARNESS);
			}
		}
	}
}
