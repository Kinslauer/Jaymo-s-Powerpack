package com.wope.armorrebalance.core.skill;

import net.minecraft.server.level.ServerLevel;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.world.Body;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public final class Hits {
   private Hits() {
   }

   /** Hurts one, on the server; elsewhere nothing happens. */
   public static boolean deal(LivingEntity e, DamageSource source, float amount) {
      return e.level() instanceof ServerLevel l && e.hurtServer(l, source, amount);
   }

   public static List<LivingEntity> foes(ServerPlayer p, Vec3 at, double r) {
      List<LivingEntity> l = Body.within(
         p.level(),
         new AABB(at, at).inflate(r + 1.0),
         e -> Foes.is(p, e) && Body.parts(e).stream().anyMatch(q -> middle(q).distanceTo(at) <= r + q.getBbWidth() / 2.0F)
      );
      l.sort(Comparator.comparingDouble(e -> e.distanceToSqr(at)));
      return l;
   }

   public static List<LivingEntity> line(ServerPlayer p, Vec3 a, Vec3 b, double wide) {
      List<LivingEntity> l = Body.within(
         p.level(),
         new AABB(a, b).inflate(wide + 2.0),
         e -> Foes.is(p, e) && Body.parts(e).stream().anyMatch(q -> off(a, b, middle(q)) <= wide + q.getBbWidth() / 2.0F)
      );
      l.sort(Comparator.comparingDouble(e -> e.distanceToSqr(a)));
      return l;
   }

   private static Vec3 middle(Entity e) {
      return e.position().add(0.0, e.getBbHeight() / 2.0F, 0.0);
   }

   public static Vec3 middle(LivingEntity e) {
      return e.position().add(0.0, e.getBbHeight() / 2.0F, 0.0);
   }

   static double off(Vec3 a, Vec3 b, Vec3 p) {
      Vec3 d = b.subtract(a);
      double t = d.lengthSqr() < 1.0E-6 ? 0.0 : Mth.clamp(p.subtract(a).dot(d) / d.lengthSqr(), 0.0, 1.0);
      return p.distanceTo(a.add(d.scale(t)));
   }

   public static boolean hurt(ServerPlayer p, LivingEntity e, double amount) {
      return hurt(e, amount, p.damageSources().playerAttack(p));
   }

   public static boolean hurt(LivingEntity e, double amount, DamageSource source) {
      if (!e.isAlive()) {
         return false;
      } else {
         int still = e.damageCooldownTime;
         e.damageCooldownTime = 0;
         boolean hit = Skills.quietly(() -> deal(e, source, (float)(amount * SkillSettings.power())));
         if (!hit) {
            e.damageCooldownTime = still;
         }

         return hit;
      }
   }

   public static void push(LivingEntity e, Vec3 from, double strength, double up) {
      double k = 1.0 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
      if (!(k <= 0.0)) {
         Vec3 d = e.position().subtract(from).multiply(1.0, 0.0, 1.0);
         d = d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize().scale(strength * k);
         Vec3 v = e.getDeltaMovement();
         e.setDeltaMovement(v.x * 0.4 + d.x, Math.max(v.y * 0.2, 0.0) + up * k, v.z * 0.4 + d.z);
         e.needsSync = e.syncVelocity = true;
      }
   }

   public static void pull(LivingEntity e, Vec3 to, double strength) {
      double k = 1.0 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
      Vec3 d = to.subtract(e.position());
      if (!(k <= 0.0) && !(d.lengthSqr() < 0.04)) {
         e.setDeltaMovement(e.getDeltaMovement().scale(0.5).add(d.normalize().scale(Math.min(strength, d.length() * 0.3) * k)));
         e.needsSync = e.syncVelocity = true;
      }
   }

   public static int blast(ServerPlayer p, Vec3 at, double r, double damage, double push, double up) {
      int n = 0;

      for (LivingEntity e : foes(p, at, r)) {
         if (sees(e, at)) {
            double k = 1.0 - 0.67 * Math.min(1.0, middle(e).distanceTo(at) / r);
            if (!(damage > 0.0) || hurt(p, e, damage * k)) {
               push(e, at, push * k, up * k);
               n++;
            }
         }
      }

      return n;
   }

   public static boolean sees(LivingEntity e, Vec3 at) {
      for (Vec3 to : new Vec3[]{middle(e), e.getEyePosition()}) {
         if (e.level().clip(new ClipContext(at.add(0.0, 0.1, 0.0), to, Block.COLLIDER, Fluid.NONE, e)).getType() == Type.MISS) {
            return true;
         }
      }

      return false;
   }
}
