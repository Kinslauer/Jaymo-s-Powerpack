package com.jaymospowers.client.mixin.beezz;

import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.compat.ButterfingersFuture;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Beezz Craft (MIT; optional, shipped unchanged): its crafting wheel never shows TaCZ's or Butterfingers' things, as JEI doesn't. */
@Pseudo
@Mixin(targets = "land.beezz.craft.Recipes", remap = false)
abstract class BeezzRecipesMixin {
	@ModifyReturnValue(method = "uses", at = @At("RETURN"), require = 0)
	private static List<?> jaymospowers$hide(List<?> options) {
		options.removeIf(option -> option instanceof BeezzOptionAccessor made && jaymospowers$hidden(made.jaymospowers$result()));
		return options;
	}

	@Unique
	private static boolean jaymospowers$hidden(ItemStack stack) {
		return TaczGuns.hidden(stack) || ButterfingersFuture.hidden(stack);
	}
}
