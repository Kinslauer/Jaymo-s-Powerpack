package com.jaymospowers.mixin;

import com.jaymospowers.fight.ZombieLunge;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Zombies and husks lunge ({@link ZombieLunge}): the goal goes in with the melee goal, so every zombie that keeps the game's
 * own goals has it (drowned and zombified piglins set their own and don't).
 */
@Mixin(Zombie.class)
abstract class ZombieLungeMixin {
	@Inject(method = "addBehaviourGoals", at = @At("TAIL"))
	private void jaymospowers$lunge(CallbackInfo ci) {
		if (ZombieLunge.on()) {
			((MobGoalsAccessor) (Object) this).jaymospowers$goals().addGoal(1, new ZombieLunge((PathfinderMob) (Object) this));
		}
	}
}
