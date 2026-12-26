package com.jaymospowers.mixin;

import com.jaymospowers.fight.Swing;
import com.jaymospowers.fight.ZombieSwords;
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

@Mixin(MeleeAttackGoal.class)
abstract class ZombieSwordMixin {
	@Shadow @Final protected PathfinderMob mob;
	@Shadow protected abstract boolean isTimeToAttack();
	@Shadow protected abstract void resetAttackCooldown();
	@Unique private boolean jaymospowers$armed;

	@Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$stroke(LivingEntity target, CallbackInfo ci) {
		if (ZombieSwords.nearby(this.mob)) {
			this.jaymospowers$armed = true;
			// Start far enough out for two sword tips to cross before either edge reaches a body.
			boolean ready = this.isTimeToAttack() && this.mob.distanceToSqr(target) <= 2.8 * 2.8
				&& this.mob.getSensing().hasLineOfSight(target);
			if (ZombieSwords.fight(this.mob, ready)) {
				this.resetAttackCooldown();
			}
			ci.cancel();
		} else if (this.jaymospowers$armed) {
			ZombieSwords.release(this.mob);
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
			ZombieSwords.release(this.mob);
			this.jaymospowers$armed = false;
		}
	}
}
