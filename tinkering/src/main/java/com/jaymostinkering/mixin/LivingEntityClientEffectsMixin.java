package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.extensions.IMobEffectExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Ticks effects on clients too, for the effects that steer movement */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClientEffectsMixin {
  @WrapOperation(method = "tickEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;tickClient()V"))
  private void jaymostinkering$clientEffectTick(MobEffectInstance instance, Operation<Void> original) {
    LivingEntity self = (LivingEntity) (Object) this;
    MobEffect effect = instance.getEffect().value();
    int tickCount = instance.isInfiniteDuration() ? self.tickCount : instance.getDuration();
    if ((instance.isInfiniteDuration() || tickCount > 0) && effect.shouldApplyEffectTickThisTick(tickCount, instance.getAmplifier())) {
      ((IMobEffectExtension) effect).applyClientEffectTick(self, instance.getAmplifier());
    }
    original.call(instance);
  }
}
