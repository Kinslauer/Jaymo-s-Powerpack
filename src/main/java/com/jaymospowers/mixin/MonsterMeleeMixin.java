package com.jaymospowers.mixin;

import com.jaymospowers.fight.MonsterBlows;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's own monsters wind up before their blow lands ({@link MonsterBlows}). (Priority: as {@link ArmedMeleeMixin}.) */
@Mixin(value = MeleeAttackGoal.class, priority = 1100)
abstract class MonsterMeleeMixin {
	@Shadow @Final protected PathfinderMob mob;
	@Shadow protected abstract boolean canPerformAttack(LivingEntity target);
	@Shadow protected abstract void resetAttackCooldown();

	@Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$windUp(LivingEntity target, CallbackInfo ci) {
		if (MonsterBlows.nearby(this.mob)) {
			if (!MonsterBlows.busy(this.mob) && this.canPerformAttack(target)) {
				this.resetAttackCooldown();
				MonsterBlows.begin(this.mob, target);
			}
			ci.cancel();
		}
	}
}
