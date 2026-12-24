package com.jaymostinkering.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import slimeknights.mantle.block.InventoryBlock;

/** Mantle's inventory blocks drop their items through the item handler, which replaces the block entity's own dropping */
@Mixin(BlockEntity.class)
public abstract class BlockEntityRemovalMixin {
  @Shadow protected @Nullable Level level;

  @Inject(method = "preRemoveSideEffects", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$inventoryBlockDrops(BlockPos pos, BlockState state, CallbackInfo ci) {
    if (level != null && state.getBlock() instanceof InventoryBlock block) {
      block.dropInventoryOnRemove(state, level, pos);
      ci.cancel();
    }
  }
}
