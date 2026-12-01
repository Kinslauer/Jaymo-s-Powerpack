package com.jaymoskingdoms.client.mixin.beezz;

import com.jaymoskingdoms.client.TierHidingClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Beezz Craft (MIT; optional, shipped unchanged): its crafting wheel leaves out what is beyond this player's world tier, as JEI
 * and the recipe book do. */
@Pseudo
@Mixin(targets = "land.beezz.craft.Recipes", remap = false)
abstract class BeezzRecipesMixin {
	@ModifyReturnValue(method = "uses", at = @At("RETURN"), require = 0)
	private static List<?> jaymoskingdoms$hide(List<?> options) {
		options.removeIf(option -> option instanceof BeezzOptionAccessor made && jaymoskingdoms$hidden(made.jaymoskingdoms$result()));
		return options;
	}

	@Unique
	private static boolean jaymoskingdoms$hidden(ItemStack stack) {
		return TierHidingClient.hidden(stack.getItem());
	}
}
