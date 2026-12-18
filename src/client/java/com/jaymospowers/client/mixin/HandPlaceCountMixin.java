package com.jaymospowers.client.mixin;

import com.jaymospowers.baubles.HandPlace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.llamalad7.mixinextras.sugar.Local;

/**
 * The Hands place shows how many things are on the wrists, 1 or 2 (Andy's pick, like hidden blades): boxing's pieces are
 * one a stack, each with its own wear, so the slot holds the one shown and its number says two are on
 * ({@link HandPlace#shownCount}).
 */
@Mixin(AbstractContainerScreen.class)
abstract class HandPlaceCountMixin {
	@ModifyArg(method = "extractSlot", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V"),
		index = 4)
	private String jaymospowers$wristCount(String text, @Local(argsOnly = true) Slot slot) {
		var player = Minecraft.getInstance().player;
		if (text != null || player == null) {
			return text;
		}
		String count = HandPlace.shownCount(player, slot);
		return count == null ? text : count;
	}
}
