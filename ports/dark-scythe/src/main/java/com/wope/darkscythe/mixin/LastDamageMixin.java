package com.wope.darkscythe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.wope.darkscythe.DeathEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** After armour and enchantments have had their say. */
@Mixin({LivingEntity.class, Player.class})
abstract class LastDamageMixin {
   @ModifyExpressionValue(
      method = "actuallyHurt",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/LivingEntity;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"
      ),
      require = 0
   )
   private float darkscythe$last(float amount, @Local(argsOnly = true) DamageSource source) {
      return DeathEvents.last((LivingEntity)(Object)this, source, amount);
   }

   @ModifyExpressionValue(
      method = "actuallyHurt",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/player/Player;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"
      ),
      require = 0
   )
   private float darkscythe$lastOfAPlayer(float amount, @Local(argsOnly = true) DamageSource source) {
      return DeathEvents.last((LivingEntity)(Object)this, source, amount);
   }
}
