package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.dangers.Cracks;
import com.jaymospowers.tinkering.dangers.ForgeDangers;
import com.jaymospowers.tinkering.dangers.SmithingGloves;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.LinkedHashMap;
import java.util.Map;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

/**
 * Andy's GT New Horizons picks, patch 5 ({@link ForgeDangers}): JEI's Mending page (a cracked seared or kiln brick, grout
 * and a hammer), and the smithing gloves' and grout's info. What creatures melt into is on Jaymo's Tinkering's own page,
 * the gloves' recipe on JEI's crafting page. Only loaded by JEI.
 */
public final class ForgeDangersJei implements IModPlugin {
	static final IRecipeType<SimpleCategory.Recipe> MENDING = type("brick_mending");

	private static IRecipeType<SimpleCategory.Recipe> type(String id) {
		return IRecipeType.create(JaymosPowers.MOD_ID, id, SimpleCategory.Recipe.class);
	}

	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("forge_dangers");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
		registration.addRecipeCategories(
			new SimpleCategory(gui, MENDING, Component.translatable("jei.jaymospowers.brick_mending"), TinkerSmeltery.grout.get(), 1));
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		registration.addCraftingStation(MENDING, TinkerSmeltery.grout.get());
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		List<ItemStack> hammers = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			if (stack.is(ForgeDangers.HAMMERS)) {
				hammers.add(stack);
			}
		}
		List<SimpleCategory.Recipe> mendings = new ArrayList<>();
		Map<ItemStack, ItemStack> cracks = new LinkedHashMap<>(Cracks.mendings());
		cracks.put(new ItemStack(TinkerSmeltery.searedCrackedBricks.get()), new ItemStack(TinkerSmeltery.searedBricks.get()));
		cracks.forEach((cracked, whole) -> mendings.add(new SimpleCategory.Recipe(
			List.of(List.of(cracked), List.of(new ItemStack(TinkerSmeltery.grout.get())), hammers), List.of(whole),
			List.of(Component.translatable("jei.jaymospowers.brick_mending.how")))));
		SimpleCategory.addRecipes(registration, MENDING, mendings);

		registration.addIngredientInfo(SmithingGloves.ITEM, Component.translatable("jei.jaymospowers.smithing_gloves"));
		registration.addIngredientInfo(TinkerSmeltery.grout.get(), Component.translatable("jei.jaymospowers.grout.mends"));
	}
}
