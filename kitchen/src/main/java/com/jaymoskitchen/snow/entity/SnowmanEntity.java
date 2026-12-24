package com.jaymoskitchen.snow.entity;

import com.jaymoskitchen.snow.SnowHooks;
import java.util.EnumSet;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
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
    /** Riding is a Cryokinesis user's alone (SnowHooks), and their cold fills its arms in half the time it once took. */
    public static final int RIDER_CHARGE_TICKS = 25;
    /** How near it keeps to whoever woke it, and past how far it sinks into the ground and rises beside them. */
    private static final double KEEPS_WITHIN = 5.0, LEFT_BEHIND = 24.0;
    /** How long a woken one lasts where snow doesn't lie (ticks): a third of it in a hot land, a ninth where water boils away. */
    private static final int MELTS_IN = 20 * 180;
    /** Its rider's Sneak held this long gets them down, if they asked nothing else of it meanwhile. */
    private static final int GETS_DOWN = 12;
    private static final int MOST_PARTS = 6;
    private @Nullable UUID maker;
    /** Raised out of the snow by cold, not built: it goes back to snow and leaves no balls. In a Blizzard: gone with it. */
    private boolean raised;
    private boolean storm;
    private int sneaking;
    private boolean asked;
    private long chargeStart = -1L;

    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(1, new KeepNear(this));
    }

    /** Whoever's cold woke it, if they are here. */
    public @Nullable ServerPlayer maker() {
        return this.maker != null && this.level() instanceof ServerLevel world && world.getPlayerByUUID(this.maker) instanceof ServerPlayer p ? p : null;
    }

    public boolean madeBy(Player player) {
        return player.getUUID().equals(this.maker);
    }

    public boolean ofStorm() {
        return this.storm;
    }

    /** Woken by {@code by}'s cold: it goes with them and fights for them until it melts. */
    public void wokenBy(Player by, boolean raised, boolean storm) {
        this.maker = by.getUUID();
        this.raised = raised;
        this.storm = storm;
        this.applySize();
        this.setPersistenceRequired();
    }

    /** One the cold woke melts by the land it's in ({@link #tickWoken}), not a heart at a time in any warm place or a shower of rain. */
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        if (this.maker != null && source.is(DamageTypes.ON_FIRE) && !this.isOnFire()) {
            return false;
        }
        return super.hurtServer(world, source, amount);
    }

    public boolean isSensitiveToWater() {
        return this.maker == null && super.isSensitiveToWater();
    }

    /** Never whoever woke it, nor theirs. */
    public boolean canAttack(LivingEntity target) {
        ServerPlayer mine = this.maker();
        if (this.maker != null && (this.maker.equals(target.getUUID()) || target instanceof SnowmanEntity s && this.maker.equals(s.maker)
            || target instanceof OwnableEntity pet && mine != null && pet.getOwner() == mine || mine != null && SnowHooks.spares(mine, target))) {
            return false;
        }
        return super.canAttack(target);
    }

    /** Beside whoever woke it: after what they fight, back to them when it falls far behind, and slowly melting where snow doesn't lie. */
    private void tickWoken(ServerLevel world) {
        if (this.tickCount % 10 != 0) {
            return;
        }
        ServerPlayer mine = this.maker();
        if (this.storm && mine == null) {
            this.melt(world);
            return;
        }
        if (mine != null && mine.isAlive()) {
            LivingEntity foe = mine.getLastHurtMob();
            if (foe == null || mine.tickCount - mine.getLastHurtMobTimestamp() > 100) {
                foe = mine.getLastHurtByMob();
            }
            if (foe != null && foe != this.getTarget() && foe.isAlive() && foe.distanceToSqr(this) < 24.0 * 24.0 && this.canAttack(foe)) {
                this.setTarget(foe);
            }
            if (!this.isVehicle() && this.distanceToSqr(mine) > LEFT_BEHIND * LEFT_BEHIND && mine.onGround()) {
                this.riseBeside(world, mine);
            }
        }
        if (!this.storm && !SnowHooks.snowLies(world, this.blockPosition())) {
            float hot = world.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, this.position()) ? 9.0f
                : world.environmentAttributes().getValue(EnvironmentAttributes.SNOW_GOLEM_MELTS, this.position()) ? 3.0f : 1.0f;
            float left = this.getHealth() - this.getMaxHealth() * 10.0f * hot / (float)MELTS_IN;
            world.sendParticles((ParticleOptions)ParticleTypes.FALLING_WATER, this.getX(), this.getY() + (double)this.getBbHeight() * 0.6, this.getZ(), 2, (double)this.getBbWidth() * 0.4, (double)this.getBbHeight() * 0.3, (double)this.getBbWidth() * 0.4, 0.0);
            if (left <= 0.0f) {
                this.melt(world);
            } else {
                this.setHealth(left);
            }
        }
    }

    /** Sinks where it stands and comes up out of the ground near {@code to}. */
    private void riseBeside(ServerLevel world, ServerPlayer to) {
        for (int i = 0; i < 12; ++i) {
            double a = world.getRandom().nextDouble() * Math.PI * 2.0;
            double r = 2.5 + (double)this.getBbWidth() * 0.5 + world.getRandom().nextDouble() * 2.0;
            Vec3 at = new Vec3(to.getX() + Math.cos(a) * r, to.getY(), to.getZ() + Math.sin(a) * r);
            AABB there = this.getBoundingBox().move(at.subtract(this.position())).deflate(0.0, 0.05, 0.0);
            if (!world.noCollision(this, there) || world.noCollision(this, there.move(0.0, -0.6, 0.0))) {
                continue;
            }
            this.puff(world);
            this.snapTo(at.x, at.y, at.z, this.getYRot(), 0.0f);
            this.getNavigation().stop();
            this.puff(world);
            return;
        }
    }

    private void puff(ServerLevel world) {
        float h = this.model.height();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + (double)(h * 0.3f), this.getZ(), (int)(20.0f + h * 12.0f), (double)this.getBbWidth() * 0.4, (double)h * 0.3, (double)this.getBbWidth() * 0.4, 0.1);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_BREAK, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    /** It goes back to snow where it stands, and leaves nothing. */
    public void melt(ServerLevel world) {
        this.ejectPassengers();
        this.puff(world);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.NEUTRAL, 1.0f, 0.6f);
        this.discard();
    }

    /** One more ball under it, up to {@code most} across: it stands that much taller. False if it's as big as it gets, or there's no room over it. */
    public boolean grow(ServerLevel world, float most) {
        float size = Math.min(this.model.baseSize() * 1.2f, Math.max(most, this.model.baseSize()));
        AABB box = this.getBoundingBox();
        if (this.model.parts.size() >= MOST_PARTS || !world.noBlockCollision(this, new AABB(box.minX, box.maxY, box.minZ, box.maxX, box.maxY + (double)size, box.maxZ))) {
            return false;
        }
        SnowmanModel taller = new SnowmanModel();
        for (SnowmanModel.Part p : this.model.parts) {
            taller.parts.add(new SnowmanModel.Part(p.x(), p.y() + size, p.z(), p.size(), p.seed(), p.packed()));
        }
        // (last, so what is stuck in the others still belongs to them)
        taller.parts.add(new SnowmanModel.Part(0.0f, 0.0f, 0.0f, size, world.getRandom().nextInt(1000), false));
        taller.decor.addAll(this.model.decor);
        SnowmanModel.Head head = this.model.head;
        if (head != null) {
            taller.head = new SnowmanModel.Head(head.block(), head.x(), head.y() + size, head.z(), head.size());
        }
        float share = this.getHealth() / this.getMaxHealth();
        this.setModel(taller);
        this.applySize();
        this.setHealth(this.getMaxHealth() * Math.min(1.0f, share + 0.25f));
        this.puff(world);
        return true;
    }

    /** Its rider's Sneak is for a key of their power, not to get down. */
    public void asked() {
        this.asked = true;
    }

    /** Its rider gets down with a tap of Sneak, or by holding it a moment; Sneak with a key of their power asks something of it instead. */
    private void tickRider() {
        if (!(this.getFirstPassenger() instanceof ServerPlayer rider)) {
            this.sneaking = 0;
            this.asked = false;
            return;
        }
        boolean down = rider.isShiftKeyDown();
        if (down) {
            ++this.sneaking;
        }
        if (this.sneaking > 0 && !this.asked && (!down || this.sneaking >= GETS_DOWN)) {
            this.sneaking = 0;
            rider.stopRiding();
            rider.setShiftKeyDown(false);
        } else if (!down) {
            this.sneaking = 0;
            this.asked = false;
        }
    }

    /** Goes to whoever woke it when it has nothing to fight. */
    private static final class KeepNear
    extends Goal {
        private final SnowmanEntity snowman;
        private @Nullable ServerPlayer to;

        KeepNear(SnowmanEntity snowman) {
            this.snowman = snowman;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        public boolean canUse() {
            this.to = this.snowman.maker();
            return this.to != null && !this.to.isSpectator() && this.snowman.getTarget() == null && !this.snowman.isVehicle()
                && this.snowman.distanceToSqr(this.to) > this.near() * this.near();
        }

        public boolean canContinueToUse() {
            return this.to != null && this.to.isAlive() && this.snowman.getTarget() == null && this.snowman.distanceToSqr(this.to) > this.near() * this.near() * 0.5;
        }

        private double near() {
            return KEEPS_WITHIN + (double)this.snowman.getBbWidth() * 0.5;
        }

        public void tick() {
            if (this.to != null && this.snowman.tickCount % 10 == 0) {
                this.snowman.getNavigation().moveTo((Entity)this.to, 1.5);
            }
        }

        public void stop() {
            this.snowman.getNavigation().stop();
            this.to = null;
        }
    }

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
            // (cold holds one together far better than snow does alone)
            hp.setBaseValue(this.maker != null ? Compat.clamp(16.0 * (double)scale * (double)scale, 12.0, 400.0) : Compat.clamp(4.0 * (double)scale * (double)scale, 4.0, 400.0));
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
        ServerPlayer mine = this.maker();
        if (mine != null && SnowHooks.throwsFor(mine, this, target)) {
            return;
        }
        BigSnowballEntity ball = BigSnowballEntity.spawnBotThrow(world, (LivingEntity)this, target.position().add(0.0, (double)target.getBbHeight() * 0.5, 0.0), size);
        ball.noAvalanche = true;
    }

    public void die(DamageSource source) {
        super.die(source);
        Level level = this.level();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            if (this.raised) {
                this.melt(world);
            } else if (this.maker == null && (source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.DROWN))) {
                // (the heat or the rain had it: it slumps where it stands, as a snow golem does: SnowMelt)
                this.ejectPassengers();
            } else {
                this.fallApart(world);
            }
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
        float charge = Math.min(1.0f, (float)(world.getGameTime() - this.chargeStart) / (float)RIDER_CHARGE_TICKS);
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
                this.tickRider();
                if (this.maker != null) {
                    this.tickWoken(world);
                }
                if (this.chargeStart >= 0L) break block9;
            }
            return;
        }
        if (!(this.getFirstPassenger() instanceof Player)) {
            this.chargeStart = -1L;
            this.entityData.set(CHARGE, Float.valueOf(0.0f));
            return;
        }
        float charge = Math.min(1.0f, (float)(world.getGameTime() - this.chargeStart) / (float)RIDER_CHARGE_TICKS);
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
        view.storeNullable("SnowMaker", UUIDUtil.CODEC, this.maker);
        view.putBoolean("SnowRaised", this.raised);
        view.putBoolean("SnowStorm", this.storm);
    }

    protected void readAdditionalSaveData(ValueInput view) {
        super.readAdditionalSaveData(view);
        float health = this.getHealth();
        this.setModel(SnowmanModel.decode(view.getStringOr("SnowModel", "")));
        this.maker = view.read("SnowMaker", UUIDUtil.CODEC).orElse(null);
        this.raised = view.getBooleanOr("SnowRaised", false);
        this.storm = view.getBooleanOr("SnowStorm", false);
        this.setHealth(health);
    }
}

