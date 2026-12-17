package com.jaymospowers.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/** A mob's goals, from outside it (the future's gunners give up their melee rush: {@code FutureGuns}). */
@Mixin(Mob.class)
public interface MobGoalsAccessor {
	@Accessor("goalSelector")
	GoalSelector jaymospowers$goals();

	/** Its target goals (a symbiote hive's crawlers and brutes go after herds and folk: {@code WebHive}). */
	@Accessor("targetSelector")
	GoalSelector jaymospowers$targets();

	/** Its idle sound (a blow's warning when it has no attack sound of its own: {@code AttackTells.warning}). */
	@Invoker("getAmbientSound")
	@Nullable SoundEvent jaymospowers$ambientSound();
}
