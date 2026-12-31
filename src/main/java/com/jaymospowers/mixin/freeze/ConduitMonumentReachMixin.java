package com.jaymospowers.mixin.freeze;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Earth &amp; Water (potatowolfie, all rights reserved; shipped unchanged, nothing of it copied) stands its conduit
 * monuments on pillars. Each chunk a piece touches raised the pillars under the whole piece again, also those too far
 * from it to be written, and every block out there was a warning in the log. A chunk now raises only the pillars that
 * start in it, so each is raised once, by a chunk that can reach all of it. The brines a monument starts with are looked
 * for in the same way: only where the land being made can be read and written.
 * Skipped when Earth &amp; Water isn't there.
 */
@Pseudo
@Mixin(targets = "potatowolfie.earth_and_water.structure.conduit_monument.ConduitMonumentGenerator$Piece", remap = false)
abstract class ConduitMonumentReachMixin {
	/** The widest a pillar may be: with its uneven edge it stays within the chunk beside the one it starts in. */
	@Unique
	private static final int WIDEST = 14;

	/** What a column of the piece rests on: read as air (so no pillar) for a column in another chunk. */
	@WrapOperation(method = "fillUnderStructure", require = 0, at = @At(value = "INVOKE", ordinal = 0,
		target = "Lnet/minecraft/world/level/WorldGenLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState jaymospowers$onlyThisChunksPillars(WorldGenLevel level, BlockPos pos, Operation<BlockState> original,
		WorldGenLevel same, BoundingBox chunk, RandomSource random) {
		boolean here = pos.getX() >= chunk.minX() && pos.getX() <= chunk.maxX() && pos.getZ() >= chunk.minZ() && pos.getZ() <= chunk.maxZ();
		return here ? original.call(level, pos) : Blocks.AIR.defaultBlockState();
	}

	@ModifyExpressionValue(method = "createTaperedPillar", require = 0, at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I"))
	private int jaymospowers$noWiderThanAChunk(int radius) {
		return Math.min(radius, WIDEST);
	}

	@WrapOperation(method = "spawnBrines", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/WorldGenLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
	private FluidState jaymospowers$onlyWithinReach(WorldGenLevel level, BlockPos pos, Operation<FluidState> original) {
		return level instanceof WorldGenRegion region && !region.isWithinWriteZone(pos) ? Fluids.EMPTY.defaultFluidState() : original.call(level, pos);
	}
}
