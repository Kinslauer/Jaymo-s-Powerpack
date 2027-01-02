package com.wope.armorrebalance.core.mixin;

import com.wope.armorrebalance.combat.Stagger;
import com.wope.armorrebalance.core.skill.Stun;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class MobMixin {
   @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
   private void darkscythe$reels(CallbackInfo ci) {
      Mob m = (Mob)(Object)this;
      if (Stun.is(m)) {
         m.xxa = m.zza = 0.0F;
         m.setJumping(false);
         ci.cancel();
      } else if (Stagger.holds(m)) {
         ci.cancel();
      }
   }
}
