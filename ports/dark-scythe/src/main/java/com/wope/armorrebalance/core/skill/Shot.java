package com.wope.armorrebalance.core.skill;

import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.world.Body;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public final class Shot extends Projectile {
   private static final Map<String, Shot.Kind> KINDS = new ConcurrentHashMap<>();
   private static final Shot.Kind NONE = new Shot.Kind("", "");
   private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(Shot.class, EntityDataSerializers.STRING);
   private static final EntityDataAccessor<Boolean> LIES = SynchedEntityData.defineId(Shot.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(Shot.class, EntityDataSerializers.FLOAT);
   public double power = 1.0;
   public int lying;
   private int bounced;
   private boolean free;
   private final Set<Integer> met = new HashSet<>();
   public final Deque<Vec3> been = new ArrayDeque<>();
   public int shed;

   public static Shot.Kind kind(String id, String mesh) {
      Shot.Kind k = new Shot.Kind(id, mesh.endsWith(":") ? "" : mesh);
      KINDS.put(id, k);
      return k;
   }

   static Shot.Kind named(String id) {
      return KINDS.getOrDefault(id, NONE);
   }

   public Shot(EntityType<? extends Shot> t, Level l) {
      super(t, l);
   }

   public static Shot send(ServerLevel l, Shot.Kind k, LivingEntity by, Vec3 from, Vec3 speed) {
      Shot s = new Shot(Kit.SHOT, l);
      s.entityData.set(KIND, k.id);
      s.setOwner(by);
      s.free = Skills.unpaid();
      s.middle(from);
      s.setDeltaMovement(speed);
      s.turn();
      s.yRotO = s.getYRot();
      s.xRotO = s.getXRot();
      l.addFreshEntity(s);
      return s;
   }

   protected void defineSynchedData(Builder data) {
      data.define(KIND, "");
      data.define(LIES, false);
      data.define(SIZE, 1.0F);
   }

   public Shot.Kind kind() {
      return named((String)this.entityData.get(KIND));
   }

   public boolean lies() {
      return (Boolean)this.entityData.get(LIES);
   }

   public Shot size(double k) {
      this.entityData.set(SIZE, (float)k);
      return this;
   }

   public Shot power(double k) {
      this.power = k;
      return this;
   }

   public float size() {
      return (Float)this.entityData.get(SIZE);
   }

   public ServerPlayer by() {
      return this.getOwner() instanceof ServerPlayer p && p.isAlive() && p.level() == this.level() ? p : null;
   }

   public ServerLevel world() {
      return (ServerLevel)this.level();
   }

   public Vec3 middle() {
      return this.position().add(0.0, this.getBbHeight() / 2.0F, 0.0);
   }

   public void middle(Vec3 v) {
      this.setPos(v.x, v.y - this.getBbHeight() / 2.0F, v.z);
   }

   public void end() {
      if (!this.isRemoved()) {
         this.discard();
         if (this.free) {
            Skills.unpaid(() -> {
               this.kind().ends.accept(this);
               return true;
            });
         } else {
            this.kind().ends.accept(this);
         }
      }
   }

   public void go(Vec3 speed) {
      this.setDeltaMovement(speed);
      this.needsSync = true;
   }

   public void seek(LivingEntity e, double degrees) {
      Vec3 v = this.getDeltaMovement();
      Vec3 to = Hits.middle(e).subtract(this.middle());
      double fast = v.length();
      double off = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, v.normalize().dot(to.normalize())))));
      if (!(fast < 0.001) && !(off < 0.5)) {
         this.go(v.normalize().lerp(to.normalize(), Math.min(1.0, degrees / off)).normalize().scale(fast));
      }
   }

   public void tick() {
      if (this.free) {
         Skills.unpaid(() -> {
            this.goes();
            return true;
         });
      } else {
         this.goes();
      }
   }

   private void goes() {
      super.tick();
      Shot.Kind k = this.kind();
      boolean seen = this.level().isClientSide();
      if (seen) {
         this.been.addFirst(this.middle());
         if (this.been.size() > 9) {
            this.been.pollLast();
         }
      }

      if (this.lies()) {
         this.lying++;
         this.setDeltaMovement(Vec3.ZERO);
         if (!seen) {
            if (k.lies != null) {
               k.lies.accept(this);
            }

            if (!this.isRemoved()) {
               if (this.lying >= k.rest) {
                  this.end();
               } else if (this.lying % 5 == 0 && this.level().noCollision(this, this.getBoundingBox().inflate(0.06))) {
                  this.entityData.set(LIES, false);
               }
            }
         }
      } else if ((seen || this.tickCount <= k.life || k.rest != 0) && this.tickCount <= k.life + 200) {
         if (!seen && k.flies != null) {
            k.flies.accept(this);
            if (this.isRemoved()) {
               return;
            }
         }

         Vec3 v = this.getDeltaMovement();
         Vec3 from = this.middle();
         BlockHitResult wall = this.level().clip(new ClipContext(from, from.add(v), Block.COLLIDER, Fluid.NONE, this));
         boolean stopped = wall.getType() != Type.MISS;
         Vec3 to = stopped ? wall.getLocation() : from.add(v);
         if (!seen) {
            for (LivingEntity e : this.along(k, from, to)) {
               if (this.met.add(e.getId())) {
                  this.middle(nearest(from, to, Hits.middle(e)));
                  boolean over = k.meets.at(this, e);
                  if (this.isRemoved()) {
                     return;
                  }

                  if (over && !k.through) {
                     this.discard();
                     return;
                  }
               }
            }
         }

         if (!stopped) {
            this.middle(to);
            this.setDeltaMovement(v.scale(this.isInWater() ? 0.8 : k.drag).add(0.0, -k.gravity, 0.0));
            this.turn();
         } else {
            Vec3 out = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i());
            this.middle(to.add(out.scale(this.getBbHeight() / 2.0F + 0.01)));
            double into = -v.dot(out);
            if (this.bounced < k.times && into * k.keep > 0.06) {
               this.bounced++;
               this.setDeltaMovement(v.add(out.scale(2.0 * into)).scale(k.keep));
               if (!seen) {
                  this.needsSync = true;
               }
            } else if (k.rest <= 0 || wall.getDirection() != Direction.UP && k.times != 0) {
               if (k.rest > 0) {
                  this.setDeltaMovement(new Vec3(0.0, -0.05, 0.0));
               } else {
                  this.setDeltaMovement(Vec3.ZERO);
                  if (!seen) {
                     this.end();
                  }
               }
            } else {
               this.setDeltaMovement(Vec3.ZERO);
               if (!seen) {
                  this.entityData.set(LIES, true);
               }
            }
         }
      } else {
         if (!seen) {
            this.end();
         }
      }
   }

   private void turn() {
      Vec3 v = this.getDeltaMovement();
      if (!(v.lengthSqr() < 1.0E-6)) {
         this.setYRot((float)Math.toDegrees(Math.atan2(-v.x, v.z)));
         this.setXRot((float)Math.toDegrees(-Math.atan2(v.y, v.horizontalDistance())));
      }
   }

   private static Vec3 nearest(Vec3 a, Vec3 b, Vec3 p) {
      Vec3 d = b.subtract(a);
      return d.lengthSqr() < 1.0E-6 ? a : a.add(d.scale(Math.max(0.0, Math.min(1.0, p.subtract(a).dot(d) / d.lengthSqr()))));
   }

   private List<LivingEntity> along(Shot.Kind k, Vec3 a, Vec3 b) {
      List<LivingEntity> l = Body.within(
         this.level(),
         new AABB(a, b).inflate(k.wide + 1.0),
         e -> this.may(k, e)
            && Body.parts(e)
               .stream()
               .anyMatch(q -> q.getBoundingBox().inflate(k.wide).contains(a) || q.getBoundingBox().inflate(k.wide).clip(a, b).isPresent())
      );
      l.sort(Comparator.comparingDouble(e -> Body.away(e, a)));
      return l;
   }

   private boolean may(Shot.Kind k, LivingEntity e) {
      if (e != this.getOwner() && e.isAlive() && e.isPickable()) {
         return !(this.getOwner() instanceof Player p)
            ? true
            : Foes.is(p, e) || k.anyone && !(e instanceof Player) && !p.isAlliedTo(e) && !(e instanceof TamableAnimal t && t.isOwnedBy(p));
      } else {
         return false;
      }
   }

   public boolean shouldRenderAtSqrDistance(double d) {
      return d < 9216.0;
   }

   public boolean isPickable() {
      return false;
   }

   protected void readAdditionalSaveData(ValueInput t) {
   }

   protected void addAdditionalSaveData(ValueOutput t) {
   }

   public static final class Kind {
      final String id;
      public final String mesh;
      public Look look = new Look(16777215, 16777215, 8421504, 5);
      public float scale = 1.0F;
      public float spin;
      public float trail;
      public float halo;
      public boolean points;
      public boolean glows;
      public boolean upright;
      public float bits;
      double gravity = 0.03;
      double drag = 0.99;
      double wide = 0.3;
      double keep;
      int life = 100;
      int times;
      public int rest;
      boolean through;
      boolean anyone;
      Shot.Meets meets = (s, e) -> true;
      Consumer<Shot> ends = s -> {};
      Consumer<Shot> flies;
      Consumer<Shot> lies;

      private Kind(String id, String mesh) {
         this.id = id;
         this.mesh = mesh;
      }

      public Shot.Kind look(Look l) {
         this.look = l;
         return this;
      }

      public Shot.Kind scale(double k) {
         this.scale = (float)k;
         return this;
      }

      public Shot.Kind falls(double gravity, double drag) {
         this.gravity = gravity;
         this.drag = drag;
         return this;
      }

      public Shot.Kind life(int ticks) {
         this.life = ticks;
         return this;
      }

      public Shot.Kind wide(double blocks) {
         this.wide = blocks;
         return this;
      }

      public Shot.Kind points(double degrees) {
         this.points = true;
         this.spin = (float)degrees;
         return this;
      }

      public Shot.Kind tumbles(double degrees) {
         this.spin = (float)degrees;
         return this;
      }

      public Shot.Kind shines(double halo, double trail) {
         this.glows = true;
         this.halo = (float)halo;
         this.trail = (float)trail;
         return this;
      }

      public Shot.Kind trail(double wide) {
         this.trail = (float)wide;
         return this;
      }

      public Shot.Kind sheds(double n) {
         this.bits = (float)n;
         return this;
      }

      public Shot.Kind bounces(double keep, int times) {
         this.keep = keep;
         this.times = times;
         return this;
      }

      public Shot.Kind rests(int ticks, boolean upright) {
         this.rest = ticks;
         this.upright = upright;
         return this;
      }

      public Shot.Kind through() {
         this.through = true;
         return this;
      }

      public Shot.Kind anyone() {
         this.anyone = true;
         return this;
      }

      public Shot.Kind meets(Shot.Meets m) {
         this.meets = m;
         return this;
      }

      public Shot.Kind ends(Consumer<Shot> c) {
         this.ends = c;
         return this;
      }

      public Shot.Kind flies(Consumer<Shot> c) {
         this.flies = c;
         return this;
      }

      public Shot.Kind lies(Consumer<Shot> c) {
         this.lies = c;
         return this;
      }
   }

   @FunctionalInterface
   public interface Meets {
      boolean at(Shot var1, LivingEntity var2);
   }
}
