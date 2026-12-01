package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Sorties;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.SetWalkTargetFromAttackTargetIfTargetOutOfReach;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A guard going at a foe goes as its band does ({@link Sorties#approach}); anyone without a band's order walks at it as ever. */
@Mixin(SetWalkTargetFromAttackTargetIfTargetOutOfReach.class)
abstract class SortieApproachMixin {
	@ModifyReturnValue(method = "create(Ljava/util/function/Function;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;", at = @At("RETURN"))
	private static BehaviorControl<Mob> jaymoskingdoms$band(BehaviorControl<Mob> was) {
		return new BehaviorControl<>() {
			@Override
			public Behavior.Status getStatus() {
				return was.getStatus();
			}

			@Override
			public Set<MemoryModuleType<?>> getRequiredMemories() {
				return was.getRequiredMemories();
			}

			@Override
			public boolean tryStart(ServerLevel level, Mob body, long time) {
				return !Sorties.approach(body) && was.tryStart(level, body, time);
			}

			@Override
			public void tickOrStop(ServerLevel level, Mob body, long time) {
				was.tickOrStop(level, body, time);
			}

			@Override
			public void doStop(ServerLevel level, Mob body, long time) {
				was.doStop(level, body, time);
			}

			@Override
			public String debugString() {
				return was.debugString();
			}
		};
	}
}
