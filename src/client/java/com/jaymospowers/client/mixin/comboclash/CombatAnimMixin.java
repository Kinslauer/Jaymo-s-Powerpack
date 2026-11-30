package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.compat.ComboClashClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * A dash of Combo Clash's that gives way to a blow of ours eases out instead of dropping in one frame
 * ({@link ComboClashClient#easeOut}). Combo Clash is "Combo Clash" by HanHoYoung, shipped unmodified; nothing of it is
 * copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.CombatAnim", remap = false)
abstract class CombatAnimMixin {
	@WrapOperation(method = "giveWay(Lnet/minecraft/client/player/AbstractClientPlayer;)V",
		at = @At(value = "INVOKE", target = "Lcom/comboclash/client/anim/AnimState;cut()V"))
	private static void jaymospowers$easeDash(@Coerce Object animation, Operation<Void> original, AbstractClientPlayer player) {
		if (!ComboClashClient.easeOut(player, animation)) {
			original.call(animation);
		}
	}
}
