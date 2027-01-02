package com.wope.darkscythe.world;

import net.minecraft.world.entity.EntitySpawnReason;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Look;
import com.wope.armorrebalance.world.Move;
import com.wope.darkscythe.Lent;
import com.wope.darkscythe.Souls;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.Goal.Flag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Risen extends Servant {
   public static final int LIVES = 800;
   public static final int LEAST = 4;
   public static final int MOST = 6;
   private static final EntityDataAccessor<Boolean> REAPER = SynchedEntityData.defineId(Risen.class, EntityDataSerializers.BOOLEAN);
   private static final double FAR = 22.0;
   private static final double NEAR = 9.0;
   private static final List<Move> MOVES = List.of(
      new Move("rise", 40, (f, t, x) -> ((Risen)f).comes(t, false)).asked().firm(),
      new Move("spring", 34, (f, t, x) -> ((Risen)f).comes(t, true)).asked().firm(),
      new Move("crumble", 50, (f, t, x) -> ((Risen)f).goes(t)).asked().firm(),
      new Move("cut", 24, (f, t, x) -> ((Risen)f).cut(t)).reach(0.0, 1.5).locks(12).every(0.4).when(f -> !((Risen)f).reaper()),
      new Move("leap", 30, (f, t, x) -> ((Risen)f).leaps(t, x)).reach(3.0, 7.5).locks(7).every(4.0).often(14).when(f -> !((Risen)f).reaper() && f.onGround()),
      new Move("mow", 28, (f, t, x) -> ((Risen)f).mow(t)).reach(0.0, 2.4).locks(9).every(0.4).when(f -> ((Risen)f).reaper()),
      new Move("chop", 30, (f, t, x) -> ((Risen)f).chop(t)).reach(0.0, 2.6).locks(11).every(3.0).when(f -> ((Risen)f).reaper())
   );
   private int place;
   private int lost;

   public Risen(EntityType<? extends Risen> t, Level l) {
      super(t, l);
      this.blocksBuilding = false;
   }

   public List<Move> moves() {
      return MOVES;
   }

   public Look look() {
      return Souls.BONE;
   }

   public int dying() {
      return 60;
   }

   protected int gap() {
      return 9;
   }

   protected double haste() {
      return 1.25;
   }

   protected double near() {
      return this.reaper() ? 1.6 : 0.9;
   }

   @Override
   protected void defineSynchedData(SynchedEntityData.Builder data) {
      super.defineSynchedData(data);
      data.define(REAPER, false);
   }

   public boolean reaper() {
      return (Boolean)this.entityData.get(REAPER);
   }

   protected void registerGoals() {
      super.registerGoals();
      this.targetSelector.removeAllGoals(g -> true);
      this.goalSelector.getAvailableGoals().stream().filter(g -> g.getPriority() > 2).map(WrappedGoal::getGoal).toList().forEach(this.goalSelector::removeGoal);
      this.goalSelector.addGoal(4, new Risen.Keeps());
   }

   public static List<Risen> all(ServerPlayer p) {
      return new ArrayList<>(p.level().getEntities(DeathWorld.RISEN, r -> r.isAlive() && r.of(p) && !r.does("crumble")));
   }

   static int many(ServerPlayer p) {
      return 4 + Math.min(2, (Souls.of(p) + 1) / 3);
   }

   public static void raise(ServerPlayer p, Vec3 at) {
      ServerLevel l = p.level();
      int most = many(p);
      int n = 0;
      List<Risen> there = all(p);
      double turn = l.getRandom().nextDouble() * 360.0;

      for (int i = 0; i < Math.max(most, there.size()); i++) {
         Risen old = i < there.size() ? there.get(i) : null;
         if (old != null) {
            old.life = 800;
            old.place = i;
            if (old.position().distanceTo(at) < 9.0 || old.getTarget() != null || old.does("rise") || old.does("spring")) {
               continue;
            }
         }

         Vec3 to = room(l, at, turn + i * 360.0 / most, 1.5 + 2.2 * l.getRandom().nextDouble());
         int no = i;
         int wait = 7 + 5 * n++;
         Later.in(l, wait, () -> {
            if (p.isAlive() && !p.isRemoved() && p.level() == l) {
               if (old != null) {
                  if (old.isAlive() && !old.isRemoved()) {
                     old.again(to);
                  }
               } else {
                  Risen r = DeathWorld.RISEN.create(l, EntitySpawnReason.MOB_SUMMONED);
                  if (r != null) {
                     r.belongs(p);
                     r.life = 800;
                     r.place = no;
                     r.entityData.set(REAPER, no % 2 == 1);
                     r.snapTo(to.x, to.y, to.z, p.getYRot(), 0.0F);
                     r.yBodyRot = r.yHeadRot = p.getYRot();
                     r.begin(no % 3 == 2 ? "spring" : "rise");
                     l.addFreshEntity(r);
                  }
               }
            }
         });
      }
   }

   private static Vec3 room(ServerLevel l, Vec3 at, double turn, double far) {
      for (int i = 0; i < 6; i++) {
         Vec3 way = Vec3.directionFromRotation(0.0F, (float)(turn + 23 * i)).scale(far * (1.0 - i * 0.12));
         Vec3 to = Cast.floor(l, at.add(way).add(0.0, 1.2, 0.0));
         if (Math.abs(to.y - at.y) < 2.6 && l.noCollision(new AABB(to, to).inflate(0.3, 0.0, 0.3).expandTowards(0.0, 1.9, 0.0).move(0.0, 0.05, 0.0))
            )
          {
            return to;
         }
      }

      return at;
   }

   private void again(Vec3 to) {
      Fx.smoke(this.world(), Souls.SMOKE, this.position().add(0.0, 0.8, 0.0), 0.6, 6, 16);
      this.teleportTo(to.x, to.y, to.z);
      this.setDeltaMovement(Vec3.ZERO);
      this.resetFallDistance();
      this.lost = 0;
      this.begin(this.place % 3 == 2 ? "spring" : "rise");
   }

   private void near(ServerPlayer p) {
      Entity v = p.getVehicle();
      if ((v == null ? p : v).onGround()) {
         this.again(room(this.world(), v == null ? p.position() : v.position(), this.random.nextInt(360), v == null ? 2.4 : 2.4 + v.getBbWidth()));
      }
   }

   @Override
   public boolean buried() {
      return this.does("rise") && this.step() < 14 || this.does("spring") && this.step() < 4;
   }

   private void earth(int n, double wide) {
      BlockState b = this.level().getBlockState(BlockPos.containing(this.getX(), this.getY() - 0.3, this.getZ()));
      if (!b.isAir()) {
         this.world()
            .sendParticles(
               new BlockParticleOption(ParticleTypes.BLOCK, b),
               this.getX(),
               this.getY() + 0.1,
               this.getZ(),
               n,
               wide,
               0.08,
               wide,
               0.12
            );
      }
   }

   private void sound(SoundEvent s, double loud, double pitch) {
      this.level()
         .playSound(
            null,
            this.getX(),
            this.getY(),
            this.getZ(),
            s,
            SoundSource.PLAYERS,
            (float)loud,
            (float)(pitch * (0.94 + 0.12 * this.random.nextFloat()))
         );
   }

   private void comes(int t, boolean springs) {
      if (t == 0) {
         Fx.quake(this.world(), Souls.BONE, this.position(), 0.8);
         this.sound(SoundEvents.ROOTED_DIRT_BREAK, 1.4, 0.6);
      }

      if (springs) {
         if (t == 2) {
            this.earth(26, 0.3);
            this.sound(SoundEvents.SKELETON_AMBIENT, 1.0, 0.7);
            this.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.6, 0.7);
         }

         if (t == 18) {
            this.earth(16, 0.3);
            this.sound(SoundEvents.BONE_BLOCK_PLACE, 1.2, 0.7);
            this.strike(1.5, 360.0, 0.7, 0.3);
         }
      } else {
         if (t < 26 && t % 3 == 0) {
            this.earth(7, 0.25);
         }

         if (t == 5 || t == 14) {
            this.sound(SoundEvents.BONE_BLOCK_STEP, 1.0, 0.7);
         }

         if (t == 28) {
            this.sound(SoundEvents.SKELETON_AMBIENT, 0.9, 0.62);
         }
      }
   }

   private void goes(int t) {
      if (t == 1) {
         this.sound(SoundEvents.SKELETON_AMBIENT, 0.7, 0.5);
      }

      if (t == 9) {
         this.sound(SoundEvents.SKELETON_DEATH, 0.8, 0.6);
         Fx.smoke(this.world(), Souls.SMOKE, this.position().add(0.0, 0.7, 0.0), 0.5, 5, 18);
      }

      if (t == 20) {
         this.sound(SoundEvents.BONE_BLOCK_BREAK, 0.7, 0.8);
      }

      if (t == 48) {
         this.earth(8, 0.3);
         this.discard();
      }
   }

   @Override
   String gift() {
      return Lent.RISEN;
   }

   @Override
   void leaves() {
      if (!this.does("crumble")) {
         this.begin("crumble");
      }
   }

   private void cut(int t) {
      if (t == 7 || t == 13) {
         this.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.55, t == 7 ? 1.25 : 1.4);
         if (this.onGround()) {
            this.dash(0.22);
         }
      }

      if (t == 8 || t == 14) {
         this.strike(1.5, 130.0, t == 8 ? 0.7 : 0.8, 0.15);
      }
   }

   private void leaps(int t, LivingEntity x) {
      if (t == 6) {
         this.sound(SoundEvents.SKELETON_STEP, 1.0, 0.6);
      }

      if (t == 7) {
         Vec3 to = x == null
            ? this.ahead(4.0)
            : x.position().add(this.position().subtract(x.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.6 + x.getBbWidth() / 2.0F));
         if (Math.abs(to.y - this.getY()) < 3.0) {
            this.leap(to, 9);
         }
      }

      if (t == 15) {
         this.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.7, 1.0);
      }

      if (t == 17) {
         this.strike(1.7, 160.0, 1.3, 0.3);
         this.earth(8, 0.3);
      }
   }

   private void mow(int t) {
      if (t == 10) {
         this.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.8, 0.85);
      }

      if (t == 12) {
         this.strike(2.5, 170.0, 1.1, 0.3);
      }
   }

   private void chop(int t) {
      if (t == 11) {
         this.sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.7, 0.7);
      }

      if (t == 13) {
         this.strike(2.7, 50.0, 1.7, 0.1);
         Fx.burst(this.world(), Souls.BONE, this.ahead(1.9).add(0.0, 0.2, 0.0), 5, 0.15);
         this.sound(SoundEvents.TRIDENT_HIT_GROUND, 0.5, 1.1);
      }
   }

   protected void customServerAiStep(ServerLevel l) {
      super.customServerAiStep(l);
      ServerPlayer p = this.mistress();
      if (p != null && this.now() == null) {
         this.looks(p);
         if (this.getTarget() == null && !this.buried() && this.distanceTo(p) > 22.0) {
            this.near(p);
         }
      }
   }

   protected SoundEvent getAmbientSound() {
      return SoundEvents.SKELETON_AMBIENT;
   }

   public int getAmbientSoundInterval() {
      return 260;
   }

   protected SoundEvent getHurtSound(DamageSource s) {
      return SoundEvents.SKELETON_HURT;
   }

   protected SoundEvent getDeathSound() {
      return SoundEvents.SKELETON_DEATH;
   }

   public float getVoicePitch() {
      return 0.72F + this.random.nextFloat() * 0.12F;
   }

   protected float getSoundVolume() {
      return 0.6F;
   }

   public SoundSource getSoundSource() {
      return SoundSource.PLAYERS;
   }

   protected void playStepSound(BlockPos p, BlockState b) {
      this.playSound(SoundEvents.SKELETON_STEP, 0.14F, 0.8F);
   }

   public boolean isPushable() {
      return !this.buried() && super.isPushable();
   }

   private final class Keeps extends Goal {
      private int path;

      Keeps() {
         this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
      }

      public boolean canUse() {
         return Risen.this.getTarget() == null && Risen.this.now() == null && Risen.this.mistress() != null;
      }

      public boolean requiresUpdateEveryTick() {
         return true;
      }

      public void stop() {
         Risen.this.getNavigation().stop();
      }

      public void tick() {
         ServerPlayer p = Risen.this.mistress();
         if (p != null) {
            Entity v = p.getVehicle();
            Vec3 at = v == null ? p.position() : v.position();
            double wide = v == null ? 0.0 : v.getBbWidth() / 2.0F + 1.6;
            double side = (Risen.this.place % 2 == 0 ? 1 : -1) * (62 + 34 * (Risen.this.place / 2));
            Vec3 to = at.add(Vec3.directionFromRotation(0.0F, (float)(p.getYRot() + side)).scale(2.7 + wide + 0.5 * (Risen.this.place / 2)));
            double far = Math.sqrt(Mth.square(to.x - Risen.this.getX()) + Mth.square(to.z - Risen.this.getZ()));
            if (far < (Risen.this.getNavigation().isDone() ? 2.2 : 0.9)) {
               Risen.this.getNavigation().stop();
               Risen.this.lost = 0;
               Vec3 look = p.getEyePosition().add(p.getLookAngle().scale(12.0));
               Risen.this.getLookControl().setLookAt(look.x, Risen.this.getEyeY() + 0.4 * (look.y - p.getEyeY()), look.z, 8.0F, 20.0F);
            } else {
               if (--this.path <= 0) {
                  this.path = 5 + Risen.this.random.nextInt(4);
                  Vec3 floor = Cast.floor(Risen.this.level(), to.add(0.0, 1.0, 0.0));
                  boolean goes = Risen.this.getNavigation().moveTo(floor.x, floor.y, floor.z, far > 7.0 ? 1.35 : (far > 3.5 ? 1.1 : 0.85))
                     || Risen.this.getNavigation().moveTo(p, 1.2);
                  Risen.this.lost = goes && !Risen.this.getNavigation().isStuck() ? 0 : Risen.this.lost + 1;
                  if (Risen.this.lost > 5 && far > 6.0) {
                     Risen.this.near(p);
                  }
               }

               Risen.this.getLookControl().setLookAt(to.x, Risen.this.getEyeY(), to.z, 30.0F, 30.0F);
            }
         }
      }
   }
}
