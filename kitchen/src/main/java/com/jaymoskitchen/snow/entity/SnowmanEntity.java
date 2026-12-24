package com.jaymoskitchen.snow.entity;

import com.jaymoskitchen.snow.SnowHooks;
import java.util.function.Predicate;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanModel;
import com.jaymoskitchen.snow.registry.BlockSounds;

public class SnowmanEntity
extends SnowGolem {
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(SnowmanEntity.class, (EntityDataSerializer)EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> CHARGE = SynchedEntityData.defineId(SnowmanEntity.class, (EntityDataSerializer)EntityDataSerializers.FLOAT);
    private SnowmanModel model = new SnowmanModel();
    private long lastThrow;
    public static final float RIDE_HEIGHT = 3.0f;
    private long lastRiderShot;
    public static Predicate<Player> clientJumpHook;
    private int jumpCooldown;
    public static final int RIDER_CHARGE_TICKS = 50;
    private long chargeStart = -1L;

    public SnowmanEntity(EntityType<? extends SnowGolem> type, Level world) {
        super(type, world);
    }

    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MODEL, "");
        builder.define(CHARGE, Float.valueOf(0.0f));
    }

    public SnowmanModel getModel() {
        return this.model;
    }

    public void setModel(SnowmanModel model) {
        this.model = model;
        this.entityData.set(MODEL, model.encode());
        this.applyStepHeight();
        this.refreshDimensions();
    }

    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (MODEL.equals(data)) {
            this.model = SnowmanModel.decode((String)this.entityData.get(MODEL));
            this.applyStepHeight();
            this.refreshDimensions();
        }
    }

    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (this.model == null || this.model.parts.isEmpty()) {
            return super.getDefaultDimensions(pose);
        }
        float h = this.model.height();
        float headSize = this.model.head != null ? this.model.head.size() : 0.5f;
        return EntityDimensions.scalable((float)Math.min(this.model.width(), 12.0f), (float)h).withEyeHeight(h - headSize * 0.45f);
    }

    public void applySize() {
        float scale = this.model.height() / 1.9f;
        AttributeInstance hp = this.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) {
            hp.setBaseValue(Compat.clamp(4.0 * (double)scale * (double)scale, 4.0, 400.0));
        }
        this.setHealth(this.getMaxHealth());
    }

    public boolean isPushable() {
        return false;
    }

    public void performRangedAttack(LivingEntity target, float pullProgress) {
        Level level = this.level();
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel world = (ServerLevel)level;
        float size = Compat.clamp(this.model.baseSize() / 3.0f, 0.3f, 3.0f);
        long interval = (long)(20.0 * Math.max(1.0, (double)size * 1.5));
        if (world.getGameTime() - this.lastThrow < interval) {
            return;
        }
        this.lastThrow = world.getGameTime();
        BigSnowballEntity ball = BigSnowballEntity.spawnBotThrow(world, (LivingEntity)this, target.position().add(0.0, (double)target.getBbHeight() * 0.5, 0.0), size);
        ball.noAvalanche = true;
    }

    public void die(DamageSource source) {
        super.die(source);
        Level level = this.level();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            this.fallApart(world);
        }
    }

    private void fallApart(ServerLevel world) {
        float yaw = this.yBodyRot * ((float)Math.PI / 180);
        for (SnowmanModel.Part p : this.model.parts) {
            Vector3f off = new Vector3f(p.x(), 0.0f, p.z()).rotateY(-yaw);
            BigSnowballEntity ball = new BigSnowballEntity((Level)world, this.getX() + (double)off.x, this.getY() + (double)p.y(), this.getZ() + (double)off.z);
            ball.setSize(p.size());
            ball.setPacked(p.packed());
            Vec3 out = new Vec3((double)off.x, 0.0, (double)off.z);
            out = out.lengthSqr() < 1.0E-4 ? new Vec3(world.getRandom().nextDouble() - 0.5, 0.0, world.getRandom().nextDouble() - 0.5) : out;
            out = out.normalize().scale(0.15 + world.getRandom().nextDouble() * 0.15);
            ball.setDeltaMovement(out.x, 0.1, out.z);
            ball.noAvalanche = true;
            world.addFreshEntity((Entity)ball);
        }
        float h = this.model.height();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + (double)(h / 2.0f), this.getZ(), (int)(30.0f + h * 20.0f), (double)this.getBbWidth() * 0.4, (double)h * 0.4, (double)this.getBbWidth() * 0.4, 0.15);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_BREAK, SoundSource.NEUTRAL, 1.5f, 0.6f);
        this.discard();
    }

    public boolean canBeRidden() {
        return this.model.parts.size() >= 2 && this.model.height() >= 3.0f && this.isAlive();
    }

    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty() && !player.isShiftKeyDown() && SnowHooks.ridesSnowmen(player) && this.canBeRidden() && !this.isVehicle() && player.getVehicle() == null) {
            if (!this.level().isClientSide()) {
                player.startRiding((Entity)this);
            }
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    public float swayDegrees(float tickProgress) {
        return Mth.sin((double)(this.walkAnimation.position(tickProgress) * 0.6f)) * Math.min(1.0f, this.walkAnimation.speed(tickProgress)) * 6.0f;
    }

    public float swayBob(float tickProgress) {
        return Math.abs(this.swayDegrees(tickProgress) / 6.0f) * 0.06f * Math.min(3.0f, this.model.height());
    }

    private Vector3f shoulderLocal() {
        if (this.model.head != null && this.hasPumpkin()) {
            SnowmanModel.Head h = this.model.head;
            return new Vector3f(h.x(), h.y() + h.size(), h.z());
        }
        SnowmanModel.Part top = null;
        for (SnowmanModel.Part p : this.model.parts) {
            if (top != null && !(p.y() + p.size() > top.y() + top.size())) continue;
            top = p;
        }
        return top == null ? new Vector3f(0.0f, this.model.height(), 0.0f) : new Vector3f(top.x(), top.y() + top.size(), top.z());
    }

    public Vec3 shoulderPos(float tickProgress) {
        Vector3f p = this.shoulderLocal();
        p.rotateZ(this.swayDegrees(tickProgress) * ((float)Math.PI / 180));
        p.y += this.swayBob(tickProgress);
        float yaw = Mth.rotLerp((float)tickProgress, (float)this.yBodyRotO, (float)this.yBodyRot);
        p.rotateY(-yaw * ((float)Math.PI / 180));
        return this.getPosition(tickProgress).add((double)p.x, (double)p.y, (double)p.z);
    }

    public boolean canBeCollidedWith(@Nullable Entity entity) {
        Player p;
        return this.canBeRidden() && entity instanceof Player && !(p = (Player)entity).isPassenger() && p.getY() >= this.getBoundingBox().maxY - 0.05;
    }

    private boolean isOnTop(Player p) {
        AABB box = this.getBoundingBox();
        return !p.isPassenger() && Math.abs(p.getY() - box.maxY) < 0.3 && p.getX() > box.minX - 0.3 && p.getX() < box.maxX + 0.3 && p.getZ() > box.minZ - 0.3 && p.getZ() < box.maxZ + 0.3;
    }

    private boolean hasPlayerOnTop() {
        for (Player p : this.level().players()) {
            if (!this.isOnTop(p)) continue;
            return true;
        }
        return false;
    }

    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return new Vec3(this.getX(), this.getBoundingBox().maxY, this.getZ());
    }

    private void carryStanders(double dx, double dy, double dz) {
        if (dx == 0.0 && dy == 0.0 && dz == 0.0) {
            return;
        }
        for (Player p : this.level().players()) {
            if (!p.isLocalPlayer() || !this.isOnTop(p)) continue;
            p.setPos(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
        }
    }

    @Nullable
    public LivingEntity getControllingPassenger() {
        LivingEntity livingEntity;
        Entity entity = this.getFirstPassenger();
        if (entity instanceof Player) {
            Player rider = (Player)entity;
            livingEntity = rider;
        } else {
            livingEntity = super.getControllingPassenger();
        }
        return livingEntity;
    }

    private void applyStepHeight() {
        AttributeInstance step = this.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null) {
            step.setBaseValue(Compat.clamp((double)this.model.height() * 0.25, 0.6, 1.5));
        }
    }

    protected void tickRidden(Player rider, Vec3 movementInput) {
        super.tickRidden(rider, movementInput);
        float yaw = rider.getYRot();
        this.setRot(yaw, rider.getXRot() * 0.5f);
        this.yBodyRot = this.yHeadRot = yaw;
        this.yRotO = this.yHeadRot;
        this.getNavigation().stop();
        if (this.onGround() && this.jumpCooldown <= 0 && clientJumpHook != null && clientJumpHook.test(rider)) {
            double h = Compat.clamp((double)this.model.height() / 3.0, 1.5, 4.0);
            Vec3 v = this.getDeltaMovement();
            this.setDeltaMovement(v.x, Math.sqrt(0.16 * h) + 0.05, v.z);
            this.needsSync = true;
            this.jumpCooldown = 10;
            this.playSound(BlockSounds.SNOW_STEP, 1.5f, 0.5f);
        }
        if (this.jumpCooldown > 0) {
            --this.jumpCooldown;
        }
    }

    protected Vec3 getRiddenInput(Player rider, Vec3 movementInput) {
        float forward = rider.zza;
        if (forward < 0.0f) {
            forward *= 0.4f;
        }
        return new Vec3((double)(rider.xxa * 0.4f), 0.0, (double)forward);
    }

    protected float getRiddenSpeed(Player rider) {
        return (float)this.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    public Vec3 getPassengerRidingPosition(Entity passenger) {
        return this.shoulderPos(1.0f);
    }

    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
        return this.shoulderPos(1.0f).subtract(this.position());
    }

    public void riderShoot(Player rider) {
        ServerLevel world;
        block5: {
            block4: {
                Level level = this.level();
                if (!(level instanceof ServerLevel)) break block4;
                world = (ServerLevel)level;
                if (rider.getVehicle() == this) break block5;
            }
            return;
        }
        float size = Compat.clamp(this.model.baseSize() / 3.0f, 0.3f, 3.0f);
        long interval = (long)(10.0 * Math.max(1.0, (double)size * 1.2));
        if (world.getGameTime() - this.lastRiderShot < interval) {
            return;
        }
        this.lastRiderShot = world.getGameTime();
        this.throwAtCrosshair(world, rider, size);
    }

    public Vec3 riderTarget(Player rider) {
        Vec3 eye = rider.getEyePosition();
        Vec3 far = eye.add(rider.getLookAngle().scale(60.0));
        BlockHitResult hit = this.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (Entity)rider));
        return hit.getType() == HitResult.Type.MISS ? far : hit.getLocation();
    }

    public float nextThrowSize() {
        float c = this.getChargeSize();
        return c > 0.0f ? c : this.chargeSize(0.0f);
    }

    private void throwAtCrosshair(ServerLevel world, Player rider, float size) {
        Vec3 target = this.riderTarget(rider);
        float yaw = (float)(Mth.atan2((double)(target.z - this.getZ()), (double)(target.x - this.getX())) * 57.2957763671875) - 90.0f;
        this.setYRot(yaw);
        this.setYBodyRot(yaw);
        this.setYHeadRot(yaw);
        BigSnowballEntity ball = BigSnowballEntity.spawnBotThrow(world, (LivingEntity)this, target, size);
        ball.noAvalanche = true;
    }

    public float getChargeSize() {
        return ((Float)this.entityData.get(CHARGE)).floatValue();
    }

    public float chargeSize(float charge) {
        float small = Compat.clamp(this.model.baseSize() / 3.0f, 0.3f, 3.0f);
        float big = Compat.clamp(this.model.baseSize(), small, 6.0f);
        return Mth.lerp((float)charge, (float)small, (float)big);
    }

    public void riderCharge(Player rider, boolean start) {
        ServerLevel world;
        block7: {
            block6: {
                Level level = this.level();
                if (!(level instanceof ServerLevel)) break block6;
                world = (ServerLevel)level;
                if (rider.getVehicle() == this) break block7;
            }
            return;
        }
        if (start) {
            if (this.chargeStart < 0L) {
                this.chargeStart = world.getGameTime();
            }
            return;
        }
        if (this.chargeStart < 0L) {
            return;
        }
        float charge = Math.min(1.0f, (float)(world.getGameTime() - this.chargeStart) / 50.0f);
        this.chargeStart = -1L;
        this.entityData.set(CHARGE, Float.valueOf(0.0f));
        this.throwAtCrosshair(world, rider, this.chargeSize(charge));
        world.playSound(null, this.getX(), this.getY() + (double)this.model.height(), this.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 1.0f + charge, 0.6f);
    }

    public void tick() {
        ServerLevel world;
        block9: {
            block8: {
                Level level;
                super.tick();
                if (this.level().isClientSide()) {
                    this.carryStanders(this.getX() - this.xo, this.getY() - this.yo, this.getZ() - this.zo);
                }
                if (!this.isVehicle() && this.hasPlayerOnTop()) {
                    this.getNavigation().stop();
                }
                if (!((level = this.level()) instanceof ServerLevel)) break block8;
                world = (ServerLevel)level;
                if (this.chargeStart >= 0L) break block9;
            }
            return;
        }
        if (!(this.getFirstPassenger() instanceof Player)) {
            this.chargeStart = -1L;
            this.entityData.set(CHARGE, Float.valueOf(0.0f));
            return;
        }
        float charge = Math.min(1.0f, (float)(world.getGameTime() - this.chargeStart) / 50.0f);
        float size = this.chargeSize(charge);
        this.entityData.set(CHARGE, Float.valueOf(size));
        Vec3 c = this.chargeBallCenter(size);
        if (world.getGameTime() % 3L == 0L) {
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.x, c.y, c.z, 3 + (int)(size * 2.0f), (double)size * 0.5, (double)size * 0.5, (double)size * 0.5, 0.05);
        }
        if (world.getGameTime() % 6L == 0L && charge < 1.0f) {
            world.playSound(null, c.x, c.y, c.z, BlockSounds.SNOW_PLACE, SoundSource.NEUTRAL, 0.8f, 0.6f + charge * 0.8f);
        }
    }

    public Vector3f chargeBallLocal(float size) {
        float y = this.model.head != null ? this.model.head.y() + this.model.head.size() / 2.0f : this.model.height() * 0.8f;
        float front = this.model.width() / 2.0f * 0.6f + size / 2.0f + 0.2f;
        return new Vector3f(0.0f, y, front);
    }

    private Vec3 chargeBallCenter(float size) {
        Vector3f p = this.chargeBallLocal(size).rotateY(-this.yBodyRot * ((float)Math.PI / 180));
        return this.position().add((double)p.x, (double)p.y, (double)p.z);
    }

    protected void addAdditionalSaveData(ValueOutput view) {
        super.addAdditionalSaveData(view);
        view.putString("SnowModel", this.model.encode());
    }

    protected void readAdditionalSaveData(ValueInput view) {
        super.readAdditionalSaveData(view);
        this.setModel(SnowmanModel.decode(view.getStringOr("SnowModel", "")));
    }
}

