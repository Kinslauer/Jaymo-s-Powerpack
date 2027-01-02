package com.wope.armorrebalance.core.mixin;

import com.wope.armorrebalance.combat.Fights;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our blows say themselves which of them are strong and whom they sweep. */
@Mixin(Player.class)
abstract class PlayerMixin {
   @Inject(method = "canCriticalAttack", at = @At("HEAD"), cancellable = true)
   private void darkscythe$critical(Entity at, CallbackInfoReturnable<Boolean> ci) {
      if (Fights.strikes((Player)(Object)this)) {
         ci.setReturnValue(false);
      }
   }

   @Inject(method = "isSweepAttack", at = @At("HEAD"), cancellable = true)
   private void darkscythe$sweep(boolean a, boolean b, boolean c, CallbackInfoReturnable<Boolean> ci) {
      if (Fights.strikes((Player)(Object)this)) {
         ci.setReturnValue(false);
      }
   }
}
