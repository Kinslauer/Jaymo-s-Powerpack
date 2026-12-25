package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.server.InsideHand;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What your nanites have taken in (Nanotech Body's; Andy's pick i1): one of each kind (see {@link InsideKind}), kept with
 * your nanites. The empty hand's tools and blade copy what's inside (and what you carry, whichever is better for the job),
 * it lends its enchantments to them, and any of it can form in your hand as itself (see server.InsideHand). It wears as
 * it's used, never its last use.
 *
 * Taking the nanites out, what's inside comes out into your inventory, or stays with them on the Nanites item when
 * "Keep things with nanites" is on (keep).
 *
 * @param items one per kind, in InsideKind's order (EMPTY where there's none)
 * @param keep  taken out, the nanites carry what's inside instead of handing it back
 */
public record Inside(List<ItemStack> items, boolean keep) {
	public static final Inside EMPTY = new Inside(blank(), false);

	private static List<ItemStack> blank() {
		final List<ItemStack> list = new ArrayList<>(InsideKind.COUNT);
		for (int i = 0; i < InsideKind.COUNT; i++) {
			list.add(ItemStack.EMPTY);
		}
		return List.copyOf(list);
	}

	/** One saved item and its kind (saved by name, so the kinds can be reordered later). */
	private record Entry(String kind, ItemStack item) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("kind").forGetter(Entry::kind),
			ItemStack.CODEC.fieldOf("item").forGetter(Entry::item)
		).apply(instance, Entry::new));
	}

	public static final Codec<Inside> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Entry.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Inside::entries),
		Codec.BOOL.optionalFieldOf("keep", false).forGetter(Inside::keep)
	).apply(instance, Inside::fromEntries));

	/** To its owner: everything but what's in the box (what's inside, how worn, the switch); the pocket's own screen shows that. */
	public static final StreamCodec<RegistryFriendlyByteBuf, Inside> STREAM_CODEC = StreamCodec.composite(
		ItemStack.OPTIONAL_LIST_STREAM_CODEC, Inside::told, ByteBufCodecs.BOOL, Inside::keep, Inside::new);

	public Inside {
		items = List.copyOf(items);
		if (items.size() != InsideKind.COUNT) {
			throw new IllegalArgumentException("Inside holds " + InsideKind.COUNT + " kinds, not " + items.size());
		}
	}

	/** What its owner's game is told: the box without its contents, so wear on a tool doesn't send 27 stacks along each time. */
	private List<ItemStack> told() {
		final ItemStack box = this.get(InsideKind.SHULKER_BOX);
		if (!box.has(DataComponents.CONTAINER)) {
			return this.items;
		}
		final List<ItemStack> told = new ArrayList<>(this.items);
		final ItemStack closed = box.copy();
		closed.remove(DataComponents.CONTAINER);
		told.set(InsideKind.SHULKER_BOX.ordinal(), closed);
		return told;
	}

	private List<Entry> entries() {
		final List<Entry> entries = new ArrayList<>();
		for (InsideKind kind : InsideKind.values()) {
			final ItemStack stack = this.items.get(kind.ordinal());
			if (!stack.isEmpty()) {
				entries.add(new Entry(kind.id, stack));
			}
		}
		return entries;
	}

	private static Inside fromEntries(final List<Entry> entries, final boolean keep) {
		final List<ItemStack> items = new ArrayList<>(blank());
		for (Entry entry : entries) {
			InsideKind kind = InsideKind.byId(entry.kind());
			if (kind == null) {
				kind = InsideKind.of(entry.item());
			}
			if (kind == null || !items.get(kind.ordinal()).isEmpty()) {
				NaniteBody.LOG.warn("[nanotech] taken-in item of an unknown kind ({}): {}", entry.kind(), entry.item());
				continue;
			}
			items.set(kind.ordinal(), entry.item());
		}
		return new Inside(items, keep);
	}

	// ------------------------------------------------------------------ reading

	public static Inside of(final Player player) {
		final Inside inside = player.getAttached(NanoAttachments.INSIDE);
		return inside != null ? inside : EMPTY;
	}

	public static void set(final ServerPlayer player, final Inside inside) {
		player.setAttached(NanoAttachments.INSIDE, inside);
		show(player);
	}

	/** What everyone sees of it, sent on only when that changes (wear doesn't, mostly). Also on joining, and in a new life. */
	public static void show(final ServerPlayer player) {
		final Inside inside = of(player);
		final InsideLook look = inside.isEmpty() ? InsideLook.EMPTY : inside.look(InsideHand.out(player));
		if (!look.sameAs(InsideLook.of(player))) {
			player.setAttached(NanoAttachments.INSIDE_LOOK, look);
		}
	}

	private InsideLook look(final int out) {
		final List<ItemStack> look = new ArrayList<>(this.items.size());
		for (ItemStack stack : this.items) {
			look.add(stack.isEmpty() ? ItemStack.EMPTY : lookOf(stack));
		}
		return new InsideLook(look, out);
	}

	/** Only what shows: the item, its colors and patterns, its trim, its glint, its model, and whether it's worn out. */
	public static ItemStack lookOf(final ItemStack stack) {
		final ItemStack look = new ItemStack(stack.getItem());
		keep(stack, look, DataComponents.DYED_COLOR);
		keep(stack, look, DataComponents.BANNER_PATTERNS);
		keep(stack, look, DataComponents.BASE_COLOR);
		keep(stack, look, DataComponents.TRIM);
		keep(stack, look, DataComponents.ENCHANTMENTS);
		keep(stack, look, DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
		keep(stack, look, DataComponents.ITEM_MODEL);
		keep(stack, look, DataComponents.CUSTOM_MODEL_DATA);
		keep(stack, look, DataComponents.MAX_DAMAGE);
		if (stack.isDamageableItem() && stack.nextDamageWillBreak()) {
			look.setDamageValue(look.getMaxDamage() - 1);
		}
		return look;
	}

	private static <T> void keep(final ItemStack from, final ItemStack to, final DataComponentType<T> type) {
		final T value = from.get(type);
		if (value != null) {
			to.set(type, value);
		}
	}

	/** What's inside of this kind (EMPTY for nothing). */
	public ItemStack get(final InsideKind kind) {
		return this.items.get(kind.ordinal());
	}

	public boolean has(final InsideKind kind) {
		return !this.get(kind).isEmpty();
	}

	/** Nothing inside? */
	public boolean isEmpty() {
		for (ItemStack stack : this.items) {
			if (!stack.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** What's inside, in kind order, nothing empty. */
	public List<ItemStack> nonEmpty() {
		final List<ItemStack> list = new ArrayList<>();
		for (ItemStack stack : this.items) {
			if (!stack.isEmpty()) {
				list.add(stack);
			}
		}
		return list;
	}

	/** Is this very stack (not a copy) one of the things inside? */
	public boolean holds(final ItemStack stack) {
		return this.kindOf(stack) != null;
	}

	/** The kind this very stack is kept as (null: it isn't inside). */
	public @Nullable InsideKind kindOf(final ItemStack stack) {
		if (!stack.isEmpty()) {
			for (InsideKind kind : InsideKind.values()) {
				if (this.items.get(kind.ordinal()) == stack) {
					return kind;
				}
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ changing (each change is a new Inside, so it's saved and sent)

	/** With this in as that kind (EMPTY: nothing of that kind). */
	public Inside with(final InsideKind kind, final ItemStack stack) {
		final List<ItemStack> items = new ArrayList<>(this.items);
		items.set(kind.ordinal(), stack.isEmpty() ? ItemStack.EMPTY : stack);
		return new Inside(items, this.keep);
	}

	/** Nothing inside (the switch stays as it is). */
	public Inside emptied() {
		return new Inside(blank(), this.keep);
	}

	public Inside withKeep(final boolean value) {
		return new Inside(this.items, value);
	}

	/**
	 * The same, every stack a fresh copy: after something inside changed where it lay (worn by digging, mended), so the
	 * change is saved and sent to its owner like any other.
	 */
	public Inside refreshed() {
		final List<ItemStack> items = new ArrayList<>(InsideKind.COUNT);
		for (ItemStack stack : this.items) {
			items.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
		}
		return new Inside(items, this.keep);
	}

	/** Empty slots in the main inventory (the hotbar and the 27 above it): where things coming out can go. */
	public static int freeSlots(final Player player) {
		int free = 0;
		final Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (inventory.getItem(slot).isEmpty()) {
				free++;
			}
		}
		return free;
	}
}
