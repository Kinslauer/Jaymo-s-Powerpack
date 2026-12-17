package com.jaymoskitchen.pw.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/** A mob's goals, from outside it (the combat's tempo asks whether a mob fights hand to hand: {@code Tempo}). */
@Mixin(Mob.class)
public interface MobGoalsAccessor {
	@Accessor("goalSelector")
	GoalSelector jaymoskitchen$goals();

	/** Its idle sound (a blow's warning when it has no attack sound of its own: {@code AttackTells.warning}). */
	@Invoker("getAmbientSound")
	@Nullable SoundEvent jaymoskitchen$ambientSound();
}
