package com.jaymospowers.client.mixin;

import com.jaymospowers.baubles.HandPlace;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Your own guard can be a fist weapon worn on the hands, with the main hand empty ({@link HandPlace}). */
@Mixin(LocalPlayer.class)
abstract class WornFistsLocalPlayerMixin {
	@WrapOperation(method = "startUsingItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$guardWithFists(LocalPlayer self, InteractionHand hand, Operation<ItemStack> original) {
		ItemStack held = original.call(self, hand);
		return held.isEmpty() && hand == InteractionHand.MAIN_HAND ? HandPlace.guardFists(self) : held;
	}
}
