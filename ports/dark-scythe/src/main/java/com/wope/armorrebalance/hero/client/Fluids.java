package com.wope.armorrebalance.hero.client;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;

public final class Fluids {
   private Fluids() {
   }

   public static Identifier texture(FluidState state, BlockAndTintGetter level, BlockPos pos) {
      return IClientFluidTypeExtensions.of(state).getStillTexture(state, level, pos);
   }

   public static int tint(FluidState state, BlockAndTintGetter level, BlockPos pos) {
      return IClientFluidTypeExtensions.of(state).getTintColor(state, level, pos);
   }
}
