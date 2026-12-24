package com.jaymostinkering.mixin.block;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets a beacon beam block give the beam a colour of its own in place of its dye's */
@Mixin(BeaconBlockEntity.class)
public abstract class BeaconBlockEntityMixin {
  @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/DyeColor;getTextureDiffuseColor()I"))
  private static int jaymostinkering$beamColor(DyeColor dye, Operation<Integer> original, Level level, BlockPos pos, @Local(ordinal = 1) BlockState state, @Local(ordinal = 1) BlockPos checkPos) {
    if (state.getBlock() instanceof IBlockExtension block) {
      Integer color = block.getBeaconColorMultiplier(state, level, checkPos, pos);
      if (color != null) {
        return ARGB.opaque(color);
      }
    }
    return original.call(dye);
  }
}
