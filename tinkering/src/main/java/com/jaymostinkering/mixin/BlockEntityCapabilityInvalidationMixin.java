package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.util.LazyOptional;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A removed block entity (broken, replaced or unloaded) invalidates the capabilities handed out from it */
@Mixin(BlockEntity.class)
public abstract class BlockEntityCapabilityInvalidationMixin {
  @Inject(method = "setRemoved", at = @At("RETURN"))
  private void jaymostinkering$invalidateCapabilities(CallbackInfo ci) {
    LazyOptional.invalidateAll((BlockEntity) (Object) this);
  }
}
