package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.EffectCure;
import com.jaymostinkering.neo.common.extensions.IMobEffectInstanceExtension;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * Keeps the cures of each effect instance, as NeoForge does: filled from the effect when first asked, copied with the
 * instance. Only kept in memory, so a reloaded effect starts over with its effect's cures.
 */
@Mixin(MobEffectInstance.class)
public abstract class MobEffectInstanceCuresMixin implements IMobEffectInstanceExtension {
  @Shadow public abstract Holder<MobEffect> getEffect();

  @Unique
  @Nullable
  private Set<EffectCure> jaymostinkering$cures;

  @Override
  public Set<EffectCure> getCures() {
    if (jaymostinkering$cures == null) {
      jaymostinkering$cures = new HashSet<>();
      getEffect().value().fillEffectCures(jaymostinkering$cures, (MobEffectInstance) (Object) this);
    }
    return jaymostinkering$cures;
  }

  @Inject(method = "<init>(Lnet/minecraft/world/effect/MobEffectInstance;)V", at = @At("TAIL"))
  private void jaymostinkering$copyCures(MobEffectInstance other, CallbackInfo ci) {
    jaymostinkering$cures = new HashSet<>(other.getCures());
  }
}
