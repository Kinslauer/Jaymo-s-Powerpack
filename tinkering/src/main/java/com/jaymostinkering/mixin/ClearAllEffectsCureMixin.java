package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.EffectCures;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Milk and the totem of undying clear effects through this consume effect; like NeoForge, they only clear effects milk
 * can cure, so Tinkers' effects that milk does not cure stay.
 */
@Mixin(ClearAllStatusEffectsConsumeEffect.class)
public abstract class ClearAllEffectsCureMixin {
  @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$onlyCurable(Level level, ItemStack stack, LivingEntity user, CallbackInfoReturnable<Boolean> cir) {
    if (level.isClientSide()) {
      return;
    }
    List<MobEffectInstance> curable = user.getActiveEffects().stream().filter(effect -> effect.getCures().contains(EffectCures.MILK)).toList();
    boolean removed = false;
    for (MobEffectInstance effect : curable) {
      removed |= user.removeEffect(effect.getEffect());
    }
    cir.setReturnValue(removed);
  }
}
