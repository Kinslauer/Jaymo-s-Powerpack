package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.tactics.ClosingLunge;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A fighter in its closing lunge ({@link ClosingLunge}) minds nothing else: its goals, its brain and its steering wait. At a
 * method's head the higher number runs later, so whatever else holds a mob (a stun, a scene, a grapple) comes first.
 */
@Mixin(value = Mob.class, priority = 1500)
abstract class ClosingLungeMixin {
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$lunge(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		if (ClosingLunge.step(mob)) {
			mob.setZza(0.0F);
			mob.setXxa(0.0F);
			mob.setJumping(false);
			ci.cancel();
		}
	}
}
