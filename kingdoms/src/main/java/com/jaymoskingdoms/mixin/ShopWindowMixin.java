package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.ShopWindow;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A trader's offers reach the player (as their trades open, and as they restock or learn a new one): one who keeps a real
 * shop shows them in the shop window instead ({@link ShopWindow#offered}).
 */
@Mixin(ServerPlayer.class)
abstract class ShopWindowMixin {
	@Inject(method = "sendMerchantOffers", at = @At("TAIL"))
	private void jaymoskingdoms$shop(CallbackInfo ci) {
		ShopWindow.offered((ServerPlayer)(Object)this);
	}
}
