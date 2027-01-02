package com.wope.darkscythe.mixin;

import com.wope.darkscythe.DeathEvents;
import com.wope.darkscythe.Peace;
import com.wope.darkscythe.Reaping;
import com.wope.darkscythe.world.Servants;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
   @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true, ordinal = 0)
   private float darkscythe$souls(float amount, ServerLevel level, DamageSource source) {
      return DeathEvents.before((LivingEntity)(Object)this, source, amount);
   }

   @ModifyVariable(
      method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0
   )
   private double darkscythe$thrown(double strength) {
      return Reaping.thrown((LivingEntity)(Object)this, strength);
   }

   @Inject(method = "getVisibilityPercent", at = @At("HEAD"), cancellable = true)
   private void darkscythe$unseen(ServerLevel level, Entity by, CallbackInfoReturnable<Double> ci) {
      if ((Object)this instanceof Player p && Peace.spares(by, p)) {
         ci.setReturnValue(0.0);
      }
   }

   @Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
   private void darkscythe$leavesAlone(LivingEntity at, CallbackInfoReturnable<Boolean> ci) {
      if ((Object)this instanceof Mob m && !m.level().isClientSide() && !(Peace.may(m, at) && Servants.targets(m, at))) {
         ci.setReturnValue(false);
      }
   }
}
