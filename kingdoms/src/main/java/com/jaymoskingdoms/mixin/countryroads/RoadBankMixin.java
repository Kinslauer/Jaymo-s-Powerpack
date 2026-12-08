package com.jaymoskingdoms.mixin.countryroads;

import io.github.profetgit.countryroads.paint.Canvas;
import io.github.profetgit.countryroads.plan.ChunkMask;
import io.github.profetgit.countryroads.plan.EdgePlan;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Surface water can also be placed after route planning. Read the column before the painter clears it. */
@Mixin(targets = "io.github.profetgit.countryroads.paint.RoadPainter", remap = false)
abstract class RoadBankMixin {
	@Shadow @Final private Canvas chunk;
	@Shadow @Final private BlockPos.MutableBlockPos pos;

	@Unique
	private int jaymoskingdoms$shallowSurface(int x, int z, int top) {
		int surface = chunk.surface(x, z);
		// The live canvas reports the first free block, the generation canvas the highest occupied block.
		if (surface < top - 1 || surface > top + 5) return Integer.MIN_VALUE;
		if (chunk.get(pos.set(x, surface, z)).isAir()) surface--;
		if (surface < top - 1 || surface > top + 4) return Integer.MIN_VALUE;
		for (int depth = 0; depth <= 4 && surface - depth >= chunk.minY(); depth++) {
			BlockState state = chunk.get(pos.set(x, surface - depth, z));
			if (!state.getFluidState().is(FluidTags.WATER) || state.isSolid()) {
				return depth > 0 && state.isSolid() && state.getFluidState().isEmpty() ? surface : Integer.MIN_VALUE;
			}
		}
		return Integer.MIN_VALUE;
	}

	@ModifyVariable(method = "road0", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 1)
	private int jaymoskingdoms$raiseWetRoad(int grade, int x, int z, int top, boolean half, float in, ChunkMask mask, int i) {
		if (mask.doorY[i] != Integer.MIN_VALUE || (mask.kind[i] != EdgePlan.GROUND && mask.kind[i] != EdgePlan.CAUSEWAY)) return grade;
		return Math.max(grade, jaymoskingdoms$shallowSurface(x, z, grade) + 1);
	}

	@Inject(method = "beside", at = @At("HEAD"), cancellable = true, require = 1)
	private void jaymoskingdoms$wetBank(int x, int z, int top, float distance, ChunkMask mask, int i, CallbackInfo ci) {
		if (distance >= 5 || (mask.kind[i] != EdgePlan.GROUND && mask.kind[i] != EdgePlan.CAUSEWAY)) return;
		int water = jaymoskingdoms$shallowSurface(x, z, top);
		if (water == Integer.MIN_VALUE) return;
		int bank = Math.max(top, water + 1) - (int) Math.ceil(distance);
		for (int y = bank; y >= water - 3; y--) {
			BlockState state = chunk.get(pos.set(x, y, z));
			if (!(state.isAir() || state.getFluidState().is(FluidTags.WATER)) || state.isSolid()) break;
			chunk.set(pos, (y == bank ? Blocks.GRAVEL : Blocks.DIRT).defaultBlockState());
		}
		ci.cancel();
	}
}
