package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.RiverHold;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Called for every block changed in a loaded level, with what was there: tells {@link RiverHold} of holes dug in a bank. */
@Mixin(ServerLevel.class)
public class RiverOpenedMixin {
    @Inject(method = "updatePOIOnBlockStateChange", at = @At("HEAD"))
    private void dynamicwaters$riverOpened(BlockPos pos, BlockState old, BlockState now, CallbackInfo ci) {
        RiverHold.changed((ServerLevel) (Object) this, pos, old, now);
    }
}
