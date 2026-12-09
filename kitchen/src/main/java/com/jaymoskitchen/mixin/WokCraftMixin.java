package com.jaymoskitchen.mixin;

import com.jaymoskitchen.wok.WokBowl;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The bamboo steamer is made only by a cook a Mohknee cook has taught ({@link WokBowl#knows}): anyone else's grid shows nothing. */
@Mixin(CraftingMenu.class)
abstract class WokCraftMixin {
	@ModifyExpressionValue(method = "slotChangedCraftingGrid",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jaymoskitchen$taughtOnly(ItemStack made, @Local(argsOnly = true) Player player) {
		return made.is(WokBowl.STEAMER_ITEM) && !WokBowl.knows(player) ? ItemStack.EMPTY : made;
	}
}
