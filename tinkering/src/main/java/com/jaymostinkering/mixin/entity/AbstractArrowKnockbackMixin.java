package com.jaymostinkering.mixin.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import slimeknights.tconstruct.library.modifiers.entity.ProjectileWithKnockback;

/**
 * Arrows no longer carry a knockback amount of their own (vanilla reads it from the bow's enchantments), so this gives
 * every arrow one for the punch modifier, pushed the same way as the enchantment's.
 */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowKnockbackMixin implements ProjectileWithKnockback {
  @Unique
  private float jaymostinkering$knockback;

  @Override
  public void addKnockback(float amount) {
    jaymostinkering$knockback += amount;
  }

  @Inject(method = "doKnockback", at = @At("TAIL"))
  private void jaymostinkering$modifierKnockback(LivingEntity mob, DamageSource source, CallbackInfo ci) {
    if (jaymostinkering$knockback > 0) {
      double resistance = Math.max(0, 1 - mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
      Vec3 push = ((AbstractArrow) (Object) this).getDeltaMovement().multiply(1, 0, 1).normalize().scale(jaymostinkering$knockback * 0.6 * resistance);
      if (push.lengthSqr() > 0) {
        mob.push(push.x, 0.1, push.z);
      }
    }
  }
}
