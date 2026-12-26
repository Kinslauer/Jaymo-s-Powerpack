package com.jaymospowers.mixin;

import com.jaymospowers.fight.ArmedHumanoids;
import net.minecraft.world.entity.ai.goal.SpearUseGoal;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Let the regular melee action take over from a kinetic charge. */
@Mixin(SpearUseGoal.class)
abstract class ArmedSpearGoalMixin {
	@Shadow @Final private Monster mob;

	@Inject(method = "ableToAttack", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$melee(CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && ArmedHumanoids.nearby(mob)) {
			cir.setReturnValue(false);
		}
	}
}
