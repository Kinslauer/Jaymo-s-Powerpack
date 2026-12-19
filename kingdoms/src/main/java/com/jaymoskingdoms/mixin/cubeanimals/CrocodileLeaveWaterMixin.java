package com.jaymoskingdoms.mixin.cubeanimals;

import com.jaymoskingdoms.wild.CrocodileSearch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.suprk.ufauna.entity.ai.crocodile.CrocodileLeaveWaterGoal;
import net.suprk.ufauna.entity.custom.CrocodileEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The crocodile's look for a bank to climb out on ({@link CrocodileSearch}): after finding none it waits before it looks
 * again, and it reads blocks only in loaded land (unloaded land reads as no water, no ground and no room, so nothing
 * there is picked).
 */
@Mixin(CrocodileLeaveWaterGoal.class)
abstract class CrocodileLeaveWaterMixin {
	@Shadow
	@Final
	private CrocodileEntity crocodile;
	@Unique
	private long jaymoskingdoms$lookAgain;

	@WrapOperation(method = "canUse", at = @At(value = "INVOKE",
		target = "Lnet/suprk/ufauna/entity/ai/crocodile/CrocodileLeaveWaterGoal;findLandTarget()Lnet/minecraft/core/BlockPos;"))
	private BlockPos jaymoskingdoms$lookLessOften(CrocodileLeaveWaterGoal goal, Operation<BlockPos> original) {
		Level level = this.crocodile.level();
		if (level.getGameTime() < this.jaymoskingdoms$lookAgain) {
			return null;
		}
		BlockPos found = original.call(goal);
		if (found == null) {
			this.jaymoskingdoms$lookAgain = CrocodileSearch.next(level, this.crocodile.getRandom());
		}
		return found;
	}

	@WrapOperation(method = "findLandTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasChunk(II)Z"))
	private boolean jaymoskingdoms$loadedColumn(Level level, int chunkX, int chunkZ, Operation<Boolean> original) {
		return CrocodileSearch.loaded(level, chunkX, chunkZ) && original.call(level, chunkX, chunkZ);
	}

	@WrapOperation(method = "findLandTarget", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
	private FluidState jaymoskingdoms$loadedFluid(Level level, BlockPos pos, Operation<FluidState> original) {
		return CrocodileSearch.loaded(level, pos) ? original.call(level, pos) : Fluids.EMPTY.defaultFluidState();
	}

	@WrapOperation(method = "findLandTarget", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState jaymoskingdoms$loadedBlock(Level level, BlockPos pos, Operation<BlockState> original) {
		return CrocodileSearch.loaded(level, pos) ? original.call(level, pos) : Blocks.AIR.defaultBlockState();
	}

	@WrapOperation(method = "findLandTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isEmptyBlock(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean jaymoskingdoms$loadedRoom(Level level, BlockPos pos, Operation<Boolean> original) {
		return CrocodileSearch.loaded(level, pos) && original.call(level, pos);
	}
}
