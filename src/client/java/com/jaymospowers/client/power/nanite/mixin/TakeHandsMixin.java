package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.look.TakeLook;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Your own hands in first person: a thing you just took out is still printing in your hand (TakeLook), so your
 * game draws your nanite arm there instead of the finished thing until it's done.
 */
@Mixin(FirstPersonHandsAndItems.class)
public abstract class TakeHandsMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void nanotech$stillPrinting(final LocalPlayer player, final float partialTicks, final FirstPersonHandsAndItemsRenderState state, final CallbackInfo ci) {
		if (TakeLook.hidesHeld(player, false)) {
			state.mainHandItem = ItemStack.EMPTY;
			state.mainHandRenderState.clear();
		}
		if (TakeLook.hidesHeld(player, true)) {
			state.offHandItem = ItemStack.EMPTY;
			state.offHandRenderState.clear();
		}
	}
}
