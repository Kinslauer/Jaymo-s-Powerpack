package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets blocks be sticky to pistons, and choose which blocks they stick to */
@Mixin(PistonStructureResolver.class)
public abstract class PistonStructureResolverMixin {
  @Inject(method = "isSticky", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$isSticky(BlockState state, CallbackInfoReturnable<Boolean> cir) {
    if (state.getBlock() instanceof IBlockExtension) {
      cir.setReturnValue(IBlockExtension.sticky(state));
    }
  }

  @Inject(method = "canStickToEachOther", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$canStickToEachOther(BlockState state1, BlockState state2, CallbackInfoReturnable<Boolean> cir) {
    if (state1.getBlock() instanceof IBlockExtension || state2.getBlock() instanceof IBlockExtension) {
      cir.setReturnValue(IBlockExtension.stickTogether(state1, state2));
    }
  }
}
