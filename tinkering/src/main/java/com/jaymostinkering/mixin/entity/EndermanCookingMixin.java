package com.jaymostinkering.mixin.entity;

import com.jaymostinkering.dangers.SmelteryDangers;
import net.minecraft.world.entity.monster.Enderman;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An enderman cooking in a smeltery can't teleport out. Every teleport it makes by itself ends in the hooked method. */
@Mixin(Enderman.class)
public abstract class EndermanCookingMixin {
  @Inject(method = "teleport(DDD)Z", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$heldInSmeltery(double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
    if (SmelteryDangers.isCooking((Enderman)(Object)this)) {
      cir.setReturnValue(false);
    }
  }
}
