package com.wope.darkscythe;

import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Shot;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.core.skill.Shot.Kind;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public final class Throw {
   static final double DAMAGE = 7.0;
   static final double SPEED = 1.5;
   static final double ROUND = 1.5;
   static final double NEAR = 2.4;
   static final double LOST = 40.0;
   static final double ABOVE = 1.1;
   static final int OUT = 8;
   static final int HIGH = 14;
   static final int DRAWS = 14;
   private static final int[] PLACES = new int[]{0, 26, -26, 52, -52, 78, -78};
   private static final Map<Shot, Throw.Flight> FLIGHTS = new WeakHashMap<>();
   private static final Map<ServerPlayer, Shot> AWAY = new WeakHashMap<>();
   public static final Kind SCYTHE = Shot.kind("darkscythe:scythe", "")
      .look(Souls.BLOOD)
      .falls(0.0, 1.0)
      .life(70)
      .wide(0.05)
      .through()
      .sheds(1.0)
      .meets((s, e) -> false)
      .flies(Throw::flies)
      .ends(s -> back(s, true));

   private Throw() {
   }

   static void ready() {
   }

   static boolean throwsIt(Cast c) {
      if (away(c.player)) {
         return false;
      } else {
         Vec3 eye = c.player.getEyePosition();
         Vec3 look = c.player.getLookAngle();
         Vec3 from = eye.add(look.scale(0.4)).add(Vec3.directionFromRotation(0.0F, c.player.getYRot() + 90.0F).scale(0.25)).add(0.0, -0.2, 0.0);
         Vec3 way = eye.add(look.scale(16.0)).subtract(from).normalize().scale(1.5);
         Shot s = Shot.send(c.player.level(), SCYTHE, c.player, from, way);
         FLIGHTS.put(s, new Throw.Flight(way));
         AWAY.put(c.player, s);
         c.sound(SoundEvents.TRIDENT_THROW.value(), 1.0, 0.6);
         c.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9, 0.55);
         return true;
      }
   }

   static boolean away(ServerPlayer p) {
      Shot s = AWAY.get(p);
      if (s == null) {
         return false;
      } else if (!s.isRemoved() && s.level() == p.level() && s.distanceToSqr(p) < 1600.0) {
         return true;
      } else {
         AWAY.remove(p);
         FLIGHTS.remove(s);
         if (!s.isRemoved()) {
            s.discard();
         }

         return false;
      }
   }

   static void home(ServerPlayer p) {
      if (away(p)) {
         back(AWAY.get(p), true);
      }
   }

   private static void sound(Shot s, SoundEvent e, double loud, double pitch) {
      s.world().playSound(null, s.getX(), s.getY(), s.getZ(), e, SoundSource.PLAYERS, (float)loud, (float)pitch);
   }

   private static void flies(Shot s) {
      ServerPlayer p = s.by();
      Throw.Flight f = FLIGHTS.get(s);
      if (p != null && f != null && (DarkScythe.held(p) || Lent.to(p, Lent.THROW))) {
         f.age++;
         Vec3 at = s.middle();
         Vec3 hand = p.position().add(0.0, 1.15, 0.0);
         Vec3 v = glides(s, at, f.way);
         if (f.age % 3 == 1) {
            sound(s, SoundEvents.PLAYER_ATTACK_SWEEP, 0.55, f.turned < 0 ? 0.9 : 1.15);
         }

         int out = p.isPassenger() ? 14 : 8;
         if (f.turned < 0 && (f.age > out || walled(s, at, at.add(v.scale(1.4))))) {
            f.turned = f.age;
            if (f.age <= out) {
               Fx.burst(s.world(), Souls.BLOOD, at, 14, 0.25);
               sound(s, SoundEvents.TRIDENT_HIT_GROUND, 0.9, 0.7);
            } else {
               sound(s, SoundEvents.TRIDENT_RETURN, 0.8, 0.7);
            }
         }

         if (f.turned >= 0) {
            Vec3 d = hand.subtract(at);
            int since = f.age - f.turned;
            double fast = Math.min(1.8, 0.5 + 0.22 * since);
            if (d.length() < fast + 0.9 || since > 40) {
               back(s, true);
               return;
            }

            if (since > 2 && walled(s, at, at.add(d.normalize().scale(fast)))) {
               back(s, true);
               return;
            }

            v = glides(s, at, d.normalize().scale(fast));
         }

         s.go(v);

         for (LivingEntity e : Hits.foes(p, at.add(v.scale(0.5)), 1.5)) {
            if (Hits.sees(e, at) && (f.turned < 0 ? f.out : f.back).add(e.getId())) {
               boolean hit = Reaping.stands(p, e, 7.0);
               if (hit) {
                  sound(s, SoundEvents.TRIDENT_HIT, 0.7, 0.6 + 0.05 * f.out.size());
                  Fx.burst(s.world(), Souls.BLOOD, Hits.middle(e), 7, 0.22);
               }

               if (hit && f.turned >= 0 && e.isAlive()) {
                  Fx.own(s.world(), Core.own(8), Souls.BLOOD, e, e.getBbWidth(), p.getId(), 16, Hits.middle(e), Vec3.ZERO);
                  Entity feet = feet(p);
                  double far = 2.4 + e.getBbWidth() / 2.0F + (feet == p ? 0.0 : 2.4);
                  double way = turn(f.way);
                  double off = Mth.wrapDegrees(turn(e.position().subtract(feet.position())) - way);
                  if (e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0 && e.distanceTo(feet) > far + 0.3) {
                     draws(p, e, Vec3.directionFromRotation(0.0F, (float)(way + f.place(off))).scale(far), 14);
                  }
               }
            }
         }
      } else {
         back(s, false);
      }
   }

   private static Entity feet(ServerPlayer p) {
      return (Entity)(p.getVehicle() == null ? p : p.getVehicle());
   }

   private static double turn(Vec3 v) {
      return Math.toDegrees(Math.atan2(-v.x, v.z));
   }

   private static void draws(ServerPlayer p, LivingEntity e, Vec3 place, int left) {
      double loose = 1.0 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
      if (left > 0 && !(loose <= 0.0) && p.isAlive() && e.isAlive() && !e.isRemoved() && e.level() == p.level()) {
         Vec3 d = feet(p).position().add(place).subtract(e.position());
         Vec3 flat = d.multiply(1.0, 0.0, 1.0);
         Vec3 v = e.getDeltaMovement();
         double gap = flat.length();
         double fast = gap < 0.1 ? 0.0 : Math.min(gap, 0.2 + 0.42 * Math.min(gap, 3.0) * loose);
         boolean lifted = Math.abs(d.y) > 1.2 || !e.onGround();
         flat = fast == 0.0 ? Vec3.ZERO : flat.normalize().scale(fast);
         e.setDeltaMovement(flat.x, e.horizontalCollision && gap > 1.0 ? 0.42 : (lifted ? Mth.clamp(d.y * 0.35, -0.7, 0.7) : v.y), flat.z);
         e.resetFallDistance();
         e.needsSync = e.syncVelocity = true;
         if (fast > 0.0) {
            Later.in(p.level(), 1, () -> draws(p, e, place, left - 1));
         }
      }
   }

   private static Vec3 glides(Shot s, Vec3 at, Vec3 v) {
      Vec3 next = at.add(v);

      for (double up : new double[]{1.0, 0.2}) {
         BlockHitResult ground = clip(s, next.add(0.0, up, 0.0), next.add(0.0, -1.1, 0.0));
         if (ground.getType() == Type.MISS) {
            return v;
         }

         if (!ground.isInside()) {
            return new Vec3(v.x, Math.max(v.y, Math.min(1.0, ground.getLocation().y + 1.1 - at.y)), v.z);
         }
      }

      return v;
   }

   private static BlockHitResult clip(Shot s, Vec3 a, Vec3 b) {
      return s.level().clip(new ClipContext(a, b, Block.COLLIDER, Fluid.NONE, s));
   }

   private static boolean walled(Shot s, Vec3 a, Vec3 b) {
      return clip(s, a, b).getType() != Type.MISS;
   }

   private static void back(Shot s, boolean catches) {
      Throw.Flight f = FLIGHTS.remove(s);
      ServerPlayer p = s.by();
      Vec3 at = s.middle();
      if (!s.isRemoved()) {
         s.discard();
      }

      if (f != null && p != null) {
         AWAY.remove(p);
         if (catches) {
            ServerLevel l = s.world();
            if (at.distanceTo(p.position().add(0.0, 1.0, 0.0)) > 3.2) {
               Fx.smoke(l, Souls.SMOKE, at, 0.8, 8, 16);
               Fx.smoke(l, Souls.SMOKE, p.position().add(0.0, 0.6, 0.0), 0.4, 5, 12);
            }

            l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 0.9F, 0.8F);
            l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.6F, 0.7F);
            if (DarkScythe.held(p)) {
               Skills.act(p, 5);
            }
         }
      }
   }

   private static final class Flight {
      final Set<Integer> out = new HashSet<>();
      final Set<Integer> back = new HashSet<>();
      final Set<Integer> places = new HashSet<>();
      final Vec3 way;
      int age;
      int turned = -1;

      Flight(Vec3 way) {
         this.way = way;
      }

      int place(double off) {
         int best = 0;
         double least = 1.0E9;
         if (this.places.size() == Throw.PLACES.length) {
            this.places.clear();
         }

         for (int a : Throw.PLACES) {
            double d = Math.abs(a - 3.0 * off);
            if (!this.places.contains(a) && d < least) {
               least = d;
               best = a;
            }
         }

         this.places.add(best);
         return best;
      }
   }
}
