package com.jaymoskingdoms.mixin.holddroptothrow;

import com.jaymoskingdoms.forms.Lasso;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged): holding Q with a Kingdoms lasso launches {@link Lasso.Loop}
 * directly instead of throwing the item away, mirroring KKP's ranged lead toss.
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.Throwing", remap = false)
abstract class HoldDropLassoMixin {
	@Inject(
		method = "throwFrom",
		at = @At(value = "INVOKE", target = "Ldev/kkp/holddrop/mc/Net;pose(Lnet/minecraft/server/level/ServerPlayer;Z)V", shift = At.Shift.AFTER),
		cancellable = true,
		require = 0
	)
	private static void jaymoskingdoms$tossLasso(ServerPlayer player, int slot, float power, CallbackInfo ci) {
		if (slot < 0 || slot >= 9 || slot != player.getInventory().getSelectedSlot()) {
			return;
		}
		if (player.getMainHandItem().is(Lasso.ITEM) && Lasso.tossFromDrop(player, power)) {
			ci.cancel();
		}
	}
}
