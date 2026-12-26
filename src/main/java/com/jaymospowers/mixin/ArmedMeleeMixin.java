package com.jaymospowers.mixin;

import com.jaymospowers.fight.ArmedHumanoids;
import com.jaymospowers.fight.Swing;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// At a method's head the higher number runs later: other mods' vetoes (shields, dodges, orders to hold back) come first.
@Mixin(value = MeleeAttackGoal.class, priority = 1100)
abstract class ArmedMeleeMixin {
	@Shadow @Final protected PathfinderMob mob;
	@Shadow protected abstract boolean isTimeToAttack();
	@Shadow protected abstract void resetAttackCooldown();
	@Unique private boolean jaymospowers$armed;

	@Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$stroke(LivingEntity target, CallbackInfo ci) {
		if (ArmedHumanoids.nearby(this.mob)) {
			this.jaymospowers$armed = true;
			if (ArmedHumanoids.fight(this.mob, this.isTimeToAttack())) {
				this.resetAttackCooldown();
			}
			ci.cancel();
		} else if (this.jaymospowers$armed) {
			ArmedHumanoids.release(this.mob);
			if (Swing.busy(this.mob)) {
				ci.cancel();
			} else {
				this.jaymospowers$armed = false;
			}
		}
	}

	@Inject(method = "stop", at = @At("HEAD"))
	private void jaymospowers$release(CallbackInfo ci) {
		if (this.jaymospowers$armed) {
			ArmedHumanoids.release(this.mob);
			this.jaymospowers$armed = false;
		}
	}
}
