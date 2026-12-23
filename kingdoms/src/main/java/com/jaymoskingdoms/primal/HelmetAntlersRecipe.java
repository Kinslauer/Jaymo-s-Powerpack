package com.jaymoskingdoms.primal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Antlers on a helmet, at a crafting table: a helmet with an antler beside it, on the left, the right or both, takes them on
 * those sides (as you look at it on the table). A helmet with antlers crafted alone gives them back, one at a time.
 */
public class HelmetAntlersRecipe extends CustomRecipe {
	static final HelmetAntlersRecipe INSTANCE = new HelmetAntlersRecipe();
	public static final RecipeSerializer<HelmetAntlersRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

	/** What's on the table: the helmet, what it will wear, and the antler that comes off (empty: none). */
	private record Work(ItemStack helmet, HelmetAntlers wears, String off) {
	}

	private static @Nullable Work read(CraftingInput input) {
		if (input.height() != 1) {
			return null;
		}
		int at = -1;
		for (int x = 0; x < input.width(); x++) {
			if (input.getItem(x).is(ItemTags.HEAD_ARMOR)) {
				if (at >= 0) {
					return null;
				}
				at = x;
			}
		}
		if (at < 0) {
			return null;
		}
		ItemStack helmet = input.getItem(at);
		HelmetAntlers has = helmet.getOrDefault(PrimalDeer.HELMET_ANTLERS, HelmetAntlers.NONE);
		if (input.width() == 1) {
			// (the right one off first, then the left)
			return has.bare() ? null : has.right().isEmpty() ? new Work(helmet, HelmetAntlers.NONE, has.left())
				: new Work(helmet, new HelmetAntlers(has.left(), ""), has.right());
		}
		String left = has.left(), right = has.right();
		for (int x = 0; x < input.width(); x++) {
			if (x == at) {
				continue;
			}
			DeerBreed breed = PrimalDeer.breedOf(input.getItem(x));
			// (the table shows its front: what's on the table's left goes on the wearer's right)
			boolean wearersRight = x < at;
			if (breed == null || Math.abs(x - at) != 1 || !(wearersRight ? right : left).isEmpty()) {
				return null;
			}
			if (wearersRight) {
				right = breed.coat;
			} else {
				left = breed.coat;
			}
		}
		return new Work(helmet, new HelmetAntlers(left, right), "");
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		return read(input) != null;
	}

	@Override
	public ItemStack assemble(CraftingInput input) {
		Work work = read(input);
		if (work == null) {
			return ItemStack.EMPTY;
		}
		ItemStack made = work.helmet.copyWithCount(1);
		if (work.wears.bare()) {
			made.remove(PrimalDeer.HELMET_ANTLERS);
		} else {
			made.set(PrimalDeer.HELMET_ANTLERS, work.wears);
		}
		return made;
	}

	@Override
	public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
		NonNullList<ItemStack> left = NonNullList.withSize(input.size(), ItemStack.EMPTY);
		Work work = read(input);
		if (work != null && !work.off.isEmpty()) {
			for (DeerBreed breed : DeerBreed.values()) {
				if (breed.antlered && breed.coat.equals(work.off)) {
					left.set(0, new ItemStack(PrimalDeer.antler(breed)));
				}
			}
		}
		return left;
	}

	@Override
	public RecipeSerializer<HelmetAntlersRecipe> getSerializer() {
		return SERIALIZER;
	}
}
