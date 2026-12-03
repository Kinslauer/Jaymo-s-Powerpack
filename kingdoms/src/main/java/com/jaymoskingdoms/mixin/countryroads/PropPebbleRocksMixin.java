package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPebbles;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Country Roads' roadside props (its milestones and their hidden stashes) lay stone buttons flat on the ground round the
 * stone as pebbles. Each one is laid as Jaymo's Powers' loose stone rocks instead (PebbleRocksMixin), so it can be picked up.
 */
@Mixin(targets = "io.github.profetgit.countryroads.paint.PropPainter", remap = false)
abstract class PropPebbleRocksMixin {
	@ModifyArg(method = "lay", at = @At(value = "INVOKE",
		target = "Lio/github/profetgit/countryroads/paint/Canvas;set(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"),
		index = 1, require = 0)
	private static BlockState jaymoskingdoms$looseRock(BlockPos pos, BlockState state) {
		return RoadPebbles.swap(state, (int) pos.asLong());
	}
}
