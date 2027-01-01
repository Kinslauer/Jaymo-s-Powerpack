package com.wope.darkscythe.mixin;

import com.wope.darkscythe.Peace;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Enderman.class)
abstract class EnderManMixin {
   @Inject(method = "isBeingStaredBy", at = @At("HEAD"), cancellable = true)
   private void darkscythe$minds(Player p, CallbackInfoReturnable<Boolean> ci) {
      if (Peace.spares((Enderman)(Object)this, p)) {
         ci.setReturnValue(false);
      }
   }
}
