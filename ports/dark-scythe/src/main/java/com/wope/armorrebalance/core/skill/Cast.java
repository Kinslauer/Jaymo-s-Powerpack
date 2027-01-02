package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.world.Body;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class Cast {
   public final ServerPlayer player;
   public final ServerLevel level;
   public final Skill skill;
   public final float held;
   public final Vec3 look;
   public final Vec3 place;
   public final LivingEntity target;
   public final boolean second;

   Cast(ServerPlayer p, Skill s, float held, float yaw, float pitch, boolean second) {
      this.player = p;
      this.level = p.level();
      this.skill = s;
      this.held = held;
      this.second = second;
      this.look = Vec3.directionFromRotation(pitch, yaw);
      this.target = target(p, this.look, s.far());
      this.place = s.use() == Skill.Use.PLACE
         ? spot(p, this.look, s.far())
         : (this.target != null ? this.target.position().add(0.0, this.target.getBbHeight() / 2.0F, 0.0) : end(p, this.look, s.far()));
   }

   /** A skill done by one who has it from somewhere else than a weapon in hand, where they look now. */
   public static Cast by(ServerPlayer p, Skill s, boolean second) {
      return new Cast(p, s, 1.0F, p.getYRot(), p.getXRot(), second);
   }

   public Vec3 eye() {
      return this.player.getEyePosition();
   }

   public Vec3 ahead() {
      Vec3 f = this.look.multiply(1.0, 0.0, 1.0);
      return f.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, this.player.getYRot()) : f.normalize();
   }

   public Vec3 end() {
      return end(this.player, this.look, this.skill.far());
   }

   static Vec3 end(LivingEntity p, Vec3 look, double far) {
      Vec3 from = p.getEyePosition();
      return p.level().clip(new ClipContext(from, from.add(look.scale(far)), Block.COLLIDER, Fluid.NONE, p)).getLocation();
   }

   public static Vec3 spot(LivingEntity p, Vec3 look, double far) {
      LivingEntity t = target(p, look, far);
      Vec3 at = t != null ? t.position() : end(p, look, far).subtract(look.scale(0.2));
      return floor(p.level(), at);
   }

   public static Vec3 floor(Level l, Vec3 at) {
      BlockHitResult h = l.clip(new ClipContext(at.add(0.0, 0.6, 0.0), at.add(0.0, -24.0, 0.0), Block.COLLIDER, Fluid.NONE, CollisionContext.empty()));
      return h.getType() == Type.MISS ? at : h.getLocation();
   }

   private static LivingEntity target(LivingEntity p, Vec3 look, double far) {
      Vec3 from = p.getEyePosition();
      Vec3 to = end(p, look, far);
      EntityHitResult h = ProjectileUtil.getEntityHitResult(
         p.level(),
         p,
         from,
         to,
         p.getBoundingBox().expandTowards(look.scale(far)).inflate(1.5),
         ex -> ex instanceof LivingEntity x && x.isAlive() && ex.isPickable() && !x.isSpectator(),
         0.35F
      );
      if (h != null && h.getEntity() instanceof LivingEntity x) {
         return x;
      } else {
         LivingEntity best = null;
         double most = 0.985;
         if (p instanceof Player me) {
            for (LivingEntity e : p.level()
               .getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(look.scale(far)).inflate(3.0), x -> Foes.is(me, x))) {
               Vec3 d = e.position().add(0.0, e.getBbHeight() / 2.0F, 0.0).subtract(from);
               double off = d.length() > far ? 0.0 : d.normalize().dot(look);
               if (off > most && p.hasLineOfSight(e)) {
                  most = off;
                  best = e;
               }
            }
         }

         return best;
      }
   }

   public List<LivingEntity> foes(double r) {
      return this.foes(this.player.position().add(0.0, this.player.getBbHeight() / 2.0F, 0.0), r);
   }

   public List<LivingEntity> foes(Vec3 at, double r) {
      return Hits.foes(this.player, at, r);
   }

   public List<LivingEntity> cone(double r, double degrees) {
      double least = Math.cos(Math.toRadians(degrees));
      Vec3 way = this.ahead();
      List<LivingEntity> l = this.foes(r);
      l.removeIf(e -> {
         Vec3 d = e.position().subtract(this.player.position()).multiply(1.0, 0.0, 1.0);
         return d.length() > e.getBbWidth() / 2.0F + 0.6 && d.normalize().dot(way) < least;
      });
      return l;
   }

   public List<LivingEntity> line(Vec3 a, Vec3 b, double wide) {
      return Hits.line(this.player, a, b, wide);
   }

   public boolean hurt(LivingEntity e, double amount) {
      return Hits.hurt(this.player, e, amount);
   }

   public Shot shoot(Shot.Kind k, double speed, double right) {
      Vec3 side = this.look.cross(new Vec3(0.0, 1.0, 0.0));
      side = side.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, this.player.getYRot() + 90.0F) : side.normalize();
      Vec3 from = this.eye().add(side.scale(right)).add(0.0, -0.2, 0.0).add(this.look.scale(0.4));
      Vec3 to = this.target != null ? Hits.middle(this.target) : end(this.player, this.look, Math.max(this.skill.far(), 16.0));
      return Shot.send(this.level, k, this.player, from, to.subtract(from).normalize().scale(speed));
   }

   public void push(LivingEntity e, Vec3 from, double strength, double up) {
      Hits.push(e, from, strength, up);
   }

   public void pull(LivingEntity e, Vec3 to, double strength) {
      Hits.pull(e, to, strength);
   }

   public void leap(double speed) {
      this.leap(this.ahead().scale(speed).add(0.0, 0.18, 0.0));
   }

   public void leap(Vec3 speed) {
      this.player.setDeltaMovement(speed);
      this.player.needsSync = this.player.syncVelocity = true;
      Skills.soft(this.player);
   }

   public void act(int n) {
      Skills.act(this.player, n);
   }

   public void sound(SoundEvent s, double volume, double pitch) {
      this.sound(this.player.position(), s, volume, pitch);
   }

   public void sound(Vec3 at, SoundEvent s, double volume, double pitch) {
      this.level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, (float)volume, (float)pitch);
   }

   public void later(int ticks, Runnable what) {
      Later.in(this.level, ticks, () -> {
         if (this.alive()) {
            what.run();
         }
      });
   }

   public void every(int from, int step, int times, IntConsumer what) {
      for (int i = 0; i < times; i++) {
         int n = i;
         this.later(from + i * step, () -> what.accept(n));
      }
   }

   public boolean alive() {
      return this.player.isAlive() && !this.player.isRemoved() && this.player.level() == this.level;
   }
}
