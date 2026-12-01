package com.jaymospowers.mixin.interactic;

import com.jaymospowers.core.PickupChoice;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Interactic Renewed (MIT; optional, shipped unchanged, nothing of it copied): auto pickup counts as on for a player
 * who has right-click pickup off ({@link PickupChoice}). Its item filter still has its say after that.
 */
@Pseudo
@Mixin(targets = "interactic.util.Helpers", remap = false)
abstract class InteracticHelpersMixin {
	@ModifyExpressionValue(method = "canPlayerPickUpItem", at = @At(value = "INVOKE",
		target = "Linteractic/util/InteracticConfig;autoPickup()Z"), require = 0)
	private static boolean jaymospowers$walkOver(boolean autoPickup, @Local(argsOnly = true) Player player) {
		return autoPickup || PickupChoice.walksOver(player);
	}
}
