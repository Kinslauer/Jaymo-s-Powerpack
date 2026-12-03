package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.compat.ComboClashClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While one of our dodges has the body, Combo Clash's motion isn't drawn on it ({@link ComboClashClient#dodgeHasBody}):
 * a dash out of a swing plays clean from its first frame (Andy, 2026-12-03: "the cancel should actually cancel the
 * previous animation and clearly play the dash"), even before its server's cut of the swing arrives. Combo Clash is
 * "Combo Clash" by HanHoYoung, shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.anim.PlayerPoser", remap = false)
abstract class PlayerPoserMixin {
	@Inject(method = "apply(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/client/player/AbstractClientPlayer;)V",
		at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$dodgeHasBody(HumanoidModel<?> model, AbstractClientPlayer player, CallbackInfo ci) {
		if (ComboClashClient.dodgeHasBody(player)) {
			ci.cancel();
		}
	}
}
