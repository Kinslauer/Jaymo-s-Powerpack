package com.jaymospowers.mixin;

import com.jaymospowers.fight.ArmedHumanoids;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.SpearApproach;
import net.minecraft.world.entity.ai.behavior.SpearAttack;
import net.minecraft.world.entity.ai.behavior.SpearRetreat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Let the regular melee action take over from a kinetic charge. */
@Mixin({SpearApproach.class, SpearAttack.class, SpearRetreat.class})
abstract class ArmedSpearBrainMixin {
	@Inject(method = "ableToAttack", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$melee(PathfinderMob mob, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && ArmedHumanoids.nearby(mob)) {
			cir.setReturnValue(false);
		}
	}
}
