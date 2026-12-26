package com.jaymospowers.fight.testmixin;

import com.jaymospowers.fight.MeleeVeto;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: another mod's veto of a mob's attack, at the usual priority, as Kingdoms has. */
@Mixin(MeleeAttackGoal.class)
abstract class MeleeVetoMixin {
	@Shadow @Final protected PathfinderMob mob;

	@Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowersTest$veto(LivingEntity target, CallbackInfo ci) {
		if (MeleeVeto.held == this.mob) {
			MeleeVeto.asked++;
			ci.cancel();
		}
	}
}
