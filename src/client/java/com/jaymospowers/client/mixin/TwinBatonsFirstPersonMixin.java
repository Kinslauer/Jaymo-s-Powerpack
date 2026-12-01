package com.jaymospowers.client.mixin;

import com.jaymospowers.client.armory.TwinBatonsClient;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your own twin batons in first person: the second is drawn in the free hand (TwinBatonsClient). */
@Mixin(FirstPersonHandsAndItems.class)
abstract class TwinBatonsFirstPersonMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymospowers$secondBaton(LocalPlayer player, float partialTicks, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		TwinBatonsClient.firstPerson(player, state);
	}
}
