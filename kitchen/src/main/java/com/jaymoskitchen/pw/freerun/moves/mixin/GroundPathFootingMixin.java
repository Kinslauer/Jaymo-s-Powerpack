package com.jaymoskitchen.pw.freerun.moves.mixin;

import com.jaymoskitchen.pw.freerun.moves.Footing;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A way planned to a body (a mob's melee chase: zombies, vindicators, skeletons closing in) goes to the block it stands
 * in ({@link Footing#cell}), not the ground under a player standing out over an edge.
 */
@Mixin(GroundPathNavigation.class)
abstract class GroundPathFootingMixin {
	@WrapOperation(method = "createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;blockPosition()Lnet/minecraft/core/BlockPos;"))
	private BlockPos jaymoskitchen$footing(Entity entity, Operation<BlockPos> original) {
		return Footing.cell(entity);
	}
}
