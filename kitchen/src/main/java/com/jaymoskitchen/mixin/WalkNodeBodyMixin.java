package com.jaymoskitchen.mixin;

import com.jaymoskitchen.ragdoll.BodyBlocks;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy: mobs and villagers walk round dead bodies ({@link BodyBlocks}). Ground a body lies on is a danger to a walking
 * mob's path: crossed only when there's no other way.
 */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeBodyMixin extends NodeEvaluator {
	@Inject(method = "getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;",
		at = @At("RETURN"), cancellable = true)
	private void jaymoskitchen$roundBodies(PathfindingContext context, int x, int y, int z, CallbackInfoReturnable<PathType> cir) {
		if (cir.getReturnValue() == PathType.WALKABLE && this.mob != null && BodyBlocks.onBody(this.mob.level(), x, y, z)) {
			cir.setReturnValue(PathType.DAMAGING_IN_NEIGHBOR);
		}
	}
}
