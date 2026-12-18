// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

public class NethermawSegmentEntity extends Entity {
   private static final EntityDataAccessor<Integer> PARENT_ID = SynchedEntityData.defineId(NethermawSegmentEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Byte> INDEX = SynchedEntityData.defineId(NethermawSegmentEntity.class, EntityDataSerializers.BYTE);
   @Nullable
   private NethermawEntity parent;
   @Nullable
   private UUID parentUuid;
   private int orphanTicks;
   private int appliedIndex = -2;
   private static volatile boolean validatingPlayerMove;

   public NethermawSegmentEntity(EntityType<? extends NethermawSegmentEntity> type, Level world) {
      super(type, world);
      this.noPhysics = true;
      this.setNoGravity(true);
   }

   protected void defineSynchedData(Builder builder) {
      builder.define(PARENT_ID, -1);
      builder.define(INDEX, (byte)-1);
   }

   void attach(NethermawEntity maw, int index) {
      this.parent = maw;
      this.parentUuid = maw.getUUID();
      this.entityData.set(PARENT_ID, maw.getId());
      this.entityData.set(INDEX, (byte)index);
      this.applyDimensions();
      this.orphanTicks = 0;
   }

   public int getIndex() {
      return (Byte)this.entityData.get(INDEX);
   }

   @Nullable
   public UUID getParentUuid() {
      return this.parentUuid;
   }

   @Nullable
   public NethermawEntity getParent() {
      return this.parent;
   }

   public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
      super.onSyncedDataUpdated(data);
      if (INDEX.equals(data)) {
         this.applyDimensions();
      }
   }

   private void applyDimensions() {
      int i = this.getIndex();
      if (i != this.appliedIndex) {
         this.appliedIndex = i;
         this.refreshDimensions();
      }
   }

   public EntityDimensions getDimensions(Pose pose) {
      int i = this.getIndex();
      if (i >= 0 && i < NethermawEntity.SEGMENTS.length) {
         double[] seg = NethermawEntity.SEGMENTS[i];
         return EntityDimensions.fixed((float)seg[2], (float)seg[4]);
      } else {
         return super.getDimensions(pose);
      }
   }

   public static void setValidatingPlayerMove(boolean validating) {
      validatingPlayerMove = validating;
   }

   public void tick() {
      super.tick();
      this.applyDimensions();
      if (this.parent == null || this.parent.isRemoved()) {
         this.parent = null;
         Level world = this.level();
         if (world.isClientSide()) {
            int id = (Integer)this.entityData.get(PARENT_ID);
            if (id >= 0 && world.getEntity(id) instanceof NethermawEntity maw) {
               this.parent = maw;
            }
         } else if (this.parentUuid != null && world instanceof ServerLevel sw && sw.getEntity(this.parentUuid) instanceof NethermawEntity maw) {
            this.parent = maw;
         }

         if (this.parent != null) {
            this.parent.registerSegment(this);
            this.orphanTicks = 0;
         } else {
            this.orphanTicks++;
            if (!world.isClientSide() && this.orphanTicks > 100) {
               this.discard();
            }
         }
      }
   }

   /** The maw places its pieces itself every tick; the server's occasional position for one never pulls it away. */
   @Override
   protected InterpolationHandler createInterpolationHandler() {
      return InterpolationHandler.NO_OP;
   }

   @Override
   protected void readAdditionalSaveData(ValueInput in) {
      in.read("Parent", UUIDUtil.CODEC).ifPresent(uuid -> this.parentUuid = uuid);
      this.entityData.set(INDEX, in.getByteOr("Index", (byte)-1));
      this.applyDimensions();
   }

   @Override
   protected void addAdditionalSaveData(ValueOutput out) {
      if (this.parentUuid != null) {
         out.store("Parent", UUIDUtil.CODEC, this.parentUuid);
      }

      out.putByte("Index", (byte)this.getIndex());
   }

   @Override
   public boolean canBeCollidedWith(@Nullable Entity other) {
      return this.parent != null && this.parent.getBehaviorState() == 5 && NethermawEntity.showsWhenSubmerged(this.getIndex())
         ? false
         : this.level().isClientSide() || !validatingPlayerMove;
   }

   public boolean canCollideWith(Entity other) {
      return !(other instanceof NethermawSegmentEntity) && !(other instanceof NethermawEntity)
         ? (other.canBeCollidedWith(this) || other.isPushable() || other.showVehicleHealth()) && !this.isPassengerOfSameVehicle(other)
         : false;
   }

   public boolean isPushable() {
      return false;
   }

   public boolean isPushedByFluid() {
      return false;
   }

   public boolean isPickable() {
      return true;
   }

   public boolean canUsePortal(boolean allowVehicles) {
      return false;
   }

   public boolean fireImmune() {
      return true;
   }

   public PushReaction getPistonPushReaction() {
      return PushReaction.IGNORE_ENTITY;
   }

   @Override
   public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
      NethermawEntity maw = this.getParent();
      if (maw != null && NethermawPower.great(source, amount)) {
         return maw.hurtServer(level, source, amount);
      }

      if (maw != null && source.getDirectEntity() instanceof Projectile p) {
         maw.deflectProjectile(p);
      }

      return false;
   }

   public boolean isAttackable() {
      return false;
   }

   public InteractionResult interact(Player player, InteractionHand hand) {
      return InteractionResult.PASS;
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return false;
   }
}
