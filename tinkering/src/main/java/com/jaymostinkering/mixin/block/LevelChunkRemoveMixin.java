package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Tells a block its state was replaced while its block entity is still in the level */
@Mixin(LevelChunk.class)
public abstract class LevelChunkRemoveMixin {
  @Shadow @Final private Level level;

  @WrapOperation(method = "setBlockState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/lighting/LightEngine;hasDifferentLightProperties(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
  private boolean jaymostinkering$onRemove(BlockState oldState, BlockState newState, Operation<Boolean> original, BlockPos pos, BlockState state, int flags) {
    if (!level.isClientSide() && oldState.getBlock() instanceof IBlockExtension block) {
      block.onRemove(oldState, level, pos, newState, (flags & 64) != 0);
    }
    return original.call(oldState, newState);
  }
}
