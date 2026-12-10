package com.jaymoskitchen.pw.freerun.moves.mixin;

import com.jaymoskitchen.pw.freerun.moves.NpcClimb;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A climber's way ({@link NpcClimb}): up edges as high as it reaches ({@link NpcClimb#reach}: two blocks of steps where
 * vanilla takes one, three with a foe, about six for a fighter light enough to climb a wall's face), and over fences and
 * walls. How high it reaches is read once per search, when it starts. Vanilla's own check that there's room to rise up
 * the near side of each step stands, so a way up a wall is only planned where the body fits up it.
 */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeClimbMixin extends NodeEvaluator {
	@Unique
	private boolean jaymoskitchen$climber;
	/** How high (blocks) this search's mob climbs ({@link NpcClimb#reach}). */
	@Unique
	private double jaymoskitchen$reach;

	@Inject(method = "prepare", at = @At("TAIL"))
	private void jaymoskitchen$climber(PathNavigationRegion level, Mob entity, CallbackInfo ci) {
		this.jaymoskitchen$reach = NpcClimb.reach(entity);
		this.jaymoskitchen$climber = this.jaymoskitchen$reach > 0.0;
	}

	@Inject(method = "getMobJumpHeight", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$climbHeight(CallbackInfoReturnable<Double> cir) {
		if (this.jaymoskitchen$climber) {
			cir.setReturnValue(Math.max(this.jaymoskitchen$reach, (double)this.mob.maxUpStep()));
		}
	}

	/** As many blocks of steps up (each a block) as it reaches, not one. */
	@ModifyExpressionValue(method = "getNeighbors", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;floor(F)I"))
	private int jaymoskitchen$climbSteps(int jumpSize) {
		return this.jaymoskitchen$climber ? Math.max(jumpSize, Mth.floor(this.jaymoskitchen$reach)) : jumpSize;
	}

	@ModifyExpressionValue(method = "findAcceptedNode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/pathfinder/WalkNodeEvaluator;canWalkOverFences()Z"))
	private boolean jaymoskitchen$overFences(boolean can) {
		return can || this.jaymoskitchen$climber;
	}
}
