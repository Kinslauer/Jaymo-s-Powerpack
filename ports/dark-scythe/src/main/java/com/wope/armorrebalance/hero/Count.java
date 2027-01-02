package com.wope.armorrebalance.hero;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/** A number one carries, such as souls, shown among the effects. */
public final class Count extends MobEffect {
   private final int most;

   public Count(int colour, int most) {
      super(MobEffectCategory.BENEFICIAL, colour);
      this.most = most;
   }

   public int most() {
      return this.most;
   }

   private Holder<MobEffect> effect() {
      return BuiltInRegistries.MOB_EFFECT.wrapAsHolder(this);
   }

   public int of(LivingEntity e) {
      MobEffectInstance i = e.getEffect(this.effect());
      return i == null ? 0 : Math.min(this.most, i.getAmplifier() + 1);
   }

   public void set(LivingEntity e, int n) {
      int now = this.of(e);
      if (n != now) {
         if (n < now) {
            e.removeEffect(this.effect());
         }
         if (n > 0) {
            e.addEffect(new MobEffectInstance(this.effect(), -1, Math.min(n, this.most) - 1, false, false, true));
         }
      }
   }
}
