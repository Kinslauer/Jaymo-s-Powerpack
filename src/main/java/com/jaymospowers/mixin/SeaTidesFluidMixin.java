package com.jaymospowers.mixin;

import com.jaymospowers.water.SeaTides;
import com.jaymospowers.water.VillageFountains;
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
 * <p>
 * Injection order 900, ahead of Flowing Fluids' own head-of-tick hook (1000), which takes every water tick over: held water is
 * still left alone with it installed (Andy's picks, 2026-12-10). Its random-tick refill and evaporation are held off in
 * {@link SeaTidesRandomTickMixin}.
 */
@Mixin(value = FlowingFluid.class, priority = 900)
abstract class SeaTidesFluidMixin {
	@Inject(method = "tick", order = 900, at = @At("HEAD"), cancellable = true)
	private void jaymospowers$tideHolds(ServerLevel level, BlockPos pos, BlockState state, FluidState fluid, CallbackInfo ci) {
		if (SeaTides.held(level, pos) || (VillageFountains.held(level, pos) && fluid.is(net.minecraft.tags.FluidTags.WATER))) {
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
