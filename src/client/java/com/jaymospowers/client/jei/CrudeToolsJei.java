package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.CrudeTools;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** The game's stone and wooden tools aren't listed in JEI: they're always the Tinkers ones ({@link CrudeTools}). */
public final class CrudeToolsJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("crude_tools_hidden");
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		List<ItemStack> crude = runtime.getIngredientManager().getAllItemStacks().stream().filter(CrudeTools::vanilla).toList();
		if (!crude.isEmpty()) {
			runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, crude);
		}
	}
}
