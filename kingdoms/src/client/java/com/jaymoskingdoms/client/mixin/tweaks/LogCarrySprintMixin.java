package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.LogCarryClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No sprinting with a log on your shoulder, or dragging one (LogCarryClient). */
@Mixin(LocalPlayer.class)
abstract class LogCarrySprintMixin {
	@Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noSprintWithLog(CallbackInfoReturnable<Boolean> cir) {
		if (LogCarryClient.holding()) {
			cir.setReturnValue(false);
		}
	}
}
