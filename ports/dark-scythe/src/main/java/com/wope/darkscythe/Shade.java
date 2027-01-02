package com.wope.darkscythe;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Holder;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.darkscythe.core.Core;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.phys.Vec3;

public final class Shade {
   static final int LONG = 50;
   static final double TOUCH = 5.0;
   static final double CUT = 12.0;
   static final double ROUND = 3.6;
   private static final Identifier FAST = Core.rl("shade_fast");
   private static final Identifier HIGH = Core.rl("shade_high");
   private static final Map<Entity, Shade.State> ALL = new WeakHashMap<>();

   private Shade() {
   }

   static boolean is(Entity e) {
      return !ALL.isEmpty() && ALL.containsKey(e);
   }

   private static void sound(ServerPlayer p, SoundEvent e, double loud, double pitch) {
      p.level().playSound(null, p.getX(), p.getY(), p.getZ(), e, SoundSource.PLAYERS, (float)loud, (float)pitch);
   }

   static boolean goes(Cast c) {
      ServerPlayer p = c.player;
      if (is(p)) {
         strikes(p);
         return true;
      } else if (c.second) {
         return false;
      } else {
         if (p.isPassenger()) {
            p.stopRiding();
            if (p.isPassenger()) {
               return false;
            }
         }

         Throw.home(p);
         Shade.State s = new Shade.State();
         s.until = p.level().getGameTime() + 50L;
         s.was = p.position();
         ALL.put(p, s);
         faster(p, Attributes.MOVEMENT_SPEED, FAST, 1.0, Operation.ADD_MULTIPLIED_TOTAL);
         faster(p, Attributes.STEP_HEIGHT, HIGH, 0.6, Operation.ADD_VALUE);
         p.clearFire();
         p.stopUsingItem();
         Fx.own(c.level, Core.own(2), Souls.BLOOD, p, 1.0, 0.0, 50, p.position(), c.ahead());
         sound(p, SoundEvents.PHANTOM_SWOOP, 1.2, 0.6);
         sound(p, SoundEvents.SOUL_ESCAPE.value(), 1.6, 0.5);
         sound(p, SoundEvents.ENDER_DRAGON_FLAP, 0.35, 1.5);
         Peace.forgets(p);
         return true;
      }
   }

   private static void faster(ServerPlayer p, Holder<Attribute> a, Identifier id, double by, Operation how) {
      AttributeInstance i = p.getAttribute(a);
      if (i != null) {
         i.removeModifier(id);
         i.addTransientModifier(new AttributeModifier(id, by, how));
      }
   }

   private static void slower(ServerPlayer p) {
      AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
      AttributeInstance b = p.getAttribute(Attributes.STEP_HEIGHT);
      if (a != null) {
         a.removeModifier(FAST);
      }

      if (b != null) {
         b.removeModifier(HIGH);
      }
   }

   private static void ends(ServerPlayer p, boolean quietly) {
      if (ALL.remove(p) != null) {
         slower(p);
         ServerLevel l = p.level();
         Fx.own(l, Core.own(2), Souls.BLOOD, p, 0.0, 0.0, 1, p.position(), Vec3.ZERO);
         sound(p, SoundEvents.PHANTOM_SWOOP, 0.9, 0.75);
         if (quietly) {
            Peace.forgets(p);
         }
      }
   }

   static void strikes(ServerPlayer p) {
      ends(p, false);
      Vec3 at = p.position().add(0.0, 1.0, 0.0);
      if (DarkScythe.held(p)) {
         Skills.act(p, 4);
      }
      Fx.slash(p.level(), Souls.BLOOD, at, p.getLookAngle().multiply(1.0, 0.0, 1.0).normalize(), 3.6, 6.0, 350.0);
      Fx.shake(p.level(), at, 12.0, 0.8);
      sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2, 0.5);
      sound(p, SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.7, 0.7);

      for (LivingEntity e : Hits.foes(p, at, 3.6)) {
         if (Hits.sees(e, at) && Hits.hurt(p, e, 12.0)) {
            Hits.push(e, p.position(), 0.35, 0.15);
         }
      }
   }
   public static void tick(ServerPlayer p) {
      if (!ALL.isEmpty()) {
         Shade.State s = ALL.get(p);
         if (s != null) {
            long left = s.until - p.level().getGameTime();
            if (left > 0L && left <= 50L && p.isAlive() && !p.isSpectator() && (DarkScythe.held(p) || Lent.to(p, Lent.SHADE))) {
               Vec3 now = p.position();
               Vec3 up = new Vec3(0.0, 0.9, 0.0);

               for (LivingEntity x : Hits.line(p, s.was.add(up), now.add(up), 0.75)) {
                  if (s.met.add(x.getId())) {
                     Vec3 at = Hits.middle(x);
                     Hits.hurt(p, x, 5.0);
                     x.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 2), p);
                     Fx.smoke(p.level(), Souls.SMOKE, at, 0.6, 7, 16);
                     Fx.slash(p.level(), Souls.BLOOD, at, now.subtract(s.was).add(0.0, 0.01, 0.0), 1.1, 35.0, 200.0);
                     p.level()
                        .playSound(
                           null,
                           at.x,
                           at.y,
                           at.z,
                           SoundEvents.PLAYER_ATTACK_SWEEP,
                           SoundSource.PLAYERS,
                           0.7F,
                           0.75F + 0.06F * Math.min(8, s.met.size())
                        );
                     p.level().playSound(null, at.x, at.y, at.z, SoundEvents.PHANTOM_BITE, SoundSource.PLAYERS, 0.5F, 0.7F);
                  }
               }

               s.was = now;
               if (p.tickCount % 9 == 0) {
                  sound(p, SoundEvents.PHANTOM_SWOOP, 0.45, 0.8 + p.getRandom().nextDouble() * 0.2);
               }
            } else {
               ends(p, true);
            }
         }
      }
   }
   /** False: a hit goes through the smoke. */
   public static boolean hurts(LivingEntity x, DamageSource source) {
      return !is(x) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
   }

   public static void leaves(ServerPlayer p) {
      ends(p, true);
   }
   public static void goes(ServerPlayer p) {
      ends(p, true);
   }

   private static final class State {
      long until;
      Vec3 was;
      final Set<Integer> met = new HashSet<>();
   }
}
