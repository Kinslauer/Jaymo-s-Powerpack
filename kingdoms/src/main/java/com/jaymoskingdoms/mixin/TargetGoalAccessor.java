package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a target-finding goal looks for, so {@code seas.BloodScent} can take a shark's hunting of players and leave its fishing. */
@Mixin(NearestAttackableTargetGoal.class)
public interface TargetGoalAccessor {
	@Accessor("targetType")
	Class<?> jaymoskingdoms$targetType();
}
