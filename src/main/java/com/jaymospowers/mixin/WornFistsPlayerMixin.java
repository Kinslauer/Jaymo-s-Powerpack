package com.jaymospowers.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A weapon that breaks on a blow and isn't the main hand's is taken to be the off hand's, which is then emptied. A worn
 * fist weapon ({@link com.jaymospowers.baubles.HandPlace}) is neither: what the off hand holds stays.
 */
@Mixin(Player.class)
abstract class WornFistsPlayerMixin {
	@WrapOperation(method = "itemAttackInteraction", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymospowers$keepOffhand(Player self, InteractionHand hand, ItemStack stack, Operation<Void> original) {
		if (hand != InteractionHand.OFF_HAND || self.getOffhandItem().isEmpty()) {
			original.call(self, hand, stack);
		}
	}
}
