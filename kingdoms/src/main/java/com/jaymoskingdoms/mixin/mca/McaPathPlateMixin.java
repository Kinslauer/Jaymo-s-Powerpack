package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.fight.pathing.Climbing;
import com.jaymoskingdoms.mixin.NodeEvaluatorAccessor;
import net.conczin.mca.entity.ai.navigation.MCAWalkNodeEvaluator;
import net.minecraft.world.level.pathfinder.Node;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MCA's villagers plan their own climbs down a ladder beside them, through the trapdoor over it, from any side: never through
 * the side that trapdoor's plate stands on once it's open, or they walk into it and stick ({@link Climbing#unplated}; Andy's
 * archer on Selholm's watchtower, 2026-12-11).
 */
@Mixin(MCAWalkNodeEvaluator.class)
abstract class McaPathPlateMixin {
	@Inject(method = "getNeighbors", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$unplated(Node[] neighbors, Node pos, CallbackInfoReturnable<Integer> cir) {
		int count = cir.getReturnValueI();
		int kept = Climbing.unplated(((NodeEvaluatorAccessor)(Object)this).jaymoskingdoms$context(), neighbors, count, pos);
		if (kept != count) {
			cir.setReturnValue(kept);
		}
	}
}
