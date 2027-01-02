package com.wope.armorrebalance.core.mixin.client;

import com.wope.darkscythe.DeathShows;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
abstract class ViewMixin {
   @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
   private void darkscythe$view(boolean first, float scale, CallbackInfoReturnable<Float> cir) {
      float was = cir.getReturnValue();
      float is = DeathShows.fov((Player)(Object)this, was);
      if (is != was) {
         cir.setReturnValue(is);
      }
   }
}
