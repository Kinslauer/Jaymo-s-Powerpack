package com.wope.armorrebalance.core.mixin;

import com.wope.armorrebalance.combat.Fights;
import com.wope.armorrebalance.core.skill.Skills;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
   @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true, ordinal = 0)
   private float darkscythe$blow(float amount, ServerLevel level, DamageSource source) {
      return Fights.hurt((LivingEntity)(Object)this, source, amount);
   }

   @ModifyVariable(
      method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0
   )
   private double darkscythe$shove(double strength) {
      return Fights.shoved(strength);
   }

   @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
   private void darkscythe$lands(double distance, float by, DamageSource source, CallbackInfoReturnable<Boolean> ci) {
      if (Skills.falls((LivingEntity)(Object)this)) {
         ci.setReturnValue(false);
      }
   }
}
