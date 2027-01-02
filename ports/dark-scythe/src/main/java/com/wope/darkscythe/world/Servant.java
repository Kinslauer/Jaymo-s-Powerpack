package com.wope.darkscythe.world;

import com.wope.darkscythe.Lent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityReference;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.world.Foe;
import com.wope.darkscythe.Peace;
import com.wope.darkscythe.core.SetArmor;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueOutput;

public abstract class Servant extends Foe implements OwnableEntity {
   private static final EntityDataAccessor<Optional<EntityReference<LivingEntity>>> OWNER = SynchedEntityData.defineId(Servant.class, EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE);
   private static final int RECENT = 200;
   protected static final double LOOKS = 18.0;
   protected static final double LEAVES = 28.0;
   int life;

   protected Servant(EntityType<? extends Servant> t, Level l) {
      super(t, l);
      this.xpReward = 0;
      this.setPersistenceRequired();
   }

   @Override
   protected void defineSynchedData(SynchedEntityData.Builder data) {
      super.defineSynchedData(data);
      data.define(OWNER, Optional.empty());
   }

   @Override
   public EntityReference<LivingEntity> getOwnerReference() {
      return this.entityData.get(OWNER).orElse(null);
   }

   private UUID owner() {
      EntityReference<LivingEntity> r = this.getOwnerReference();
      return r == null ? null : r.getUUID();
   }

   public void lasts(int ticks) {
      this.life = ticks;
   }

   void belongs(Player p) {
      this.entityData.set(OWNER, Optional.of(EntityReference.of(p)));
   }

   public boolean of(Entity p) {
      return p != null && p.getUUID().equals(this.owner());
   }

   public ServerPlayer mistress() {
      return this.getOwner() instanceof ServerPlayer p ? p : null;
   }

   @Override
   protected boolean considersEntityAsAlly(Entity e) {
      if (this.of(e) || e instanceof Servant s && this.owner() != null && this.owner().equals(s.owner())) {
         return true;
      }

      LivingEntity p = this.getOwner();
      return p != null ? p.isAlliedTo(e) : super.considersEntityAsAlly(e);
   }

   public static boolean wants(ServerPlayer p, LivingEntity e) {
      if (!Foes.is(p, e)) {
         return false;
      } else if (e.getLastHurtByMob() == p || p.getLastHurtMob() == e && p.tickCount - p.getLastHurtMobTimestamp() < 200 || p.getLastHurtByMob() == e) {
         return true;
      } else {
         return !(e instanceof Mob m) ? false : m.getTarget() == p || m.getTarget() instanceof Servant s && s.of(p) || Peace.angry(m, p);
      }
   }

   public boolean foe(LivingEntity e) {
      ServerPlayer p = this.mistress();
      return p != null && e != this && wants(p, e);
   }

   static boolean may(Mob m, Servant s) {
      if (m.getLastHurtByMob() != s && m.getTargetUnchecked() != s) {
         ServerPlayer p = s.mistress();
         return p != null && m instanceof Enemy && !(m instanceof Servant x && x.isAlliedTo(s)) && !Peace.spares(m, p);
      } else {
         return true;
      }
   }

   LivingEntity finds(ServerPlayer p, double far) {
      List<LivingEntity> all = this.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(far, far / 2.0, far), ex -> wants(p, ex));
      if (all.isEmpty()) {
         return null;
      } else {
         List<Servant> mine = this.level().getEntitiesOfClass(Servant.class, p.getBoundingBox().inflate(28.0), s -> s != this && s.of(p));
         LivingEntity best = null;
         double least = Double.MAX_VALUE;

         for (LivingEntity e : all) {
            double d = this.distanceTo(e) + 3.5 * mine.stream().filter(s -> s.getTarget() == e).count() - (p.getLastHurtMob() == e ? 5 : 0);
            if (d < least) {
               least = d;
               best = e;
            }
         }

         return best;
      }
   }

   void looks(ServerPlayer p) {
      LivingEntity t = this.getTarget();
      if (t != null && (!t.isAlive() || !wants(p, t) || t.distanceTo(p) > 28.0)) {
         t = null;
         this.setTarget(null);
      }

      if (t == null && (this.tickCount + this.getId()) % 5 == 0) {
         t = this.finds(p, 18.0);
         if (t != null) {
            this.setTarget(t);
         }
      }
   }

   private DamageSource blow() {
      Holder<DamageType> kind = this.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.MOB_ATTACK);
      LivingEntity p = this.getOwner();
      return new DamageSource(kind, this, (Entity)(p == null ? this : p));
   }

   public boolean hits(LivingEntity e, double times, double shove, double lift) {
      float much = (float)(this.getAttributeValue(Attributes.ATTACK_DAMAGE) * times);
      DamageSource s = this.blow();
      int was = e.damageCooldownTime;
      e.damageCooldownTime = 0;
      if (!Skills.quietly(() -> e.hurtServer(this.world(), s, much))) {
         e.damageCooldownTime = was;
         return false;
      } else {
         double dx = this.getX() - e.getX();
         double dz = this.getZ() - e.getZ();
         if (shove > 0.0) {
            e.knockback(shove, dx, dz, s, much);
         }

         if (lift > 0.0) {
            e.setDeltaMovement(e.getDeltaMovement().add(0.0, lift, 0.0));
            e.needsSync = e.syncVelocity = true;
         }

         if (e instanceof Mob m && m.isAlive()) {
            m.setLastHurtByMob(this);
            if (m.getTarget() == null || m.getTarget() == this.getOwner() && this.random.nextInt(3) > 0) {
               m.setTarget(this);
            }
         }

         return true;
      }
   }

   abstract boolean buried();

   public boolean touchable() {
      return super.touchable() && !this.buried();
   }

   public boolean hurtServer(ServerLevel l, DamageSource s, float n) {
      if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
         return super.hurtServer(l, s, n);
      } else {
         Entity by = s.getEntity();
         if (!this.buried()
            && !s.is(DamageTypes.IN_WALL)
            && !s.is(DamageTypes.CRAMMING)
            && !s.is(DamageTypeTags.IS_FALL)
            && (by == null || !this.isAlliedTo(by))) {
            if (by instanceof Foe f && f != this.getTarget()) {
               this.setTarget(f);
            }

            return super.hurtServer(l, s, n);
         } else {
            return false;
         }
      }
   }

   public boolean causeFallDamage(double far, float times, DamageSource s) {
      return false;
   }

   public boolean isInWall() {
      return false;
   }

   abstract void leaves();

   /** What a Reaper's keeper is lent to have this one at their side without the suit on. */
   abstract String gift();

   public void tick() {
      super.tick();
      if (!this.level().isClientSide() && this.isAlive() && !this.isRemoved()) {
         ServerPlayer p = this.mistress();
         if (p != null && !p.isRemoved() && !p.isSpectator() && p.level() == this.level()) {
            if (--this.life <= 0 || !p.isAlive() || SetArmor.worn(p) < 3 && !Lent.to(p, this.gift())) {
               this.leaves();
            }
         } else {
            this.discard();
         }
      }
   }

   public void checkDespawn() {
   }

   @Override
   public boolean shouldBeSaved() {
      return false;
   }

   @Override
   public boolean saveAsPassenger(ValueOutput out) {
      return false;
   }

   public boolean removeWhenFarAway(double far) {
      return false;
   }

   @Override
   public boolean isPreventingPlayerRest(ServerLevel l, Player p) {
      return false;
   }

   @Override
   public boolean canUsePortal(boolean passengers) {
      return false;
   }

   public boolean canBeLeashed() {
      return false;
   }

   public boolean shouldDropExperience() {
      return false;
   }

   protected boolean shouldDropLoot(ServerLevel l) {
      return false;
   }

   public boolean canPickUpLoot() {
      return false;
   }

   public boolean canBreatheUnderwater() {
      return true;
   }
}
