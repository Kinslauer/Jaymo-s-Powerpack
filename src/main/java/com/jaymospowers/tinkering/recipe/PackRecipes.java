package com.jaymospowers.tinkering.recipe;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import slimeknights.mantle.recipe.helper.RecipeLookup;

/** The recipes our weapons, kit and casts add to Tinkers' tables: each class is one recipe, listed page by page in JEI. */
public final class PackRecipes {
	private PackRecipes() {
	}

	public static void register() {
		add("pack_assembly", PackAssembly.SERIALIZER);
		add("pack_casting", PackCasting.SERIALIZER);
	}

	private static <T extends Recipe<?>> void add(String id, RecipeSerializer<T> serializer) {
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosPowers.id(id), RecipeLookup.synchronize(serializer));
	}
}
