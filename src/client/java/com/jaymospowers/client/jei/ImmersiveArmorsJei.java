package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.ImmersiveArmorsRules;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Hides disabled Immersive Armors pieces (Slime Armor) from JEI. */
public final class ImmersiveArmorsJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("immersive_armors");
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		List<ItemStack> hidden = runtime.getIngredientManager().getAllItemStacks().stream().filter(ImmersiveArmorsRules::disabled).toList();
		if (!hidden.isEmpty()) {
			runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hidden);
		}
	}
}
