package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.fight.pathing.Doorways;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.conczin.mca.entity.ai.brain.tasks.SmarterOpenDoorsTask;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * MCA's villagers leave a trapdoor over a ladder open while their path still goes through it ({@link Doorways#inUse}): its
 * door task counts the hatch as still being passed, so it's shut behind them once they're through, not as they reach it.
 */
@Mixin(SmarterOpenDoorsTask.class)
abstract class McaHatchHeldMixin {
	@WrapOperation(method = "closeDoors", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/ai/brain/tasks/SmarterOpenDoorsTask;hasOtherMobReachedToggleable(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;)Z"))
	private static boolean jaymoskingdoms$hatchInUse(LivingEntity entity, BlockPos pos, Operation<Boolean> original) {
		return original.call(entity, pos) || Doorways.inUse(entity, pos);
	}
}
