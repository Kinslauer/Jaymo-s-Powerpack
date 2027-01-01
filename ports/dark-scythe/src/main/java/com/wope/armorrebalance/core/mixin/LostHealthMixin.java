package com.wope.armorrebalance.core.mixin;

import com.wope.armorrebalance.combat.CombatEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells how much health a hit took, killing ones too. */
@Mixin({LivingEntity.class, Player.class})
abstract class LostHealthMixin {
   @Unique
   private float darkscythe$had;

   @Inject(method = "actuallyHurt", at = @At("HEAD"))
   private void darkscythe$before(ServerLevel level, DamageSource source, float amount, CallbackInfo ci) {
      LivingEntity me = (LivingEntity)(Object)this;
      this.darkscythe$had = me.getHealth();
   }

   @Inject(method = "actuallyHurt", at = @At("RETURN"))
   private void darkscythe$after(ServerLevel level, DamageSource source, float amount, CallbackInfo ci) {
      LivingEntity me = (LivingEntity)(Object)this;
      float lost = this.darkscythe$had - me.getHealth();
      if (lost > 0.0F) {
         CombatEvents.lost(me, source, lost);
      }
   }
}
