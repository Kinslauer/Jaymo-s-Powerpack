package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A bayonet fixed to a musket at a crafting grid: our TaCZ musket and one of WeaponMod's knives make our bayonet musket
 * of the knife's metal ({@link TaczFlintlocks#BAYONET}), a loaded musket staying loaded and a name kept. It stands in for
 * WeaponMod's own bayonet recipes, which ask for its musket (gone once TaCZ's replaces it). Wooden and diamond knives
 * don't fit (WeaponMod's wooden and diamond bayonet muskets aren't craftable here either: {@code tinkering/Uncraftable}),
 * so those two are only found. Type {@code jaymospowers:fix_bayonet}, in data only while TaCZ and WeaponMod are in.
 */
public class FixBayonetRecipe extends CustomRecipe {
	static final FixBayonetRecipe INSTANCE = new FixBayonetRecipe();
	public static final RecipeSerializer<FixBayonetRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
	/** The knives' metals a bayonet can be fixed from. */
	public static final java.util.Set<String> FIXABLE = java.util.Set.of("stone", "copper", "iron", "gold", "netherite");

	public static void register() {
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosPowers.id("fix_bayonet"), SERIALIZER);
	}

	/** The metal of WeaponMod's knife {@code stack} ({@code knife.iron}, or its thrown-state {@code knife.iron.a}), or null. */
	static @Nullable String knifeMetal(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (!TaczFlintlocks.WEAPONMOD.equals(id.getNamespace()) || !id.getPath().startsWith("knife.")) {
			return null;
		}
		String metal = id.getPath().substring("knife.".length());
		if (metal.endsWith(".a")) {
			metal = metal.substring(0, metal.length() - 2);
		}
		return FIXABLE.contains(metal) ? metal : null;
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		return find(input) != null;
	}

	/** The musket and the knife's metal in {@code input}, and nothing else; null if that isn't what's there. */
	private static @Nullable Found find(CraftingInput input) {
		ItemStack musket = ItemStack.EMPTY;
		String metal = null;
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack stack = input.getItem(slot);
			if (stack.isEmpty()) {
				continue;
			}
			if (musket.isEmpty() && "musket".equals(TaczGuns.flintlockName(stack))) {
				musket = stack;
			} else if (metal == null && knifeMetal(stack) != null) {
				metal = knifeMetal(stack);
			} else {
				return null;
			}
		}
		return musket.isEmpty() || metal == null ? null : new Found(musket, metal);
	}

	private record Found(ItemStack musket, String metal) {
	}

	@Override
	public ItemStack assemble(CraftingInput input) {
		Found found = find(input);
		if (found == null) {
			return ItemStack.EMPTY;
		}
		ItemStack out = TaczGuns.flintlock(TaczFlintlocks.BAYONET + found.metal(), TaczGuns.ammo(found.musket()) > 0 ? 1 : 0);
		if (!out.isEmpty() && found.musket().has(DataComponents.CUSTOM_NAME)) {
			out.set(DataComponents.CUSTOM_NAME, found.musket().get(DataComponents.CUSTOM_NAME));
		}
		return out;
	}

	@Override
	public RecipeSerializer<FixBayonetRecipe> getSerializer() {
		return SERIALIZER;
	}
}
