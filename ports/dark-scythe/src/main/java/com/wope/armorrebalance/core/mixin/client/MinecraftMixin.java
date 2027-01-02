package com.wope.armorrebalance.core.mixin.client;

import com.wope.armorrebalance.core.client.Strikes;
import com.wope.darkscythe.world.client.Rides;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A click that is a blow of ours is nothing else. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
   @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
   private void darkscythe$strikes(CallbackInfoReturnable<Boolean> cir) {
      if (Rides.strikes() || Strikes.press((Minecraft)(Object)this)) {
         cir.setReturnValue(true);
      }
   }

   @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
   private void darkscythe$holds(boolean digs, CallbackInfo ci) {
      Minecraft mc = (Minecraft)(Object)this;
      if (Rides.rides() || Strikes.holds(mc, mc.options.keyAttack.isDown() && mc.gui.screen() == null)) {
         ci.cancel();
      }
   }
}
