package com.wope.armorrebalance.core.skill;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import com.wope.armorrebalance.core.Kept;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

public final class Stun {
   private static final String UNTIL = "armorrebalance_stun";
   private static final String AGAIN = "armorrebalance_stun_again";

   private Stun() {
   }

   public static boolean boss(LivingEntity e) {
      return e.typeHolder().is(ConventionalEntityTypeTags.BOSSES) || e.getMaxHealth() >= 150.0F;
   }

   public static int on(LivingEntity e, int ticks) {
      if (!e.level().isClientSide() && e.isAlive()) {
         CompoundTag t = Kept.of(e);
         long now = e.level().getGameTime();
         long again = t.getLongOr("armorrebalance_stun_again", 0L);
         if (now < again && again - now <= 1200L) {
            return 0;
         } else {
            int n = boss(e) ? ticks / 4 : (e instanceof Player ? ticks / 2 : ticks);
            if (n <= 0) {
               return 0;
            } else {
               t.putLong("armorrebalance_stun", now + n);
               t.putLong("armorrebalance_stun_again", now + n * 2L);
               if (e instanceof Player) {
                  e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, n, 5, false, false));
                  return n;
               } else {
                  if (e instanceof Mob m) {
                     m.getNavigation().stop();
                     m.stopUsingItem();
                  }

                  return n;
               }
            }
         }
      } else {
         return 0;
      }
   }

   public static boolean is(LivingEntity e) {
      if (e.level() instanceof ServerLevel l) {
         CompoundTag t = Kept.of(e);
         if (!t.contains("armorrebalance_stun")) {
            return false;
         } else {
            long left = t.getLongOr("armorrebalance_stun", 0L) - l.getGameTime();
            if (left > 0L && left <= 1200L) {
               return true;
            } else {
               t.remove("armorrebalance_stun");
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void off(LivingEntity e) {
      Kept.of(e).remove("armorrebalance_stun");
   }
}
