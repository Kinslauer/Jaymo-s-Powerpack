package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.blossomland.WinterBoughs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A tree's own cherry, oak, birch, maple and ginkgo leaves tick now and then, so that on Mohknee they can shed in winter
 * ({@link WinterBoughs}). A leaf about to decay is left to that.
 */
@Mixin(LeavesBlock.class)
abstract class WinterBoughsMixin {
	@Inject(method = "isRandomlyTicking", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$sheds(BlockState state, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() && WinterBoughs.sheds(state)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$shed(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (state.getValue(LeavesBlock.DISTANCE) < LeavesBlock.DECAY_DISTANCE && WinterBoughs.sheds(state) && WinterBoughs.season(state, level, pos)) {
			ci.cancel();
		}
	}
}
