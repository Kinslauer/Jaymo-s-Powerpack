package com.jaymospowers.mixin;

import com.jaymospowers.compat.ButterfingersFuture;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Butterfingers' machines are built only in the future: outside it a crafting table (and the inventory's grid, which
 * goes through the same method) shows no result for them ({@link ButterfingersFuture#mayCraft}).
 */
@Mixin(CraftingMenu.class)
public abstract class ButterfingersCraftMixin {
	@ModifyExpressionValue(method = "slotChangedCraftingGrid",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jaymospowers$futureOnly(ItemStack made, @Local(argsOnly = true) Player player) {
		return ButterfingersFuture.mayCraft(player, made) ? made : ItemStack.EMPTY;
	}
}
