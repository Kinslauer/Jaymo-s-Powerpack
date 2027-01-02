package com.wope.darkscythe.mixin;

import com.wope.darkscythe.Peace;
import com.wope.darkscythe.world.Servants;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class MobMixin {
   @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
   private void darkscythe$leavesAlone(LivingEntity at, CallbackInfo ci) {
      Mob m = (Mob)(Object)this;
      if (at != null && !m.level().isClientSide() && !(Peace.targets(m, at) && Servants.targets(m, at))) {
         ci.cancel();
      }
   }
}
