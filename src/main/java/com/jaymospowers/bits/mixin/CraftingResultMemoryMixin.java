package com.jaymospowers.bits.mixin;

import com.jaymospowers.bits.Deconstruct;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * As the crafting grid (the inventory's or a crafting table's) shows what it makes: a piece that doesn't stack remembers
 * what went into it, so taking it apart gives those back ({@link Deconstruct#remember}).
 */
@Mixin(CraftingMenu.class)
abstract class CraftingResultMemoryMixin {
	@ModifyArg(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"), index = 1)
	private static ItemStack jaymospowers$remember(ItemStack result, @Local(argsOnly = true) CraftingContainer grid) {
		return Deconstruct.remember(result, grid);
	}
}
