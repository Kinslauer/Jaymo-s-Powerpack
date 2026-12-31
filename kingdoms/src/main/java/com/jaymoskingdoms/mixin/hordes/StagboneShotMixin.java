package com.jaymoskingdoms.mixin.hordes;

import com.jaymoskingdoms.night.undead.BoneBodies;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A Stagbone looses its arrows from further off ({@link BoneBodies#shotRange}). */
@Mixin(RangedBowAttackGoal.class)
abstract class StagboneShotMixin {
	@Shadow
	@Final
	private Monster mob;

	@ModifyExpressionValue(method = "tick", at = @At(value = "FIELD",
		target = "Lnet/minecraft/world/entity/ai/goal/RangedBowAttackGoal;attackRadiusSqr:F"))
	private float jaymoskingdoms$huntersRange(float radiusSqr) {
		return BoneBodies.shotRange(this.mob, radiusSqr);
	}
}
