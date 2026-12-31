package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.RiverHold;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps Flowing Fluids' random ticks (drying up, settling) off a river's water; applied after its own mixin. */
@Mixin(value = WaterFluid.class, priority = 1110)
public class RiverHoldRandomTickMixin {
    @Dynamic("randomTick is added to WaterFluid by Flowing Fluids' MixinWaterFluid")
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true, require = 0)
    private void dynamicwaters$riverHolds(ServerLevel level, BlockPos pos, FluidState fluid, RandomSource random, CallbackInfo ci) {
        if (RiverHold.tick(level, pos, fluid)) ci.cancel();
    }
}
