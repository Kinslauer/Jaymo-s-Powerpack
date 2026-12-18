package com.jaymospowers.client.mixin;

import com.jaymospowers.combat.Guard;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy's KingdomCome: Combat - Continue pick d7, 2026-12-18: "Holding the guard slows you to 75%. Sprint stays") A raised
 * weapon guard or shield walks at {@link #GUARD_WALK} of your pace, not vanilla's fifth for any item in use. Bare fists'
 * guard is slowed the same in {@code FightInputMixin}.
 */
@Mixin(LocalPlayer.class)
abstract class GuardWalkMixin {
	/** Walking pace with a guard raised (share of the full). */
	private static final float GUARD_WALK = 0.75F;

	@Inject(method = "itemUseSpeedMultiplier", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$guardWalk(CallbackInfoReturnable<Float> cir) {
		if (cir.getReturnValue() < GUARD_WALK && Guard.raised((LocalPlayer) (Object) this)) {
			cir.setReturnValue(GUARD_WALK);
		}
	}
}
