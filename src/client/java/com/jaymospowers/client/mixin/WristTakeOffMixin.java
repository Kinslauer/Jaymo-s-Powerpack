package com.jaymospowers.client.mixin;

import com.jaymospowers.boxing.Wrists;
import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sneak + use with a hand empty, aiming at nothing, takes that wrist's boxing piece off into the hand ({@link Wrists}),
 * as a hidden blade comes off: each hand in turn (the main first), once neither an entity nor a block took the click.
 */
@Mixin(Minecraft.class)
abstract class WristTakeOffMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@Shadow
	public @Nullable HitResult hitResult;

	@Inject(method = "startUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isEmpty()Z", ordinal = 1), cancellable = true)
	private void jaymospowers$takeOffPiece(CallbackInfo ci, @Local InteractionHand hand, @Local ItemStack heldItem) {
		LocalPlayer self = this.player;
		if (self == null || !heldItem.isEmpty() || !self.isShiftKeyDown() || this.hitResult != null && this.hitResult.getType() != HitResult.Type.MISS) {
			return;
		}
		int wrist = Wrists.wrist(hand);
		if (Wrists.get(self, wrist).isEmpty()) {
			return;
		}
		ClientPlayNetworking.send(new Wrists.TakeOff(wrist));
		ci.cancel();
	}
}
