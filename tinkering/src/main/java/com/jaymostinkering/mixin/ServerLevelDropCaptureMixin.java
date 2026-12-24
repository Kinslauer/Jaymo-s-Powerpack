package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.DropCapture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Holds back items spawned while a death or block break is capturing its drops */
@Mixin(ServerLevel.class)
public abstract class ServerLevelDropCaptureMixin {
  @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$captureDrop(Entity entity, CallbackInfoReturnable<Boolean> cir) {
    if (DropCapture.captureEntity(entity)) {
      cir.setReturnValue(true);
    }
  }
}
