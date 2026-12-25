package com.jaymostinkering.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import slimeknights.tconstruct.library.TinkerEffects;

import java.util.Collection;

/** Keeps the charging of a helmet, which only is an effect to have an icon, off the inventory's list of effects */
@Mixin(EffectsInInventory.class)
public abstract class EffectsInInventoryMixin {
  @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getActiveEffects()Ljava/util/Collection;"))
  private Collection<MobEffectInstance> jaymostinkering$hideHelmetCharging(Collection<MobEffectInstance> effects) {
    for (MobEffectInstance effect : effects) {
      if (effect.is(TinkerEffects.helmetCharging)) {
        return effects.stream().filter(instance -> !instance.is(TinkerEffects.helmetCharging)).toList();
      }
    }
    return effects;
  }
}
