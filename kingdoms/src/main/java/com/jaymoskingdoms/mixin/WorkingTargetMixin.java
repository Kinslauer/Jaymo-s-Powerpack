package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game has a monster drop somebody three seconds after it last saw them, before one that digs or smashes is through the
 * wall between. While it's at work on a way to them ({@link FindAWay#working}) the three seconds wait; how long it keeps after
 * them in all is up to {@link com.jaymoskingdoms.fight.stealth.Senses}.
 */
@Mixin(TargetGoal.class)
abstract class WorkingTargetMixin {
	@Shadow
	@Final
	protected Mob mob;

	@ModifyExpressionValue(method = "canContinueToUse",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/sensing/Sensing;hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean jaymoskingdoms$atWork(boolean seen) {
		return seen || FindAWay.working(this.mob);
	}
}
