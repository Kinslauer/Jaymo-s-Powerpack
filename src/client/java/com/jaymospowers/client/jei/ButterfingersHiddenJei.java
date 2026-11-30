package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ButterfingersFuture;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Butterfingers isn't shown in JEI at all, like TaCZ (Andy, 2026-11-29: "make all this unnacessbile though creative like
 * tacz guns"): none of its items, and none of its recipes on any page. Its machines stay in the game for the Los Perrito
 * survivors; the creative tabs are {@link ButterfingersFuture#init}.
 */
public final class ButterfingersHiddenJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("butterfingers_hidden");
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		if (!ButterfingersFuture.LOADED) {
			return;
		}
		IRecipeManager recipes = runtime.getRecipeManager();
		for (IRecipeCategory<?> category : recipes.createRecipeCategoryLookup().get().toList()) {
			if (ButterfingersFuture.NAMESPACE.equals(category.getRecipeType().getUid().getNamespace())) {
				recipes.hideRecipeCategory(category.getRecipeType());
			} else {
				hideOwnRecipes(recipes, category.getRecipeType());
			}
		}
		List<ItemStack> items = runtime.getIngredientManager().getAllItemStacks().stream().filter(ButterfingersFuture::hidden).toList();
		if (!items.isEmpty()) {
			runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, items);
		}
	}

	/** Hides the recipes of {@code type} whose id is in Butterfingers' namespace. */
	private static <T> void hideOwnRecipes(IRecipeManager recipes, IRecipeType<T> type) {
		List<T> own = recipes.createRecipeLookup(type).get()
			.filter(recipe -> recipe instanceof RecipeHolder<?> holder && ButterfingersFuture.NAMESPACE.equals(holder.id().identifier().getNamespace()))
			.toList();
		if (!own.isEmpty()) {
			recipes.hideRecipes(type, own);
		}
	}
}
