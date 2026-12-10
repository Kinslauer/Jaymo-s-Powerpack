package com.jaymospowers.mixin;

import com.jaymospowers.water.SeaTides;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Water the tide holds ({@link SeaTides#held}) stays as the tide set it: it doesn't drain or spread when it ticks, and the
 * sea beside it doesn't pour into it (a lowered edge stays low until the tide brings it back).
 */
@Mixin(FlowingFluid.class)
abstract class SeaTidesFluidMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$tideHolds(ServerLevel level, BlockPos pos, BlockState state, FluidState fluid, CallbackInfo ci) {
		if (SeaTides.held(level, pos)) {
			ci.cancel();
		}
	}

	@Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$tideKeepsOut(LevelAccessor level, BlockPos pos, BlockState state, Direction direction, FluidState fluid, CallbackInfo ci) {
		if (SeaTides.held(level, pos)) {
			ci.cancel();
		}
	}
}
