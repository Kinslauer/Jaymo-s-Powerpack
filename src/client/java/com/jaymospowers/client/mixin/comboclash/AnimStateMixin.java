package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.combat.HeavyHoldClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A held heavy's clip waits at the end of its wind-up ({@link HeavyHoldClient}). Combo Clash is "Combo Clash" by HanHoYoung,
 * shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.anim.AnimState", remap = false)
abstract class AnimStateMixin {
	@Shadow
	public static long clock;
	@Shadow
	private float speed;

	@ModifyReturnValue(method = "elapsed(F)F", at = @At("RETURN"))
	private float jaymospowers$heavyWaits(float elapsed, float now) {
		return elapsed - HeavyHoldClient.behind(this, now - clock) * this.speed;
	}
}
