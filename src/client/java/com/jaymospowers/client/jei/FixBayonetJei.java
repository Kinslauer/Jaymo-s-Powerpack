package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.FixBayonetRecipe;
import com.jaymospowers.armory.TaczFlintlocks;
import com.jaymospowers.armory.TaczGuns;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.fabricmc.fabric.api.recipe.v1.ingredient.DefaultCustomIngredients;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Fixing a bayonet ({@link FixBayonetRecipe}) is a recipe of its own kind, which JEI can't draw, so each metal's is shown
 * on the crafting page as the plain recipe it amounts to: our musket and WeaponMod's knife of that metal make that metal's
 * bayonet musket. Shown only; the grid still crafts it through {@link FixBayonetRecipe}.
 */
public final class FixBayonetJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("fix_bayonet");
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		ItemStack musket = TaczGuns.flintlock("musket", 0);
		if (musket.isEmpty()) {
			return;
		}
		List<RecipeHolder<CraftingRecipe>> shown = new ArrayList<>();
		for (String metal : TaczFlintlocks.METALS) {
			if (!FixBayonetRecipe.FIXABLE.contains(metal)) {
				continue;
			}
			Item knife = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("weaponmod", "knife." + metal));
			ItemStack made = TaczGuns.flintlock(TaczFlintlocks.BAYONET + metal, 0);
			if (knife == Items.AIR || made.isEmpty()) {
				continue;
			}
			ShapelessRecipe recipe = new ShapelessRecipe(new Recipe.CommonInfo(false), new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.EQUIPMENT, ""),
				ItemStackTemplate.fromNonEmptyStack(made), List.of(DefaultCustomIngredients.components(musket), Ingredient.of(knife)));
			shown.add(new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, JaymosPowers.id("flintlocks/fix_bayonet_" + metal)), recipe));
		}
		if (!shown.isEmpty()) {
			registration.addRecipes(RecipeTypes.CRAFTING, shown);
		}
	}
}
