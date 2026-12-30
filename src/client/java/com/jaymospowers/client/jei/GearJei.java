package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.gear.GearPicks;
import com.jaymospowers.gear.arrow.ArrowHead;
import com.jaymospowers.gear.arrow.Fitting;
import com.jaymospowers.gear.arrow.HeadedArrowItem;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * JEI's page for fitting an arrowhead at the Fletching Station ({@link Fitting}): the arrows and the head in, headed arrows out.
 * The rest of the gear (heads' Tinker Station routes, the belt, the throwables) is on the Tinkers pages and the crafting
 * table's. Only loaded by JEI (the {@code jei_mod_plugin} entrypoint), on {@link SimpleCategory}.
 */
public final class GearJei implements IModPlugin {
	static final IRecipeType<SimpleCategory.Recipe> FITTING = IRecipeType.create(JaymosPowers.MOD_ID, "arrowhead_fitting", SimpleCategory.Recipe.class);

	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("gear_picks");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		var gui = registration.getJeiHelpers().getGuiHelper();
		registration.addRecipeCategories(new SimpleCategory(gui, FITTING, Component.translatable("jei.jaymospowers.arrowhead_fitting"), Items.FLETCHING_TABLE, 2));
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		registration.addCraftingStation(FITTING, Items.FLETCHING_TABLE);
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (ArrowHead head : ArrowHead.values()) {
			recipes.add(new SimpleCategory.Recipe(
				List.of(List.of(new ItemStack(Items.ARROW, Fitting.ARROWS_PER_HEAD)), List.of(new ItemStack(GearPicks.HEADS.get(head)))),
				List.of(HeadedArrowItem.of(head, Fitting.ARROWS_PER_HEAD)),
				List.of(Component.translatable("jei.jaymospowers.arrowhead_fitting.how"), Component.translatable("tooltip.jaymospowers.head." + head.id))));
		}
		SimpleCategory.addRecipes(registration, FITTING, recipes);
		registration.addIngredientInfo(GearPicks.LEATHER_BELT, Component.translatable("jei.jaymospowers.thrower_belt"));
		registration.addIngredientInfo(GearPicks.IRON_BELT, Component.translatable("jei.jaymospowers.thrower_belt"));
		registration.addIngredientInfo(com.jaymospowers.gear.LastShot.ITEM, Component.translatable("jei.jaymospowers.last_shot"));
		registration.addIngredientInfo(com.jaymospowers.baubles.TickingCharm.CHARM, Component.translatable("jei.jaymospowers.ticking_charm"));
		registration.addIngredientInfo(com.jaymospowers.baubles.MindWard.CHARM, Component.translatable("jei.jaymospowers.shut_eye"));
		registration.addIngredientInfo(com.jaymospowers.baubles.ClingingCoil.COIL, Component.translatable("jei.jaymospowers.clinging_coil"));
		registration.addIngredientInfo(com.jaymospowers.baubles.ClingingCoil.DEEP_TOOTH, Component.translatable("jei.jaymospowers.deep_tooth"));
		registration.addIngredientInfo(com.jaymospowers.mortal.Mortal.CHAIN_AXE, Component.translatable("jei.jaymospowers.chain_axe"));
		registration.addIngredientInfo(com.jaymospowers.power.arsenal.GlassGauntlet.ITEM, Component.translatable("jei.jaymospowers.glass_gauntlet"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.EMBER_BONE, Component.translatable("jei.jaymospowers.ember_dragon_bone"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.RIME_BONE, Component.translatable("jei.jaymospowers.rime_dragon_bone"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.VENOM_BONE, Component.translatable("jei.jaymospowers.venom_dragon_bone"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.STORM_BONE, Component.translatable("jei.jaymospowers.storm_dragon_bone"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.HIDE, Component.translatable("jei.jaymospowers.dragon_hide"));
		registration.addIngredientInfo(com.jaymospowers.tinkering.GreatParts.SHIELD, Component.translatable("jei.jaymospowers.dragonhide_round_shield"));
		registration.addIngredientInfo(com.jaymospowers.gear.SeekingChip.ITEM, Component.translatable("jei.jaymospowers.lodestone_chip"));
		registration.addIngredientInfo(GearPicks.STEEL_BELT, Component.translatable("jei.jaymospowers.thrower_belt"));
	}
}
