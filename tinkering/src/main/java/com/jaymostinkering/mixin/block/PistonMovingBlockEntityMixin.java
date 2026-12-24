package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets blocks other than the slime block throw entities when a piston moves them */
@Mixin(PistonMovingBlockEntity.class)
public abstract class PistonMovingBlockEntityMixin {
  @WrapOperation(method = "moveCollidedEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;is(Ljava/lang/Object;)Z", ordinal = 0))
  private static boolean jaymostinkering$slimeBlock(BlockState state, Object block, Operation<Boolean> original) {
    return original.call(state, block) || state.getBlock() instanceof IBlockExtension extension && extension.isSlimeBlock(state);
  }
}
