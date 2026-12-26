package com.jaymospowers.fishing.mixin;

import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whom a mob keeps away from (fish stop fleeing every player in sight: {@code FishLife}). */
@Mixin(AvoidEntityGoal.class)
public interface AvoidGoalAccess {
	@Accessor("avoidClass")
	Class<?> jaymospowers$avoids();
}
