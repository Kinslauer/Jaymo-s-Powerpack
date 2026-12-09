package com.jaymospowers.power.nanite.item;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Enchanting nanites on a crafting table: Nanites and one or more enchanted books, nothing else. What the books have
 * that the suit can take goes onto the nanites, the anvil's way (the same level goes up one, a higher one replaces a
 * lower, one that clashes goes on switched off, see SuitEnchants.merge), and each book comes back with whatever's left on
 * it (gone if that's nothing). Absorb the nanites, and it's all in your suit.
 */
public final class NaniteEnchanting extends CustomRecipe {
	public static final NaniteEnchanting INSTANCE = new NaniteEnchanting();
	public static final MapCodec<NaniteEnchanting> MAP_CODEC = MapCodec.unit(INSTANCE);
	public static final StreamCodec<RegistryFriendlyByteBuf, NaniteEnchanting> STREAM_CODEC = StreamCodec.unit(INSTANCE);
	public static final RecipeSerializer<NaniteEnchanting> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

	/** Where the nanites are in the grid, and the books. */
	private record Grid(int nanites, int[] books) {
	}

	/** What the nanites end up with (and which of it is off), what each book has left, and whether anything went across at all. */
	private record Poured(ItemEnchantments onNanites, java.util.List<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>> off,
		ItemEnchantments[] left, boolean any) {
	}

	private static @Nullable Grid grid(final CraftingInput input) {
		int nanites = -1;
		final List<Integer> books = new ArrayList<>();
		for (int i = 0; i < input.size(); i++) {
			final ItemStack stack = input.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.is(NanoItems.NANITES)) {
				if (nanites >= 0) {
					return null;
				}
				nanites = i;
			} else if (stack.is(Items.ENCHANTED_BOOK) && !stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()) {
				books.add(i);
			} else {
				return null;
			}
		}
		if (nanites < 0 || books.isEmpty()) {
			return null;
		}
		return new Grid(nanites, books.stream().mapToInt(Integer::intValue).toArray());
	}

	private static Poured pour(final CraftingInput input, final Grid grid) {
		ItemEnchantments on = SuitEnchants.of(input.getItem(grid.nanites()));
		java.util.List<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>> off = SuitEnchants.offOn(input.getItem(grid.nanites()));
		final ItemEnchantments[] left = new ItemEnchantments[grid.books().length];
		boolean any = false;
		for (int k = 0; k < grid.books().length; k++) {
			final ItemEnchantments book = input.getItem(grid.books()[k]).getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
			final SuitEnchants.Merge merge = SuitEnchants.merge(on, book);
			// (one that clashes with one already on the nanites goes on switched off: the first one stays on)
			off = SuitEnchants.offAfter(on, off, merge.result(), book, java.util.List.of());
			on = merge.result();
			left[k] = merge.left();
			any |= merge.any();
		}
		return new Poured(on, off, left, any);
	}

	@Override
	public boolean matches(final CraftingInput input, final Level level) {
		final Grid grid = grid(input);
		return grid != null && pour(input, grid).any();
	}

	@Override
	public ItemStack assemble(final CraftingInput input) {
		final Grid grid = grid(input);
		if (grid == null) {
			return ItemStack.EMPTY;
		}
		final Poured poured = pour(input, grid);
		if (!poured.any()) {
			return ItemStack.EMPTY;
		}
		final ItemStack result = input.getItem(grid.nanites()).copyWithCount(1);
		result.set(DataComponents.ENCHANTMENTS, poured.onNanites());
		if (poured.off().isEmpty()) {
			result.remove(NanoItems.SUIT_OFF);
		} else {
			result.set(NanoItems.SUIT_OFF, java.util.List.copyOf(poured.off()));
		}
		return result;
	}

	@Override
	public NonNullList<ItemStack> getRemainingItems(final CraftingInput input) {
		final NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
		final Grid grid = grid(input);
		if (grid == null) {
			return remaining;
		}
		final Poured poured = pour(input, grid);
		for (int k = 0; k < grid.books().length; k++) {
			if (!poured.left()[k].isEmpty()) {
				final ItemStack book = input.getItem(grid.books()[k]).copyWithCount(1);
				book.set(DataComponents.STORED_ENCHANTMENTS, poured.left()[k]);
				remaining.set(grid.books()[k], book);
			}
		}
		return remaining;
	}

	@Override
	public RecipeSerializer<NaniteEnchanting> getSerializer() {
		return SERIALIZER;
	}
}
