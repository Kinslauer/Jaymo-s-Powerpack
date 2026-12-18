package com.jaymoskingdoms.client.compat;

import com.jaymoskingdoms.FutureGear;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The future's people's gear ({@link FutureGear}, with Powers' plate carrier) isn't listed in JEI (Andy's pick: future
 * only, kept out of the creative tabs and the recipe list, like the future's guns). Only loaded by JEI, through its
 * entrypoint.
 */
public final class FutureGearJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosKingdoms.id("future_gear");
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		List<ItemStack> gear = runtime.getIngredientManager().getAllItemStacks().stream().filter(FutureGear::is).toList();
		if (!gear.isEmpty()) {
			runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gear);
		}
	}
}
