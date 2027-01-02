package com.wope.armorrebalance.world;

import com.wope.armorrebalance.core.skill.Hits;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import com.wope.armorrebalance.combat.Stagger;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Look;
import com.wope.armorrebalance.core.skill.Stun;
import com.wope.armorrebalance.world.client.Motion;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.Goal.Flag;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public abstract class Foe extends Monster {
   private static final EntityDataAccessor<Integer> DOES = SynchedEntityData.defineId(Foe.class, EntityDataSerializers.INT);
   private Move now;
   private int step;
   private final Map<Move, Long> again = new HashMap<>();
   private int rest;
   private int serial;
   private boolean asleep;
   private Move last;
   public Move was;
   public int wasTick;
   public int since = 100;
   public double walked;
   public double walkedO;
   public float pace;
   public float paceO;

   protected Foe(EntityType<? extends Foe> t, Level l) {
      super(t, l);
      this.xpReward = 8;
      this.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.0);
   }

   protected void poses(Motion.Frame f, float t) {
   }

   public boolean touchable() {
      return !this.isRemoved();
   }

   public boolean isPickable() {
      return super.isPickable() && this.touchable();
   }

   public abstract List<Move> moves();

   public abstract Look look();

   protected int gap() {
      return 14;
   }

   protected double haste() {
      return 1.0;
   }

   public int dying() {
      return 20;
   }

   protected double near() {
      return 1.6;
   }

   protected boolean shy() {
      return false;
   }

   protected boolean drifts(LivingEntity t, double gap, boolean sees, boolean rests) {
      return false;
   }

   public boolean meets(LivingEntity by) {
      return true;
   }

   public boolean held() {
      return false;
   }

   public static Builder numbers(double health, double damage, double speed, double armor) {
      return Monster.createMonsterAttributes()
         .add(Attributes.MAX_HEALTH, health)
         .add(Attributes.ATTACK_DAMAGE, damage)
         .add(Attributes.MOVEMENT_SPEED, speed)
         .add(Attributes.ARMOR, armor)
         .add(Attributes.FOLLOW_RANGE, 26.0)
         .add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(0, new FloatGoal(this));
      this.goalSelector.addGoal(2, new Foe.Fight());
      this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6, 5.0E-4F));
      this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
      this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
      this.targetSelector.addGoal(1, new HurtByTargetGoal(this, Foe.class).setAlertOthers());
      this.targetSelector.addGoal(2, new NearestAttackableTargetGoal(this, Player.class, true));
   }

   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder data) {
      super.defineSynchedData(data);
      data.define(DOES, 0);
   }

   public Move now() {
      return this.now;
   }

   public int step() {
      return this.step;
   }

   public boolean does(String id) {
      return this.now != null && this.now.id.equals(id);
   }

   public Move move(String id) {
      for (Move m : this.moves()) {
         if (m.id.equals(id)) {
            return m;
         }
      }

      throw new IllegalArgumentException(this.getType() + " has no move " + id);
   }

   public Foe sleeps() {
      this.asleep = true;
      this.begin("sit");
      return this;
   }

   public boolean asleep() {
      return this.asleep;
   }

   public void wakes() {
      if (this.asleep) {
         this.asleep = false;
         this.begin("rise");
      }
   }

   protected boolean remains() {
      return true;
   }

   protected Player stirs() {
      Player p = this.close(5.5);
      return p != null && this.hasLineOfSight(p) ? p : null;
   }

   protected Player close(double r) {
      return this.level().getNearestPlayer(this.getX(), this.getY(), this.getZ(), r, e -> e instanceof Player q && !q.isCreative() && !q.isSpectator());
   }

   protected boolean isImmobile() {
      return super.isImmobile() || this.does("sit");
   }

   public boolean isSilent() {
      return super.isSilent() || this.does("sit");
   }

   public void begin(String id) {
      this.begin(this.move(id));
   }

   private void begin(Move m) {
      if (this.now != null) {
         this.ends();
      }

      this.now = this.last = m;
      this.step = 0;
      this.again.put(m, this.level().getGameTime() + m.length + m.wait);
      this.serial = this.serial + 1 & 65535;
      this.entityData.set(DOES, this.moves().indexOf(m) + 1 | this.serial << 8);
      this.getNavigation().stop();
   }

   public void ends() {
      if (this.now != null) {
         this.was = this.now;
         this.wasTick = this.step;
         this.since = 0;
         this.now = null;
         this.step = 0;
         this.rest = Math.round(this.gap() * (0.7F + this.random.nextFloat() * 0.6F));
         this.entityData.set(DOES, 0);
      }
   }

   public void rests(int ticks) {
      this.rest = ticks;
   }

   public void onSyncedDataUpdated(EntityDataAccessor<?> k) {
      super.onSyncedDataUpdated(k);
      if (DOES.equals(k) && this.level().isClientSide()) {
         int n = (Integer)this.entityData.get(DOES) & 0xFF;
         if (this.now != null) {
            this.was = this.now;
            this.wasTick = this.step;
            this.since = 0;
         }

         this.now = n > 0 && n <= this.moves().size() ? this.moves().get(n - 1) : null;
         this.step = 0;
      }
   }

   public void tick() {
      super.tick();
      if (this.level().isClientSide()) {
         if (this.now != null && this.level().isClientSide()) {
            this.step++;
         }

         if (this.was != null) {
            this.wasTick++;
         }

         this.since++;
         double dx = this.getX() - this.xo;
         double dz = this.getZ() - this.zo;
         double a = Math.toRadians(this.yBodyRot);
         double ahead = -Math.sin(a) * dx + Math.cos(a) * dz;
         double far = Math.sqrt(dx * dx + dz * dz);
         this.walkedO = this.walked;
         this.paceO = this.pace;
         this.walked += ahead < -0.01 ? -far : far;
         this.pace = this.pace + (float)((Math.min(1.0, far / 0.07) - this.pace) * 0.35);
         if (this.now != null) {
            this.yBodyRot = this.getYRot();
         }

      }
   }

   public void aiStep() {
      if (!this.level().isClientSide() && this.asleep && this.isAlive()) {
         if (!this.does("sit")) {
            this.begin("sit");
         }

         Player p = this.tickCount % 4 == 0 ? this.stirs() : null;
         if (p != null) {
            this.setTarget(p);
            this.wakes();
         }
      }

      if (!this.level().isClientSide() && this.now != null && this.isAlive()) {
         if (this.now.firm || !Stagger.is(this) && !Stun.is(this)) {
            this.getNavigation().stop();
            this.xxa = this.zza = 0.0F;
            LivingEntity t = this.getTarget();
            if (this.step < this.now.locks && t != null && t.isAlive()) {
               this.turn(t.position(), 16.0);
            }

            this.yBodyRot = this.yHeadRot = this.getYRot();
            Move m = this.now;
            m.does.at(this, this.step, t);
            if (this.now == m && ++this.step >= m.length) {
               this.ends();
            }
         } else {
            this.ends();
         }
      }

      super.aiStep();
   }

   public void turn(Vec3 to, double most) {
      double dx = to.x - this.getX();
      double dz = to.z - this.getZ();
      if (!(dx * dx + dz * dz < 0.01)) {
         this.setYRot(Mth.approachDegrees(this.getYRot(), (float)(Mth.atan2(dz, dx) * 180.0F / (float)Math.PI) - 90.0F, (float)most));
      }
   }

   private double gapTo(LivingEntity t) {
      double dx = t.getX() - this.getX();
      double dz = t.getZ() - this.getZ();
      return Math.max(0.0, Math.sqrt(dx * dx + dz * dz) - (this.getBbWidth() + t.getBbWidth()) / 2.0F);
   }

   public int phase() {
      return 0;
   }

   private Move choose(LivingEntity t) {
      double d = this.gapTo(t);
      double up = Math.abs(t.getY() - this.getY());
      long time = this.level().getGameTime();
      List<Move> fit = new ArrayList<>();
      int all = 0;

      for (Move m : this.moves()) {
         if (!m.asked
            && m.phase <= this.phase()
            && !(d < m.near)
            && !(d > m.far)
            && !(up > Math.max(2.5, m.far * 0.6))
            && this.again.getOrDefault(m, 0L) <= time
            && m.when.test(this)) {
            fit.add(m);
            all += m == this.last ? (m.weight + 2) / 3 : m.weight;
         }
      }

      if (all == 0) {
         return null;
      } else {
         int n = this.random.nextInt(all);

         for (Move mx : fit) {
            if ((n -= mx == this.last ? (mx.weight + 2) / 3 : mx.weight) < 0) {
               return mx;
            }
         }

         return null;
      }
   }

   public ServerLevel world() {
      return (ServerLevel)this.level();
   }

   public Vec3 way() {
      double a = Math.toRadians(this.getYRot());
      return new Vec3(-Math.sin(a), 0.0, Math.cos(a));
   }

   public Vec3 ahead(double far) {
      return this.ahead(far, 0.0);
   }

   public Vec3 ahead(double far, double right) {
      Vec3 w = this.way();
      return this.position().add(w.x * far - w.z * right, 0.0, w.z * far + w.x * right);
   }

   public boolean foe(LivingEntity e) {
      if (e != this && e.isAlive() && !e.isSpectator() && !this.isAlliedTo(e)) {
         return e instanceof Player p
            ? !p.isCreative()
            : e == this.getTarget()
               || e instanceof Mob m && m.getTarget() == this
               || !(e instanceof Foe) && e instanceof OwnableEntity o && o.getOwner() instanceof Player;
      } else {
         return false;
      }
   }

   public List<LivingEntity> foes(Vec3 at, double r) {
      return this.level()
         .getEntitiesOfClass(
            LivingEntity.class, new AABB(at, at).inflate(r, r, r), e -> this.foe(e) && e.position().distanceTo(at) <= r + e.getBbWidth() / 2.0F
         );
   }

   public boolean hits(LivingEntity e, double times, double shove, double lift) {
      DamageSource by = this.damageSources().mobAttack(this);
      float much = (float)(this.getAttributeValue(Attributes.ATTACK_DAMAGE) * times);
      if (!Hits.deal(e, by, much)) {
         return false;
      } else {
         double dx = this.getX() - e.getX();
         double dz = this.getZ() - e.getZ();
         if (shove > 0.0) {
            e.knockback(shove, dx, dz, by, much);
         }

         if (lift > 0.0) {
            e.setDeltaMovement(e.getDeltaMovement().add(0.0, lift, 0.0));
            e.syncVelocity = true;
         }

         return true;
      }
   }

   public List<LivingEntity> strike(double reach, double degrees, double times, double shove) {
      List<LivingEntity> met = new ArrayList<>();
      Vec3 w = this.way();
      double far = reach + this.getBbWidth() / 2.0F;

      for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(far, 1.2, far), this::foe)) {
         Vec3 to = new Vec3(e.getX() - this.getX(), 0.0, e.getZ() - this.getZ());
         double d = to.length();
         if (!(d - e.getBbWidth() / 2.0F > far)
            && (!(d > 0.8) || !(Math.toDegrees(Math.acos(Mth.clamp(to.dot(w) / d, -1.0, 1.0))) > degrees / 2.0 + 12.0))
            && this.hits(e, times, shove, 0.0)) {
            met.add(e);
         }
      }

      return met;
   }

   public List<LivingEntity> slam(Vec3 at, double r, double times, double lift) {
      List<LivingEntity> met = new ArrayList<>();

      for (LivingEntity e : this.foes(at, r)) {
         if (Math.abs(e.getY() - at.y) < 1.3 && this.hits(e, times, 0.4, lift)) {
            met.add(e);
         }
      }

      Fx.quake(this.world(), this.look(), at, r);
      Fx.shake(this.world(), at, r * 4.0, 0.5);
      return met;
   }

   public void warn(Vec3 at, double r, int ticks) {
      Fx.mark(this.world(), this.look(), at, r, ticks);
   }

   public void dash(double speed) {
      Vec3 w = this.way();
      this.setDeltaMovement(w.x * speed, this.getDeltaMovement().y, w.z * speed);
      this.needsSync = true;
   }

   public void leap(Vec3 to, int ticks) {
      double n = ticks;
      double g = 0.08;
      Vec3 d = to.subtract(this.position());
      double most = 26.0;
      if (d.horizontalDistance() > most) {
         d = new Vec3(d.x * most / d.horizontalDistance(), d.y, d.z * most / d.horizontalDistance());
      }

      double drag = (1.0 - Math.pow(0.91, n)) / 0.09;
      this.setDeltaMovement(d.x / drag, d.y / n + g * n / 2.0 * 0.98, d.z / drag);
      this.needsSync = true;
      this.setOnGround(false);
   }

   public void says(SoundEvent s, double loud, double pitch) {
      this.playSound(s, (float)loud, (float)(pitch * (0.95 + this.random.nextFloat() * 0.1)));
   }

   @Override
   public boolean hurtServer(ServerLevel l, DamageSource s, float amount) {
      if (s.getEntity() instanceof Foe && s.getEntity() != this.getTarget()) {
         return false;
      } else {
         boolean hit = super.hurtServer(l, s, amount);
         if (hit && this.isAlive()) {
            this.wakes();
         }

         return hit;
      }
   }

   @Override
   public void knockback(double strong, double x, double z, DamageSource s, float amount, boolean far) {
      if (this.now == null || !this.now.firm) {
         super.knockback(strong, x, z, s, amount, far);
      }
   }

   public void die(DamageSource s) {
      if (!this.level().isClientSide()) {
         this.ends();
      }

      super.die(s);
   }

   protected void tickDeath() {
      if (++this.deathTime >= this.dying() && !this.level().isClientSide() && !this.isRemoved()) {
         this.level().broadcastEntityEvent(this, (byte)60);
         this.remove(RemovalReason.KILLED);
      }
   }

   public boolean isMaxGroupSizeReached(int n) {
      return false;
   }

   @Override
   public void addAdditionalSaveData(ValueOutput t) {
      super.addAdditionalSaveData(t);
      t.putBoolean("Asleep", this.asleep);
   }

   @Override
   public void readAdditionalSaveData(ValueInput t) {
      super.readAdditionalSaveData(t);
      this.asleep = t.getBooleanOr("Asleep", false);
      if (this.asleep && this.remains()) {
         this.setPersistenceRequired();
      }
   }

   private final class Fight extends Goal {
      private int path;
      private int side = 1;

      Fight() {
         this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
      }

      public boolean canUse() {
         LivingEntity t = Foe.this.getTarget();
         return Foe.this.now != null || t != null && t.isAlive();
      }

      public boolean requiresUpdateEveryTick() {
         return true;
      }

      public void stop() {
         Foe.this.getNavigation().stop();
      }

      public void tick() {
         LivingEntity t = Foe.this.getTarget();
         if (Foe.this.now == null && t != null) {
            if (Foe.this.held()) {
               Foe.this.getNavigation().stop();
               Foe.this.getMoveControl().strafe(0.0F, 0.0F);
               if (Foe.this.rest > 0) {
                  Foe.this.rest--;
               }
            } else {
               Foe.this.getLookControl().setLookAt(t, 30.0F, 30.0F);
               boolean sees = Foe.this.getSensing().hasLineOfSight(t);
               double d = Foe.this.gapTo(t);
               if (Foe.this.rest > 0) {
                  Foe.this.rest--;
               } else if (sees) {
                  Move m = Foe.this.choose(t);
                  if (m != null) {
                     Foe.this.begin(m);
                     return;
                  }
               }

               if (!Foe.this.drifts(t, d, sees, Foe.this.rest > 0)) {
                  if (Foe.this.shy() && sees && d < Foe.this.near() * 0.6) {
                     Foe.this.getNavigation().stop();
                     Foe.this.getMoveControl().strafe(-0.8F, 0.25F * this.side);
                     Foe.this.lookAt(t, 30.0F, 30.0F);
                  } else if (Foe.this.rest > 0 && sees && d < Foe.this.near() + 1.2) {
                     if (Foe.this.random.nextInt(30) == 0) {
                        this.side = -this.side;
                     }

                     Foe.this.getNavigation().stop();
                     Foe.this.getMoveControl().strafe(d < Foe.this.near() ? -0.5F : 0.0F, 0.4F * this.side);
                     Foe.this.lookAt(t, 30.0F, 30.0F);
                  } else if (!(d > Foe.this.near()) && sees) {
                     Foe.this.getNavigation().stop();
                  } else if (--this.path <= 0) {
                     this.path = 6 + Foe.this.random.nextInt(6);
                     Foe.this.getNavigation().moveTo(t, Foe.this.haste());
                  }
               }
            }
         }
      }
   }
}
