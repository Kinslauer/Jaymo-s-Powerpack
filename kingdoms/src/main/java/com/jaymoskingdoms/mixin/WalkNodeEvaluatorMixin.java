package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Climbing;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.fight.pathing.Passages;
import com.jaymoskingdoms.Sorties;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The fighting AI's ways through (patch 6): a fighter's paths climb ladders and vines ({@link Climbing}), starting where it
 * hangs when it's on one, and go through shut fence gates, and iron doors with a switch beside them, that it can open
 * ({@link Passages}); a wooden door locked against it is an iron door to its path ({@link Locks#pathType}).
 * A person's path counts a ditch dear ({@link Sorties#ditches}), and in their own day, open ground dearer than a road
 * ({@link com.jaymoskingdoms.DayPlans#roads}).
 */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin {
	@Shadow
	protected abstract Node getStartNode(BlockPos pos);

	/** Whether this search's mob plans climbs ({@link Climbing#climber}): 0 not asked yet, 1 yes, 2 no. Asked once a search, not at each node. */
	@Unique
	private byte jaymoskingdoms$climber;

	@Inject(method = "prepare", at = @At("HEAD"))
	private void jaymoskingdoms$newSearch(PathNavigationRegion region, Mob mob, CallbackInfo ci) {
		this.jaymoskingdoms$climber = 0;
	}

	@Inject(method = "getNeighbors", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$climbs(Node[] neighbors, Node pos, CallbackInfoReturnable<Integer> cir) {
		int count = cir.getReturnValueI();
		Sorties.ditches(((NodeEvaluatorAccessor)(Object)this).jaymoskingdoms$mob(), neighbors, count, pos);
		com.jaymoskingdoms.DayPlans.roads(((NodeEvaluatorAccessor)(Object)this).jaymoskingdoms$mob(), neighbors, count);
		if (this.jaymoskingdoms$climber == 0) {
			this.jaymoskingdoms$climber = Climbing.climber(((NodeEvaluatorAccessor)(Object)this).jaymoskingdoms$mob()) ? (byte)1 : (byte)2;
		}
		int more = Climbing.neighbors((WalkNodeEvaluator)(Object)this, neighbors, count, pos, this.jaymoskingdoms$climber == 1);
		if (more != count) {
			cir.setReturnValue(more);
		}
	}

	@Inject(method = "getStart", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$startOnLadder(CallbackInfoReturnable<Node> cir) {
		BlockPos at = Climbing.start(((NodeEvaluatorAccessor)(Object)this).jaymoskingdoms$mob());
		if (at != null) {
			cir.setReturnValue(this.getStartNode(at));
		}
	}

	@Inject(method = "getPathTypeOfMob", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$opens(PathfindingContext context, int x, int y, int z, Mob mob, CallbackInfoReturnable<PathType> cir) {
		PathType was = cir.getReturnValue();
		PathType now = Locks.pathType(context, x, y, z, mob, Passages.type(context, x, y, z, mob, was));
		if (now != was) {
			cir.setReturnValue(now);
		}
	}
}
