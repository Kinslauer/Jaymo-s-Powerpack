package com.jaymospowers.client.mixin.comboclash;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Andy (2026-11-29): "tame the hit sounds and reactions". As a blow lands, Combo Clash's client shakes the body struck
 * ({@code HitFeel.onHit}: 0.045 a light blow, 0.08 a heavy, 0.1 a slam) and kicks the camera of whoever dealt or took it:
 * both are cut to {@link #SHAKE} and {@link #KICK} of theirs. They still go by the blow's kind, which the server now gives
 * as heavy only for a held blow (its fourth blow lands as a plain one, {@code ComboClashCompat}). Combo Clash is "Combo
 * Clash" by HanHoYoung, shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.HitFeel", remap = false)
abstract class HitFeelMixin {
	/** The share of Combo Clash's own shake of the struck body, and of its camera kick, that's left. */
	private static final float SHAKE = 0.6F, KICK = 0.55F;
	private static final String ON_HIT = "onHit(Lcom/comboclash/net/S2CHit;)V";

	@ModifyConstant(method = ON_HIT, constant = {@Constant(floatValue = 0.045F), @Constant(floatValue = 0.08F), @Constant(floatValue = 0.1F)})
	private static float jaymospowers$bodyShake(float amount) {
		return amount * SHAKE;
	}

	@WrapOperation(method = ON_HIT, at = @At(value = "INVOKE", target = "Lcom/comboclash/client/ClientCombat;kick(FI)V"))
	private static void jaymospowers$cameraKick(float strength, int ticks, Operation<Void> original) {
		original.call(strength * KICK, ticks);
	}
}
