package com.jaymoskingdoms.mixin.icyhorses;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents Icy's own order, spook and combat AI goals from competing with Kingdoms' Herding orders and shying.
 */
@Pseudo
@Mixin(targets = {
	"icy.betterhorses.net.goal.HorseStayGoal",
	"icy.betterhorses.net.goal.HorseFollowOwnerGoal",
	"icy.betterhorses.net.goal.HorseReturnHomeGoal",
	"icy.betterhorses.net.goal.HorseWanderBoundsGoal",
	"icy.betterhorses.net.goal.DefendOwnerGoal",
	"icy.betterhorses.net.goal.SpookGoal"
}, remap = false)
abstract class IcyGoalsMixin {
	@Inject(method = "canUse()Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$disableGoal(CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(false);
	}
}
