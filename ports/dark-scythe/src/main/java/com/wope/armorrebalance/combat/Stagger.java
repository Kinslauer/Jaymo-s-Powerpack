package com.wope.armorrebalance.combat;

import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.skill.Stun;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;

public final class Stagger {
   public static final int REELS = 34;
      public static final float DEEPER = 1.35F;
   private static final int FIRM = 70;
   private static final float GIANT = 160.0F;
   private static final Map<LivingEntity, Stagger.Stand> ALL = new WeakHashMap<>();

   private Stagger() {
   }

   public static boolean giant(LivingEntity e) {
      return e.getMaxHealth() > 160.0F;
   }

   public static float most(LivingEntity e) {
      return Math.min(14.0F + 0.55F * e.getMaxHealth(), 130.0F);
   }

   private static boolean can(LivingEntity e) {
      return e instanceof Mob && e.isAlive() && !Stun.boss(e) && Settings.allows(Settings.STAGGER);
   }

   public static boolean is(LivingEntity e) {
      if (!ALL.isEmpty() && !e.level().isClientSide()) {
         Stagger.Stand s = ALL.get(e);
         return s != null && s.until > e.level().getGameTime();
      } else {
         return false;
      }
   }

   public static boolean shake(LivingEntity e, float by) {
      if (can(e) && !(by <= 0.0F)) {
         long now = e.level().getGameTime();
         Stagger.Stand s = ALL.computeIfAbsent(e, k -> new Stagger.Stand());
         if (s.until <= now && s.firm <= now) {
            s.shaken = Math.max(0.0F, s.shaken - (float)Math.max(0L, now - s.last - 40L) * 0.4F) + by;
            s.last = now;
            return s.shaken >= most(e) && reels(e, 34);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean reels(LivingEntity e, int ticks) {
      if (!can(e)) {
         return false;
      } else {
         long now = e.level().getGameTime();
         Stagger.Stand s = ALL.computeIfAbsent(e, k -> new Stagger.Stand());
         s.shaken = 0.0F;
         s.until = Math.max(s.until, now + ticks);
         s.firm = s.until + 70L;
         Mob m = (Mob)e;
         m.stopUsingItem();
         m.getNavigation().stop();
         if (m instanceof Creeper c) {
            c.setSwellDir(-1);
         }

         Net.others(e, 30, ticks, 0.0);
         return true;
      }
   }

   public static boolean holds(Mob m) {
      if (!is(m)) {
         return false;
      } else {
         m.setXxa(0.0F);
         m.setZza(0.0F);
         m.setJumping(false);
         if (m instanceof Creeper c) {
            c.setSwellDir(-1);
         }

         return true;
      }
   }

   private static final class Stand {
      float shaken;
      long last;
      long until;
      long firm;
   }
}
