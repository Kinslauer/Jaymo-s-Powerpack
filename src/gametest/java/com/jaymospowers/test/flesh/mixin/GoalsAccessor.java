package com.jaymospowers.test.flesh.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Test-only: what a mob would do of itself, to take it away. */
@Mixin(Mob.class)
public interface GoalsAccessor {
	@Accessor("goalSelector")
	GoalSelector flesh$goals();

	@Accessor("targetSelector")
	GoalSelector flesh$targets();
}
