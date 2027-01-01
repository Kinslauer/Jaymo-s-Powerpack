package com.wope.darkscythe.mixin;

import com.wope.darkscythe.world.Servants;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class PlayerMixin {
   @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
   private void darkscythe$held(CallbackInfoReturnable<Boolean> ci) {
      if (Servants.holds((Player)(Object)this)) {
         ci.setReturnValue(false);
      }
   }
}
