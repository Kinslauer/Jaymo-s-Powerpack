package com.jaymoskitchen.pw.freerun.moves.mixin;

import com.jaymoskitchen.pw.freerun.moves.Footing;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A brain's walk to a body ({@code MoveToTargetSink}: MCA's guards and villagers, piglins) goes to the block it stands
 * in ({@link Footing#cell}), not the ground under a player standing out over an edge.
 */
@Mixin(EntityTracker.class)
abstract class EntityTrackerFootingMixin {
	@WrapOperation(method = "currentBlockPosition",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;blockPosition()Lnet/minecraft/core/BlockPos;"))
	private BlockPos jaymoskitchen$footing(Entity entity, Operation<BlockPos> original) {
		return Footing.cell(entity);
	}
}
