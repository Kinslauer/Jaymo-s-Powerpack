package com.wope.darkscythe;

import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.core.skill.Stun;
import com.wope.darkscythe.core.Core;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class Deeds {
   static final int OUT = 4;
   static final int CATCH = 5;
   static final int REAPS = 6;
   public static final int ORDERS = 7;
   public static final int TOLLS = 8;
   public static final int SOUL_FLIES = 0;
   public static final int SOULS_CIRCLE = 1;
   public static final int SHADE = 2;
   public static final int GRAVES = 3;
   public static final int GRIP = 4;
   public static final int HOUR = 5;
   public static final int TAKEN = 6;
   public static final int SWEEP = 7;
   public static final int DRAWN = 8;
   static final String[] QUICK = new String[]{"scythe_throw", "shade", "graves"};
   public static final double ROUND = 4.5;
   public static final double SQUEEZE = 4.0;
   static final int HOLDS = 50;
   static final int PER_SOUL = 4;
   static final int SQUEEZES = 4;
   public static final double REACH = 10.0;
   public static final int BEGINS = 14;
   public static final int ENDS = 32;
   public static final int HOUR_LONG = 46;
   static final double HOUR_CUT = 36.0;
   static final double HOUR_SOUL = 7.0;
   public static final int TALL_BEGINS = 38;
   public static final int TALL_ENDS = 52;
   public static final int TALL_LONG = 73;
   static final double RIDES = 45.0;
   public static Deeds.Calls calls;

   static boolean tall(LivingEntity p) {
      return calls != null && calls.tall(p);
   }

   private Deeds() {
   }

   static void register() {
      Throw.ready();
      Core.skills(
         Souls.BLOOD.main(),
         new Skill(Core.named(QUICK[0]), 6.0, Throw::throwsIt).delay(3).far(14.0),
         new Skill(Core.named(QUICK[1]), 12.0, Shade::goes).pieces(2).again(2.5, 4),
         new Skill(Core.named(QUICK[2]), 16.0, Deeds::graves).pieces(3).place(14.0, 4.5).delay(5),
         new Skill("darkscythe:last_hour", 0.0, Deeds::last).pieces(4).ultimate().grounded().again(45.0, 8)
      );
   }

   private static boolean graves(Cast c) {
      hands(c);
      if (calls != null && Rules.risen()) {
         calls.raises(c, c.place);
      }

      return true;
   }

   static boolean hands(Cast c) {
      ServerPlayer p = c.player;
      Throw.home(p);
      Vec3 at = c.place;
      int holds = 50 + 4 * Souls.of(p);
      Fx.own(c.level, Core.own(3), Souls.BONE, null, 4.5, holds, holds + 14, at, Vec3.ZERO);
      Fx.quake(c.level, Souls.BONE, at, 3.8249999999999997);
      Fx.smoke(c.level, Souls.SMOKE, at.add(0.0, 0.2, 0.0), 2.6999999999999997, 14, 24);
      Fx.shake(c.level, at, 16.0, 0.9);
      c.sound(at, SoundEvents.ROOTED_DIRT_BREAK, 2.0, 0.5);
      c.sound(at, SoundEvents.SKELETON_AMBIENT, 1.4, 0.5);
      c.sound(at, SoundEvents.WARDEN_EMERGE, 0.7, 1.3);
      Set<LivingEntity> held = new LinkedHashSet<>();
      c.every(3, 4, 5, n -> {
         for (LivingEntity e : c.foes(at.add(0.0, 0.8, 0.0), 4.5)) {
            if (held.add(e)) {
               int still = Stun.on(e, holds - n * 4);
               e.setDeltaMovement(0.0, Math.min(0.0, e.getDeltaMovement().y) - (e.onGround() ? 0.0 : 0.5), 0.0);
               e.needsSync = e.syncVelocity = true;
               Fx.own(c.level, Core.own(4), Souls.BONE, e, e.getBbWidth(), e.getBbHeight(), Math.max(24, still + 8), e.position(), at);
               c.sound(e.position(), SoundEvents.SKELETON_HURT, 0.7, 0.55 + 0.05 * (held.size() % 6));
            }
         }
      });
      c.every(10, 10, 4, n -> {
         boolean any = false;

         for (LivingEntity e : held) {
            if (e.isAlive() && e.level() == c.level && !(Hits.middle(e).distanceTo(at) > 7.5)) {
               any = true;
               Reaping.stands(p, e, 4.0);
               if (e.isAlive()) {
                  Hits.pull(e, at, 0.32);
               }

               Fx.burst(c.level, Souls.BONE, e.position().add(0.0, 0.4, 0.0), 5, 0.16);
            }
         }

         if (any) {
            c.sound(at, SoundEvents.BONE_BLOCK_BREAK, 1.2, 0.55 + 0.06 * n);
            c.sound(at, SoundEvents.PLAYER_ATTACK_STRONG, 0.7, 0.5);
         }
      });
      c.later(holds, () -> c.sound(at, SoundEvents.ROOTED_DIRT_PLACE, 1.4, 0.5));
      return true;
   }

   public static double hand(double t) {
      double u = Mth.clamp((t - 14.0) / 18.0, 0.0, 1.0);
      return u * u * (3.0 - 2.0 * u);
   }

   private static boolean last(Cast c) {
      ServerPlayer p = c.player;
      if (c.second) {
         Throw.home(p);
         if (calls != null && calls.hour(c)) {
            return true;
         } else {
            shuts(p);
            return false;
         }
      } else if (calls != null && Rules.giant()) {
         Throw.home(p);
         return calls.giant(c);
      } else {
         c.later(1, () -> {
            shuts(p);
            c.act(6);
         });
         return hour(c);
      }
   }

   public static void shuts(ServerPlayer p) {
      Skills.closes(p, "darkscythe:last_hour");
   }

   private static boolean hour(Cast c) {
      ServerPlayer p = c.player;
      Throw.home(p);
      Vec3 at = Cast.floor(c.level, p.position());
      Vec3 way = c.ahead();
      Vec3 chest = at.add(0.0, 1.0, 0.0);
      Deeds.Hour h = new Deeds.Hour(c, at);
      double start = Math.atan2(way.z, way.x);
      p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 3, false, false));
      Fx.own(c.level, Core.own(5), Souls.BLOOD, p, 10.0, h.souls, 46, at, way);
      c.sound(SoundEvents.BELL_BLOCK, 3.0, 0.5);
      c.sound(SoundEvents.BELL_RESONATE, 1.6, 0.6);
      c.sound(SoundEvents.WITHER_AMBIENT, 0.5, 0.5);

      for (int t = 0; t <= 14; t += 3) {
         c.later(t, () -> {
            for (LivingEntity e : c.foes(chest, 10.0)) {
               h.holds(e, 38);
            }
         });
      }

      for (int t = 14; t < 32; t++) {
         double from = hand(t) * (float) (Math.PI * 2);
         double to = hand(t + 1) * (float) (Math.PI * 2);
         boolean beats = (int)(hand(t) * 12.0) != (int)(hand(t + 1) * 12.0);
         boolean last = t == 31;
         c.later(t, () -> {
            if (beats) {
               c.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0, 0.45 + 0.05 * from);
            }

            for (LivingEntity e : c.foes(chest, 10.5)) {
               Vec3 d = e.position().subtract(at);
               double turn = Mth.positiveModulo(Math.atan2(d.z, d.x) - start, (float) (Math.PI * 2));
               if ((!(turn > to) || last) && !h.met.contains(e)) {
                  h.cuts(e);
                  Fx.slash(c.level, Souls.BLOOD, Hits.middle(e), new Vec3(-d.z, 0.05, d.x), 1.2 + e.getBbWidth(), 8.0, 220.0);
                  c.sound(e.position(), SoundEvents.TRIDENT_HIT, 1.0, 0.5);
               }
            }
         });
      }

      c.later(34, () -> {
         c.sound(SoundEvents.BELL_BLOCK, 3.0, 0.42);
         c.sound(SoundEvents.GENERIC_EXPLODE.value(), 0.6, 0.5);
         Fx.ring(c.level, Souls.BLOOD, at, 10.0);
         Fx.shake(c.level, at, 24.0, 1.8);
         h.ends();
      });
      return true;
   }

   public interface Calls {
      void raises(Cast var1, Vec3 var2);

      boolean giant(Cast var1);

      boolean hour(Cast var1);

      boolean tall(LivingEntity var1);
   }

   public static final class Hour {
      private final ServerPlayer p;
      private final int souls;
      private final double cut;
      private final double bar;
      private final Set<LivingEntity> met = new LinkedHashSet<>();

      public Hour(Cast c, Vec3 at) {
         this.p = c.player;
         this.souls = this.p.getAbilities().instabuild ? Souls.count().most() : Souls.of(this.p);
         this.cut = 36.0 + 7.0 * this.souls;
         this.bar = 0.33333334F + 0.033333335F * this.souls;
         Souls.count().set(this.p, 0);
         Souls.circle(this.p);
      }

      public int souls() {
         return this.souls;
      }

      public void holds(LivingEntity e, int ticks) {
         Stun.on(e, ticks);
      }

      public boolean cuts(LivingEntity e) {
         return this.met.add(e) && Reaping.stands(this.p, e, this.cut);
      }

      public void ends() {
         for (LivingEntity e : this.met) {
            if (e.isAlive() && Reaping.mortal(e) && e.getHealth() <= e.getMaxHealth() * this.bar) {
               Reaping.takes(this.p, e);
            }
         }
      }
   }
}
