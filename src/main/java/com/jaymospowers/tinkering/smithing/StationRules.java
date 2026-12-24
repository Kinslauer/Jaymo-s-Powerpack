package com.jaymospowers.tinkering.smithing;

import com.jaymospowers.tinkering.Mending;
import com.jaymospowers.tinkering.PartType;
import com.jaymospowers.tinkering.recipe.PackAssembly;
import com.jaymostinkering.api.TinkerEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.swapping.PartMaterialSwappingRecipe;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.tables.recipe.TinkerStationRepairRecipe;

/**
 * Our forging at Tinkers' stations: a hot head must be quenched before anything is made with it, the head's grade (and its
 * maker's mark, and its edge) carries onto the tool, a tool given a new head takes the new head's grade, and wood and flint
 * tools aren't mended ({@link Mending}).
 */
public final class StationRules {
	private static final String WOK = "jaymoskitchen:wok", WOK_KNOWN = "jaymoskitchen.wok_known";

	private StationRules() {
	}

	static void register() {
		TinkerEvents.STATION_RESULT.register(StationRules::result);
	}

	private static @Nullable Component result(@Nullable Player player, ITinkerStationRecipe recipe, TinkerStationRecipeInput input, LazyToolStack made) {
		if (recipe instanceof PackAssembly) {
			// the Kitchen's wok goes together only for someone a Mohknee cook has taught
			boolean wok = WOK.equals(BuiltInRegistries.ITEM.getKey(made.getItem()).toString());
			return wok && player != null && !player.entityTags().contains(WOK_KNOWN)
				? Component.translatable("gui.jaymospowers.tool_station.wok_untaught") : null;
		}
		if (recipe instanceof TinkerStationRepairRecipe) {
			return Mending.unmendable(input.getTinkerableStack()) ? Component.translatable("gui.jaymospowers.tool_station.unmendable") : null;
		}
		boolean building = recipe instanceof ToolBuildingRecipe, swapping = recipe instanceof PartMaterialSwappingRecipe;
		if (!building && !swapping) {
			return null;
		}
		ItemStack head = ItemStack.EMPTY;
		for (int i = 0; i < input.getInputCount(); i++) {
			ItemStack part = input.getInput(i);
			Component refusal = part.isEmpty() ? null : Grades.refusal(part);
			if (refusal != null) {
				return refusal;
			}
			if (head.isEmpty() && CastRules.head(part)) {
				head = part;
			}
		}
		if (!head.isEmpty() && (building || leads(head, made.getStack()))) {
			Grades.carry(head, made.getStack());
		}
		return null;
	}

	/** Whether {@code part} is the kind {@code tool} has first: what it strikes with, whose grade is the tool's. */
	private static boolean leads(ItemStack part, ItemStack tool) {
		if (!(tool.getItem() instanceof slimeknights.tconstruct.library.tools.item.IModifiable item)) {
			return false;
		}
		var parts = slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook.parts(item.getToolDefinition());
		PartType type = PartType.of(part);
		return !parts.isEmpty() && type != null && parts.getFirst().asItem() == type.item();
	}
}
