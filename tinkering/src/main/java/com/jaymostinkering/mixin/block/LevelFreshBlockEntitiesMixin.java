package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.FreshBlockEntities;
import com.jaymostinkering.neo.common.extensions.IBlockEntityExtension;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/** Tells new block entities they are loaded right before block entities tick, see {@link FreshBlockEntities}. */
@Mixin(Level.class)
public abstract class LevelFreshBlockEntitiesMixin implements FreshBlockEntities {
  @Unique
  private List<BlockEntity> jaymostinkering$fresh = new ArrayList<>();

  @Override
  public void jaymostinkering$addFresh(BlockEntity blockEntity) {
    jaymostinkering$fresh.add(blockEntity);
  }

  @Inject(method = "tickBlockEntities", at = @At("HEAD"))
  private void jaymostinkering$loadFresh(CallbackInfo ci) {
    if (!jaymostinkering$fresh.isEmpty()) {
      // one that loads another chunk adds to the next tick's list
      List<BlockEntity> loading = jaymostinkering$fresh;
      jaymostinkering$fresh = new ArrayList<>();
      for (BlockEntity blockEntity : loading) {
        if (!blockEntity.isRemoved() && blockEntity instanceof IBlockEntityExtension extension) {
          extension.onLoad();
        }
      }
    }
  }
}
