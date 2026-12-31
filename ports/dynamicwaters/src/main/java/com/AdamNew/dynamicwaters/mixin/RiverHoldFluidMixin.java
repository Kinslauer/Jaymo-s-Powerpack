package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.RiverHold;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A river's water is settled by {@link RiverHold} before Flowing Fluids' own tick (which cancels at the default order). */
@Mixin(value = FlowingFluid.class, priority = 950)
public class RiverHoldFluidMixin {
    @Inject(method = "tick", order = 950, at = @At("HEAD"), cancellable = true)
    private void dynamicwaters$riverHolds(ServerLevel level, BlockPos pos, BlockState state, FluidState fluid, CallbackInfo ci) {
        if (RiverHold.tick(level, pos, fluid)) ci.cancel();
    }
}
