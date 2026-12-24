package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets a block say how mobs path over it */
@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin {
  @Inject(method = "getPathTypeFromState", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$blockPathType(BlockGetter level, BlockPos pos, CallbackInfoReturnable<PathType> cir) {
    BlockState state = level.getBlockState(pos);
    if (state.getBlock() instanceof IBlockExtension block) {
      PathType type = block.getBlockPathType(state, level, pos, null);
      if (type != null) {
        cir.setReturnValue(type);
      }
    }
  }
}
