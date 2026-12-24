package com.jaymoskitchen.snow.entity;

import com.jaymoskitchen.snow.SnowHooks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.entity.SnowmanModel;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModEntities;
import com.jaymoskitchen.snow.registry.ModItems;
import com.jaymoskitchen.snow.registry.ModSounds;
import com.jaymoskitchen.snow.util.BlockSmash;
import com.jaymoskitchen.snow.util.SnowClash;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowBlow;
import com.jaymoskitchen.snow.util.SnowFrost;
import com.jaymoskitchen.snow.util.SnowPlacer;
import com.jaymoskitchen.snow.util.DeepSnow;
import com.jaymoskitchen.snow.util.SnowmanBuilder;
import com.jaymoskitchen.snow.util.TeamThrow;

public class BigSnowballEntity
extends Entity {
    public static final float START_SIZE = 0.25f;
    public static final float FORMED_SIZE = 0.5f;
    public static final float MAX_SIZE = 10.0f;
    private static final float GROW_PER_LAYER = 0.07f;
    private static final float MAX_GROW_PER_TICK = 0.06f;
    private static final float FED_GROWTH = 0.2f;
    public static final float SOFT_SIZE = 2.0f;
    public static final float SOLID_SIZE = 0.75f;
    private static final double MAX_ROLL_SPEED = 1.0;
    private static final float MELT_PER_SECOND = 0.005f;
    private static final float MELT_NIGHT = 0.35f;
    private static final float MELT_SNOWING = 0.5f;
    private static final float MELT_STORM = 0.12f;
    private static final float MELT_HEAT = 3.0f;
    public static final float TRAP_SIZE = 1.0f;
    public static final double BARRAGE_RADIUS = 5.0;
    private static final int RELEASE_GRACE_TICKS = 7;
    private static final double RELEASE_SHOVE = 1.35;
    private static final double MAX_THROW_SPEED = 2.0;
    private static final float MAX_SPIN_PER_TICK = 0.35f;
    private static final float AIR_SPIN_PER_TICK = 0.07f;
    public static final int STATE_FREE = 0;
    public static final int STATE_FORMING = 1;
    public static final int STATE_THROWN = 3;
    /** Held up over its owner's head (Cryo's giant ball): it goes where they go and touches nobody. */
    public static final int STATE_HELD = 4;
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> OWNER_ID = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FREEZING = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.INT);
    public static final int MAX_PILE = 16;
    private static final EntityDataAccessor<Boolean> CLASHING = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PACKED = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> STACKED = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DECOR = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Quaternionfc> ROLL = SynchedEntityData.defineId(BigSnowballEntity.class, (EntityDataSerializer)EntityDataSerializers.QUATERNION);
    public static final float PIERCE_SIZE = 2.0f;
    public static final float PACKED_DAMAGE = 1.5f;
    public boolean noAvalanche;
    private int lastPushAge;
    private final Set<Long> underBall = new HashSet<Long>();
    private int idleTicks;
    private int thrownTicks;
    private float charge = 1.0f;
    /** The biggest this ball may grow: everyone's {@link SnowHooks#EVERYDAY_MAX_SIZE}, more for a Cryo owner's (see {@link SnowHooks#maxSize}). */
    private float sizeCap = SnowHooks.EVERYDAY_MAX_SIZE;
    public final Quaternionf rollRot = new Quaternionf();
    public final Quaternionf lastRollRot = new Quaternionf();
    public float renderSize = -1.0f;
    public float lastRenderSize = -1.0f;
    public static final float VANILLA_AMMO_SIZE = 0.4f;
    public static final double TEAMMATE_AMMO_RADIUS = 3.0;
    private static boolean lastTakenPacked;
    public static final float BOWL_SIZE = 5.0f;
    private @Nullable UUID stackBelow;
    private List<SnowmanModel.Decor> decorCache = List.of();
    private int homingTargetId = -1;
    private float damageMultiplier = 1.0f;
    /** Never hurts anyone (Cryo's Snow mode): it coats, shoves and floors only. */
    private boolean gentle;
    /** Made of cold, not rolled up from the ground (Cryo's): it melts away soon once let go. */
    private boolean conjured;
    /** What its burst deals at most, in place of the everyday sum for its size (0: the everyday sum). */
    private float blow;
    /** Tossed in a snowball fight: it only coats whom it hits, or floors them if it's big, and Kingdoms hears where it went. */
    private boolean tossed;
    /** Until when (this ball's age) a snowman's foot stands with nothing on it. */
    private int standsTill = 40;
    /** Whoever last stacked or dressed this ball of a snowman: it's their work. */
    private @Nullable UUID builder;
    /** A snowman's balls melt this much slower than a loose one where snow doesn't lie. */
    private static final float STANDING_MELTS = 0.15f;
    /** Whoever threw it: still theirs to be spared by once it lands and rolls. Not saved. */
    private @Nullable LivingEntity maker;
    /** When a skater last drove it on (this ball's age). */
    private int skateAge = -100;
    private Vec3 skating = Vec3.ZERO;
    /** A soft ball this size and up is only as cold as one just under it: it takes a packed one to freeze anyone solid. */
    private static final float SOFT_COAT = 2.9f, FREEZES_FROM = 3.0f;
    /** A ball made of cold melts this many times as fast. */
    private static final float CONJURED_MELTS = 12.0f;
    /** The balls held up now, by owner's id: one map a side, as one game runs both. */
    private static final java.util.Map<Integer, BigSnowballEntity> HELD = new java.util.concurrent.ConcurrentHashMap<>(), HELD_CLIENT = new java.util.concurrent.ConcurrentHashMap<>();
    private int botOwnerId = -1;
    public static final double LOB_GRAVITY = 0.03;
    public static final double LOB_DRAG = 0.99;
    private boolean clientWasClashing;
    public static Consumer<BigSnowballEntity> clientClashHook;
    private float lastSeenSize = -1.0f;
    private static final int SELF_HIT_TICKS = 10;
    private static final float SHAKE_SIZE = 2.0f;
    private static final double STOMP_FALL = 0.4;

    public BigSnowballEntity(EntityType<? extends BigSnowballEntity> type, Level world) {
        super(type, world);
    }

    public BigSnowballEntity(Level world, double x, double y, double z) {
        this(ModEntities.BIG_SNOWBALL, world);
        this.setPos(x, y, z);
    }

    public static void spawnThrown(ServerLevel world, Player player, float size, float charge) {
        BigSnowballEntity.spawnThrown(world, player, size, charge, false);
    }

    public static void spawnThrown(ServerLevel world, Player player, float size, float charge, boolean packed) {
        BigSnowballEntity.spawnThrown(world, player, size, charge, packed, 1.0);
    }

    public static void spawnThrown(ServerLevel world, Player player, float size, float charge, boolean packed, double speedMul) {
        int helpers;
        Vec3 look = player.getLookAngle();
        Vec3 center = size >= 1.0f ? player.getEyePosition().add(0.0, 0.4 + (double)(size / 2.0f), 0.0).add(look.scale(0.3)) : player.getEyePosition().add(look.scale((double)(size / 2.0f) + 0.3));
        BigSnowballEntity ball = new BigSnowballEntity((Level)world, center.x, center.y - (double)(size / 2.0f), center.z);
        ball.setSize(size);
        ball.setOwner(player);
        ball.setState(3);
        ball.setPacked(packed);
        ball.charge = charge;
        double speed = speedMul * 2.0 * (0.3 + 0.7 * (double)charge) / (1.0 + (double)(size - 0.5f) * 0.5);
        if (size >= 1.0f && (helpers = TeamThrow.consumeHelpers(world, player) + SnowHooks.helpers(player)) > 0) {
            speed *= 1.0 + 0.45 * (double)Math.min(3, helpers);
        }
        Vec3 v = look.scale(speed).add(player.getDeltaMovement().multiply(1.0, 0.0, 1.0));
        ball.setDeltaMovement(v);
        world.addFreshEntity((Entity)ball);
        SnowEngulf.attach(player, ball);
        BigSnowballEntity.throwSound(world, player.getX(), player.getEyeY(), player.getZ(), size, charge);
    }

    private static void throwSound(ServerLevel world, double x, double y, double z, float size, float charge) {
        boolean big = size >= 1.0f;
        world.playSound(null, x, y, z, big ? ModSounds.SNOW_CRUNCH_LOUD : ModSounds.SNOW_CRUNCH, SoundSource.PLAYERS, big ? 1.0f + Math.min(0.6f, size * 0.15f) : 0.45f, Compat.clamp(1.3f - size * 0.1f, 0.7f, 1.3f) + (big ? 0.0f : world.getRandom().nextFloat() * 0.25f - 0.1f));
        if (size >= 1.0f) {
            world.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, Math.min(2.0f, 0.5f + size * 0.15f) * (0.5f + 0.5f * charge), Compat.clamp(1.0f - size * 0.07f, 0.5f, 1.0f));
        }
        if (size >= 3.0f) {
            world.playSound(null, x, y, z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, Math.min(2.0f, 0.4f + size * 0.15f) * (0.5f + 0.5f * charge), Compat.clamp(0.9f - size * 0.04f, 0.5f, 0.9f));
        }
    }

    public static boolean barrageThrow(ServerLevel world, Player player, boolean left) {
        Vec3 look = player.getLookAngle();
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
        Vec3 eye = player.getEyePosition();
        float invSize = BigSnowballEntity.takeHandAmmo(player, left);
        if (invSize <= 0.0f) {
            invSize = BigSnowballEntity.takeInventoryAmmo(player);
        }
        BigSnowballEntity best = null;
        double bestScore = Double.MAX_VALUE;
        if (invSize > 0.0f) {
            best = new BigSnowballEntity((Level)world, player.getX(), player.getY(), player.getZ());
            best.setSize(invSize);
            best.setPacked(lastTakenPacked);
        }
        if (best == null) {
            for (Player mate : world.getEntitiesOfClass(Player.class, player.getBoundingBox().inflate(3.0), p -> p != player && p.isAlive() && (player.getTeam() == null || player.isAlliedTo((Entity)p)))) {
                float mateSize = BigSnowballEntity.takeInventoryAmmo(mate);
                if (!(mateSize > 0.0f)) continue;
                best = new BigSnowballEntity((Level)world, player.getX(), player.getY(), player.getZ());
                best.setSize(mateSize);
                best.setPacked(lastTakenPacked);
                invSize = mateSize;
                world.playSound(null, mate.getX(), mate.getY(), mate.getZ(), ModSounds.SNOW_CRUNCH_LOUD, SoundSource.PLAYERS, 1.0f, 1.2f);
                break;
            }
        }
        if (best == null) {
            for (BigSnowballEntity b2 : world.getEntitiesOfClass(BigSnowballEntity.class, player.getBoundingBox().inflate(5.0), b -> b.getState() == 0 && b.getSize() < 1.0f && b.getOwner() == null && !b.isStacked())) {
                Vec3 to = b2.position().subtract(player.position());
                boolean onRightSide = to.dot(right) > 0.0;
                double d = to.lengthSqr();
                int n = onRightSide == !left ? 0 : 100;
                double score = d + (double)n;
                if (!(score < bestScore)) continue;
                bestScore = score;
                best = b2;
            }
        }
        if (best == null) {
            return false;
        }
        if (best != null && invSize <= 0.0f && best.isPile()) {
            best.setAmmo(best.getAmmo() - 1);
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), best.getX(), best.getY() + 0.3, best.getZ(), 4, 0.15, 0.1, 0.15, 0.05);
            BigSnowballEntity one = new BigSnowballEntity((Level)world, best.getX(), best.getY(), best.getZ());
            one.setSize(best.getSize());
            one.setPacked(best.isPacked());
            best = one;
            invSize = one.getSize();
        }
        if (invSize <= 0.0f) {
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), best.getX(), best.getY() + 0.2, best.getZ(), 6, 0.15, 0.1, 0.15, 0.05);
        }
        BigSnowballEntity.sendFromHand(world, player, left, best, invSize > 0.0f);
        return true;
    }

    /** A hand-sized ball made of nothing (Cryo's barrage) leaves {@code left}'s hand: it coats what it hits and never hurts. */
    public static void conjuredThrow(ServerLevel world, Player player, boolean left, float size) {
        BigSnowballEntity ball = new BigSnowballEntity(world, player.getX(), player.getY(), player.getZ());
        ball.setSize(size);
        ball.setGentle(true);
        BigSnowballEntity.sendFromHand(world, player, left, ball, true);
    }

    private static void sendFromHand(ServerLevel world, Player player, boolean left, BigSnowballEntity best, boolean fresh) {
        Vec3 look = player.getLookAngle();
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
        Vec3 eye = player.getEyePosition();
        float size = best.getSize();
        Vec3 hand = eye.add(right.scale(left ? -0.42 : 0.42)).add(0.0, -0.35, 0.0).add(look.scale(0.55));
        best.setPos(hand.x, hand.y - (double)(size / 2.0f), hand.z);
        Vec3 far = eye.add(look.scale(40.0));
        BlockHitResult aimHit = world.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (Entity)player));
        Vec3 target = aimHit.getType() == HitResult.Type.MISS ? far : aimHit.getLocation();
        if (target.distanceToSqr(eye) < 9.0) {
            target = eye.add(look.scale(3.0));
        }
        Vec3 dir = target.subtract(hand).normalize();
        best.setOwner(player);
        best.setState(3);
        best.thrownTicks = 0;
        best.charge = 0.7f;
        double spread = 0.04;
        Vec3 v = dir.scale(1.9).add((world.getRandom().nextDouble() - 0.5) * spread, (world.getRandom().nextDouble() - 0.5) * spread, (world.getRandom().nextDouble() - 0.5) * spread);
        best.setDeltaMovement(v);
        best.needsSync = true;
        if (fresh) {
            world.addFreshEntity((Entity)best);
        }
        world.playSound(null, hand.x, hand.y, hand.z, ModSounds.SNOW_CRUNCH, SoundSource.PLAYERS, 0.4f, 1.1f + world.getRandom().nextFloat() * 0.3f);
    }

    /** A hand-sized ball from the hand on that arm's side, or -1 if it holds none. */
    public static float takeHandAmmo(Player player, boolean leftArm) {
        boolean mainIsLeft = player.getMainArm() == HumanoidArm.LEFT;
        ItemStack stack = leftArm == mainIsLeft ? player.getMainHandItem() : player.getOffhandItem();
        if (!stack.is(ModItems.SNOWBALL_CHUNK) || SnowballChunkItem.isTwoHanded(stack)) {
            return -1.0f;
        }
        float size = SnowballChunkItem.getSize(stack);
        lastTakenPacked = SnowballChunkItem.isPacked(stack);
        stack.consume(1, (LivingEntity)player);
        return size;
    }

    public static float takeInventoryAmmo(Player player) {
        Inventory inv = player.getInventory();
        lastTakenPacked = false;
        for (int pass = 0; pass < 2; ++pass) {
            for (int i = 0; i < inv.getContainerSize(); ++i) {
                ItemStack stack = inv.getItem(i);
                if (pass == 0 && stack.is(ModItems.SNOWBALL_CHUNK) && !SnowballChunkItem.isTwoHanded(stack)) {
                    float size = SnowballChunkItem.getSize(stack);
                    lastTakenPacked = SnowballChunkItem.isPacked(stack);
                    stack.consume(1, (LivingEntity)player);
                    return size;
                }
                if (pass != 1 || !stack.is(Items.SNOWBALL)) continue;
                stack.consume(1, (LivingEntity)player);
                return 0.4f;
            }
        }
        return -1.0f;
    }

    public static boolean hasInventoryAmmo(Player player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); ++i) {
            ItemStack stack = inv.getItem(i);
            if (!stack.is(Items.SNOWBALL) && (!stack.is(ModItems.SNOWBALL_CHUNK) || SnowballChunkItem.isTwoHanded(stack))) continue;
            return true;
        }
        return false;
    }

    public static void spawnOnGround(ServerLevel world, Player player, float size) {
        BigSnowballEntity.spawnOnGround(world, player, size, false);
    }

    public static void spawnOnGround(ServerLevel world, Player player, float size, boolean packed) {
        BigSnowballEntity.spawnDropped(world, player, size, packed, 1, false);
    }

    public static void spawnBowled(ServerLevel world, Player player, float size, float charge, boolean packed) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
        Vec3 pos = player.position().add(flat.scale(0.6 + (double)size * 0.6)).add(0.0, Math.min(1.2, (double)size * 0.2), 0.0);
        if (!world.noCollision(AABB.ofSize((Vec3)pos.add(0.0, (double)(size / 2.0f), 0.0), (double)size, (double)size, (double)size))) {
            pos = pos.add(0.0, -pos.y + player.getY() + 0.2, 0.0);
        }
        BigSnowballEntity ball = new BigSnowballEntity((Level)world, pos.x, pos.y, pos.z);
        ball.setSize(size);
        ball.setPacked(packed);
        double speed = Math.min(1.0, 0.3 + 0.5 * (double)charge);
        ball.setDeltaMovement(flat.scale(speed));
        world.addFreshEntity((Entity)ball);
        SnowEngulf.attach(player, ball);
        world.playSound(null, pos.x, pos.y, pos.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.2f, 0.6f);
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), pos.x, pos.y + 0.1, pos.z, (int)(10.0f + size * 4.0f), (double)size * 0.4, 0.05, (double)size * 0.4, 0.1);
    }

    public static void spawnDropped(ServerLevel world, Player player, float size, boolean packed, int count, boolean atFeet) {
        Vec3 pos;
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
        boolean big = size >= 1.0f;
        double height = big && !atFeet ? (double)player.getEyeHeight() + 0.1 : 0.2;
        Vec3 vec3 = pos = atFeet ? player.position().add(0.0, 0.2, 0.0) : player.position().add(flat.scale(0.6 + (double)size * 0.6)).add(0.0, height, 0.0);
        if (height > 0.2 && !world.noCollision(AABB.ofSize((Vec3)pos.add(0.0, (double)(size / 2.0f), 0.0), (double)size, (double)size, (double)size))) {
            pos = pos.add(0.0, 0.2 - height, 0.0);
        }
        if (big && !atFeet && player instanceof ServerPlayer) {
            ServerPlayer sp = (ServerPlayer)player;
            SnowNetworking.sendToSelfAndTracking(sp, new SnowNetworking.CarryAnimS2C(sp.getId(), false));
        }
        int left = Math.max(1, count);
        int i = 0;
        while (left > 0) {
            int amount = big ? 1 : Math.min(16, left);
            left -= amount;
            Vec3 p = pos.add((double)(i % 3 - 1) * 0.35 * (double)(i > 0 ? 1 : 0), 0.0, (double)(i / 3) * 0.35);
            BigSnowballEntity ball = new BigSnowballEntity((Level)world, p.x, p.y, p.z);
            ball.setSize(size);
            ball.setPacked(packed);
            ball.setAmmo(amount);
            if (!atFeet) {
                ball.setDeltaMovement(big ? Vec3.ZERO : flat.scale(0.2).add(0.0, 0.1, 0.0));
            }
            world.addFreshEntity((Entity)ball);
            if (big) {
                SnowEngulf.attach(player, ball);
            }
            ++i;
        }
        world.playSound(null, pos.x, pos.y, pos.z, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SIZE, Float.valueOf(0.25f));
        builder.define(STATE, 0);
        builder.define(OWNER_ID, -1);
        builder.define(FREEZING, false);
        builder.define(AMMO, 1);
        builder.define(CLASHING, false);
        builder.define(PACKED, false);
        builder.define(ROLL, new Quaternionf());
        builder.define(STACKED, false);
        builder.define(DECOR, "");
    }

    public boolean isStacked() {
        return (Boolean)this.entityData.get(STACKED);
    }

    public @Nullable UUID getStackBelow() {
        return this.stackBelow;
    }

    public List<SnowmanModel.Decor> getDecor() {
        return new ArrayList<SnowmanModel.Decor>(this.decorCache);
    }

    public List<SnowmanModel.Decor> decorView() {
        return this.decorCache;
    }

    public void setDecor(List<SnowmanModel.Decor> list) {
        SnowmanModel m = new SnowmanModel();
        m.decor.addAll(list);
        this.entityData.set(DECOR, m.encode());
    }

    public void stackOn(BigSnowballEntity under) {
        this.stackBelow = under.getUUID();
        this.freezeInStack();
    }

    public void makeStackBase() {
        if (!this.isStacked()) {
            this.stackBelow = null;
            this.freezeInStack();
        }
    }

    private void freezeInStack() {
        this.setOwner(null);
        this.setDeltaMovement(Vec3.ZERO);
        this.rollRot.identity();
        this.lastRollRot.identity();
        this.entityData.set(ROLL, new Quaternionf());
        this.entityData.set(STACKED, true);
    }

    public void unstack() {
        if (!this.isStacked()) {
            return;
        }
        this.entityData.set(STACKED, false);
        this.stackBelow = null;
        Level level = this.level();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            for (SnowmanModel.Decor d : this.decorCache) {
                this.spawnAtLocation(world, new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)d.item()))));
            }
        }
        this.setDecor(List.of());
        this.idleTicks = 0;
    }

    /** This foot of a snowman stands with nothing on it yet for {@code ticks}. */
    public void keepStanding(int ticks) {
        this.standsTill = this.tickCount + ticks;
    }

    private void checkStackSupport(ServerLevel world) {
        if (this.tickCount < this.standsTill || this.tickCount % 10 != 0) {
            return;
        }
        if (this.stackBelow != null) {
            BigSnowballEntity below;
            Entity entity = world.getEntity(this.stackBelow);
            if (!(entity instanceof BigSnowballEntity) || (below = (BigSnowballEntity)entity).isRemoved() || !below.isStacked()) {
                this.unstack();
            }
        } else if (!SnowmanBuilder.hasBallOnTop(world, this)) {
            this.unstack();
        }
    }

    public float getSize() {
        return ((Float)this.entityData.get(SIZE)).floatValue();
    }

    /** Lets this ball grow to {@code cap} (Cryo's giant balls); never lowers it. */
    public void raiseSizeCap(float cap) {
        this.sizeCap = Math.max(this.sizeCap, Math.min(MAX_SIZE, cap));
    }

    public void setGentle(boolean gentle) {
        this.gentle = gentle;
    }

    /** Thrown in play: see {@link SnowHooks#toss}. */
    public void setTossed() {
        this.tossed = true;
        this.gentle = true;
    }

    /** Whoever last stacked or dressed this ball of a snowman, or null. */
    public @Nullable UUID builder() {
        return this.builder;
    }

    public void setBuilder(@Nullable UUID by) {
        this.builder = by;
    }

    public void setSize(float size) {
        this.sizeCap = Math.max(this.sizeCap, SnowHooks.maxSize(this.getOwner()));
        this.entityData.set(SIZE, Float.valueOf(Compat.clamp(size, 0.25f, Math.min(MAX_SIZE, this.sizeCap))));
    }

    public int getState() {
        return (Integer)this.entityData.get(STATE);
    }

    public void setState(int state) {
        this.entityData.set(STATE, state);
        this.idleTicks = 0;
        this.entityData.set(FREEZING, false);
    }

    public int getAmmo() {
        return (Integer)this.entityData.get(AMMO);
    }

    public void setAmmo(int ammo) {
        this.entityData.set(AMMO, Compat.clamp(ammo, 1, 16));
    }

    public boolean isPacked() {
        return (Boolean)this.entityData.get(PACKED);
    }

    public void setPacked(boolean packed) {
        this.entityData.set(PACKED, packed);
    }

    private void packInWater(ServerLevel world) {
        this.setPacked(true);
        float s = this.getSize();
        world.sendParticles((ParticleOptions)ParticleTypes.SPLASH, this.getX(), this.getY() + (double)(s / 2.0f), this.getZ(), 20, (double)(s / 2.0f), (double)(s / 2.0f), (double)(s / 2.0f), 0.1);
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), this.getX(), this.getY() + (double)(s / 2.0f), this.getZ(), (int)(10.0f + s * 10.0f), (double)(s / 2.0f), (double)(s / 2.0f), (double)(s / 2.0f), 0.1);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.GLASS_PLACE, SoundSource.PLAYERS, 0.8f, 1.6f);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.5f, 1.4f);
    }

    public boolean isClashing() {
        return (Boolean)this.entityData.get(CLASHING);
    }

    public void setClashing(boolean clashing) {
        this.entityData.set(CLASHING, clashing);
        this.setDeltaMovement(Vec3.ZERO);
        this.needsSync = true;
    }

    public void launchHoming(LivingEntity target, float damageMult) {
        this.homingTargetId = target.getId();
        this.damageMultiplier = damageMult;
        this.thrownTicks = 0;
        this.charge = 1.0f;
        Vec3 to = target.getEyePosition().subtract(this.position().add(0.0, (double)(this.getSize() / 2.0f), 0.0));
        this.setDeltaMovement(to.normalize().scale(1.4));
        this.needsSync = true;
    }

    public @Nullable LivingEntity getBotOwner() {
        LivingEntity l;
        if (this.botOwnerId < 0) {
            return null;
        }
        Entity entity = this.level().getEntity(this.botOwnerId);
        return entity instanceof LivingEntity ? (l = (LivingEntity)entity) : null;
    }

    private boolean isBotSide(Entity e) {
        if (this.botOwnerId < 0) {
            return false;
        }
        return e.getId() == this.botOwnerId || e.getVehicle() != null && e.getVehicle().getId() == this.botOwnerId;
    }

    private boolean sameThrower(BigSnowballEntity b) {
        if (this.botOwnerId >= 0 || b.botOwnerId >= 0) {
            return this.botOwnerId == b.botOwnerId;
        }
        Player mine = this.getOwner();
        return mine != null && mine == b.getOwner();
    }

    public void setBotOwner(@Nullable LivingEntity bot) {
        this.botOwnerId = bot == null ? -1 : bot.getId();
    }

    public static BigSnowballEntity spawnBotThrow(ServerLevel world, LivingEntity bot, Vec3 target, float size) {
        Vec3 center = BigSnowballEntity.lobStart(bot, target, size);
        BigSnowballEntity ball = new BigSnowballEntity((Level)world, center.x, center.y - (double)(size / 2.0f), center.z);
        ball.setSize(size);
        ball.setState(3);
        ball.botOwnerId = bot.getId();
        ball.charge = 1.0f;
        ball.setDeltaMovement(BigSnowballEntity.lobVelocity(center, target));
        world.addFreshEntity((Entity)ball);
        world.playSound(null, bot.getX(), bot.getEyeY(), bot.getZ(), SoundEvents.SNOW_GOLEM_SHOOT, SoundSource.HOSTILE, 1.0f, 0.7f);
        return ball;
    }

    public static Vec3 lobStart(LivingEntity bot, Vec3 target, float size) {
        Vec3 eye = bot.getEyePosition();
        Vec3 flat = new Vec3(target.x - eye.x, 0.0, target.z - eye.z);
        Vec3 dirFlat = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
        return eye.add(dirFlat.scale(1.0 + (double)(size / 2.0f))).add(0.0, 0.3, 0.0);
    }

    public static Vec3 lobVelocity(Vec3 from, Vec3 target) {
        Vec3 flat = new Vec3(target.x - from.x, 0.0, target.z - from.z);
        double dist = flat.horizontalDistance();
        Vec3 dir = dist < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.scale(1.0 / dist);
        int n = Math.max(1, (int)Math.ceil(dist / 0.9));
        double s = 0.0;
        double sumS = 0.0;
        double pow = 1.0;
        for (int k = 0; k < n; ++k) {
            sumS += (s += pow);
            pow *= 0.99;
        }
        double h = dist / s;
        double vy = (target.y - from.y + 0.03 * sumS) / s;
        return new Vec3(dir.x * h, vy, dir.z * h);
    }

    public boolean isPile() {
        return this.getAmmo() > 1;
    }

    public boolean isFreezing() {
        return (Boolean)this.entityData.get(FREEZING);
    }

    /** Whoever threw or pushes this ball: a player, or a bot or snowman throwing for one. */
    public @Nullable LivingEntity thrower() {
        Player owner = this.getOwner();
        return owner != null ? owner : this.getBotOwner();
    }

    public @Nullable Player getOwner() {
        Player p;
        int id = (Integer)this.entityData.get(OWNER_ID);
        if (id < 0) {
            return null;
        }
        Entity entity = this.level().getEntity(id);
        return entity instanceof Player ? (p = (Player)entity) : null;
    }

    public boolean isOwnedBy(Player player) {
        return ((Integer)this.entityData.get(OWNER_ID)).intValue() == player.getId();
    }

    public void setOwner(@Nullable Player player) {
        this.entityData.set(OWNER_ID, (player == null ? -1 : player.getId()));
    }

    public void keepPushing(Player player) {
        this.setOwner(player);
        this.lastPushAge = this.tickCount;
    }

    public static @Nullable BigSnowballEntity findPushedBy(Level world, Player player) {
        List list = world.getEntitiesOfClass(BigSnowballEntity.class, player.getBoundingBox().inflate(6.0), b -> b.getState() == 0 && b.isOwnedBy(player));
        return list.isEmpty() ? null : (BigSnowballEntity)(list.getFirst());
    }

    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (SIZE.equals(data)) {
            this.refreshDimensions();
        }
        if (DECOR.equals(data)) {
            this.decorCache = List.copyOf(SnowmanModel.decode((String)((String)this.entityData.get(BigSnowballEntity.DECOR))).decor);
        }
        if (CLASHING.equals(data) && this.level().isClientSide()) {
            boolean now = this.isClashing();
            if (now && !this.clientWasClashing && this.tickCount > 1) {
                clientClashHook.accept(this);
            }
            this.clientWasClashing = now;
        }
    }

    public EntityDimensions getDimensions(Pose pose) {
        float s = this.getSize();
        return EntityDimensions.scalable((float)s, (float)s);
    }

    protected double getDefaultGravity() {
        if (this.homingTargetId >= 0) {
            return 0.0;
        }
        return this.getState() == 3 ? 0.03 : 0.04;
    }

    public float maxUpStep() {
        return 0.6f + this.getSize() * 0.2f;
    }

    private float size() {
        return this.getSize();
    }

    public boolean isSolid() {
        return this.getState() == 0 && this.getSize() >= 0.75f && !this.isRemoved();
    }

    public boolean canBeCollidedWith(@Nullable Entity other) {
        Player p;
        LivingEntity l;
        if (this.isStacked()) {
            LivingEntity l2;
            return !(other instanceof LivingEntity) || !SnowEngulf.isEngulfed(l2 = (LivingEntity)other);
        }
        if (!this.isSolid()) {
            return false;
        }
        if (other instanceof LivingEntity && SnowEngulf.isEngulfed(l = (LivingEntity)other)) {
            return false;
        }
        if (other instanceof LivingEntity && this.getSize() >= 2.0f) {
            return false;
        }
        return !(other instanceof Player && this.isOwnedBy(p = (Player)other));
    }

    public void tick() {
        LivingEntity target;
        Entity v;
        super.tick();
        Level world = this.level();
        int state = this.getState();
        Player owner = this.getOwner();
        if (world.isClientSide()) {
            this.tickRenderSize();
        }
        if (this.isStacked()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.lastRollRot.identity();
            this.rollRot.identity();
            if (world instanceof ServerLevel) {
                ServerLevel sw = (ServerLevel)world;
                this.checkStackSupport(sw);
                this.meltStanding(sw);
            }
            return;
        }
        if (state == STATE_HELD) {
            this.tickHeld(world, owner);
            return;
        }
        if (state == 1) {
            this.setDeltaMovement(Vec3.ZERO);
            this.lastRollRot.set((Quaternionfc)this.rollRot);
            if (world.isClientSide()) {
                this.clientFormEffects(world);
            }
            return;
        }
        if (state == 0 && owner != null) {
            boolean holding;
            boolean skated = !world.isClientSide() && this.tickCount - this.skateAge <= 5;
            boolean bl = holding = skated || owner.isAlive() && owner.isShiftKeyDown() && (world.isClientSide() || this.tickCount - this.lastPushAge <= 7) && owner.distanceToSqr((Entity)this) < (5.0 + (double)this.getSize()) * (5.0 + (double)this.getSize());
            if (skated) {
                this.followSkater(owner);
            } else if (holding) {
                this.followPusher(owner);
            } else if (!world.isClientSide()) {
                Vec3 push = this.getDeltaMovement();
                if (push.horizontalDistanceSqr() > 0.0025000000000000005) {
                    this.setDeltaMovement(push.x * 1.35, push.y, push.z * 1.35);
                    this.needsSync = true;
                }
                this.setOwner(null);
                owner = null;
            }
        }
        if (this.isClashing()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.lastRollRot.set((Quaternionfc)this.rollRot);
            return;
        }
        if (!world.isClientSide() && !this.isPacked() && this.isInWater()) {
            this.packInWater((ServerLevel)world);
        }
        if (state == 3 && this.homingTargetId >= 0 && !world.isClientSide() && (v = world.getEntity(this.homingTargetId)) instanceof LivingEntity && (target = (LivingEntity)v).isAlive()) {
            Vec3 want = target.getBoundingBox().getCenter().subtract(this.position().add(0.0, (double)(this.getSize() / 2.0f), 0.0)).normalize().scale(1.4);
            this.setDeltaMovement(this.getDeltaMovement().lerp(want, 0.35));
            this.needsSync = true;
        }
        if (state == 3 && world instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel)world;
            this.smashBlocksAhead(sw);
        }
        Vec3 before = this.position();
        boolean wasOnGround = this.onGround();
        this.applyGravity();
        Vec3 pre = this.getDeltaMovement();
        this.move(MoverType.SELF, pre);
        this.applyEffectsFromBlocks();
        Vec3 moved = this.position().subtract(before);
        double rolled = moved.horizontalDistance();
        if (state == 3) {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.99));
        } else {
            this.rollPhysics(world, owner != null, wasOnGround, pre, moved);
        }
        if (state == 0) {
            this.applyPowderSnowInside(world, owner);
        }
        if (world.isClientSide()) {
            this.lastRollRot.set((Quaternionfc)this.rollRot);
            this.rollRot.set((Quaternionfc)this.entityData.get(ROLL));
            if (state == 3) {
                this.clientTrail(world, moved);
            } else if (!this.isPile()) {
                this.clientRollEffects(world, moved);
            }
            return;
        }
        this.updateRollVisual(moved, rolled);
        if (rolled > 0.001) {
            this.entityData.set(ROLL, new Quaternionf((Quaternionfc)this.rollRot));
        }
        ServerLevel serverWorld = (ServerLevel)world;
        if (state == 3) {
            this.tickThrown(serverWorld, owner, before);
            return;
        }
        if (owner != null && this.tickCount % 10 == 0 && this.tickCount - this.skateAge > 5) {
            float size = this.getSize();
            int amp = size < 0.75f ? -1 : (size < 1.5f ? 0 : (size < 2.25f ? 1 : 2));
            if (amp >= 0) {
                owner.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, amp, false, false, true));
            }
        }
        if (this.onGround() && rolled > 0.001) {
            this.rollOverSnow(serverWorld);
            if (!this.noAvalanche && this.tickCount % 10 == 0 && rolled > 0.3 && moved.y < -0.02 && this.getSize() > SnowHooks.EVERYDAY_MAX_SIZE && SnowHooks.avalanche(serverWorld, this.position())) {
                this.noAvalanche = true;
            }
            if (this.tickCount % 2 == 0 && this.isOnSnow((Level)serverWorld)) {
                float s = this.getSize();
                serverWorld.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + 0.05, this.getZ(), 2 + (int)s, (double)s * 0.4, 0.02, (double)s * 0.4, 0.05);
            }
        }
        double d = this.size() >= 2.0f ? 0.03 : 0.15;
        if (rolled > d) {
            this.bowlOverEntities(serverWorld, moved, owner);
        }
        if (this.isSolid() && this.getSize() < 2.0f) {
            this.pushOutEntities(serverWorld, owner);
        }
        if (this.getSize() < 1.0f && this.tickStomp(serverWorld)) {
            return;
        }
        this.tickMelt(serverWorld);
    }

    private void rollPhysics(Level world, boolean pushed, boolean wasOnGround, Vec3 pre, Vec3 moved) {
        float size = this.getSize();
        Vec3 v = this.getDeltaMovement();
        double vx = v.x;
        double vy = v.y;
        double vz = v.z;
        if (this.horizontalCollision) {
            BigSnowballEntity other;
            boolean hitX = Math.abs(moved.x) < Math.abs(pre.x) - 1.0E-5;
            boolean hitZ = Math.abs(moved.z) < Math.abs(pre.z) - 1.0E-5;
            double impact = Math.sqrt((hitX ? pre.x * pre.x : 0.0) + (hitZ ? pre.z * pre.z : 0.0));
            BigSnowballEntity bigSnowballEntity = other = impact > 0.03 ? this.touchingBall(world) : null;
            if (other != null) {
                if (!world.isClientSide()) {
                    double m1 = size * size * size;
                    double m2 = other.getSize() * other.getSize() * other.getSize();
                    double give = 2.0 * m1 / (m1 + m2) * 0.8;
                    Vec3 ov = other.getDeltaMovement().add(hitX ? pre.x * give : 0.0, 0.0, hitZ ? pre.z * give : 0.0);
                    double os = ov.horizontalDistance();
                    if (os > 1.0) {
                        ov = new Vec3(ov.x / os * 1.0, ov.y, ov.z / os * 1.0);
                    }
                    other.setDeltaMovement(ov);
                    other.needsSync = true;
                    other.idleTicks = 0;
                    if (!pushed) {
                        double keep = (m1 - m2) / (m1 + m2) * 0.8;
                        if (hitX) {
                            vx = pre.x * keep;
                        }
                        if (hitZ) {
                            vz = pre.z * keep;
                        }
                    }
                    if (impact > 0.12) {
                        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_HIT, SoundSource.PLAYERS, (float)Math.min(1.5, 0.4 + impact * 2.0), 0.9f);
                    }
                }
            } else if (!pushed) {
                if (hitX) {
                    vx = -pre.x * 0.45;
                }
                if (hitZ) {
                    vz = -pre.z * 0.45;
                }
                if (impact > 0.3 && world instanceof ServerLevel) {
                    ServerLevel sw = (ServerLevel)world;
                    if (size > 0.5f) {
                        this.setSize(Math.max(0.5f, size * 0.96f));
                    }
                    sw.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + (double)(size / 2.0f), this.getZ(), (int)(8.0f + size * 10.0f), (double)size * 0.4, (double)size * 0.4, (double)size * 0.4, 0.15);
                    sw.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, (float)Math.min(2.0, 0.5 + impact), 0.8f);
                }
            }
        }
        if (this.onGround()) {
            if (!pushed) {
                double friction;
                double h = Math.sqrt(vx * vx + vz * vz);
                if (!wasOnGround && pre.y < -0.2) {
                    if (h > 0.02) {
                        double boosted = Math.min(1.0, h + -pre.y * 0.45);
                        vx *= boosted / h;
                        vz *= boosted / h;
                    }
                    if (size < 2.0f) {
                        vy = -pre.y * 0.3;
                    }
                } else if (wasOnGround && moved.y > 0.2) {
                    vx *= 0.75;
                    vz *= 0.75;
                }
                if ((vx *= (friction = Compat.clamp(0.91 + (double)size * 0.02, 0.91, 0.97))) * vx + (vz *= friction) * vz < 1.0E-5) {
                    vx = 0.0;
                    vz = 0.0;
                }
            }
        } else {
            vx *= 0.98;
            vy *= 0.98;
            vz *= 0.98;
        }
        this.setDeltaMovement(vx, vy, vz);
    }

    private @Nullable BigSnowballEntity touchingBall(Level world) {
        List list = world.getEntitiesOfClass(BigSnowballEntity.class, this.getBoundingBox().inflate(0.15), b -> b != this && b.isSolid());
        return list.isEmpty() ? null : (BigSnowballEntity)(list.getFirst());
    }

    private void pushOutEntities(ServerLevel world, @Nullable Player pusher) {
        Vec3 c = this.position();
        for (LivingEntity e2 : world.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().deflate(0.05), e -> e.isAlive() && e != pusher && !e.isSpectator() && !SnowFrost.isFrozen(e) && !SnowEngulf.isEngulfed(e))) {
            Vec3 away = new Vec3(e2.getX() - c.x, 0.0, e2.getZ() - c.z);
            away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
            e2.push(away.x * 0.08, 0.0, away.z * 0.08);
            Compat.syncVelocity((Entity)e2);
        }
    }

    private void tickRenderSize() {
        float size = this.getSize();
        if (this.renderSize < 0.0f) {
            this.renderSize = size;
            this.lastRenderSize = size;
            this.lastSeenSize = size;
            return;
        }
        if (size > this.lastSeenSize + 1.0E-4f) {
            this.clientGrowEffects(this.level(), this.lastSeenSize, size);
        }
        this.lastSeenSize = size;
        this.lastRenderSize = this.renderSize;
        this.renderSize += (size - this.renderSize) * 0.35f;
        if (Math.abs(size - this.renderSize) < 0.002f) {
            this.renderSize = size;
        }
    }

    private void clientTrail(Level world, Vec3 moved) {
        if (this.tickCount < 3) {
            return;
        }
        double speed = moved.length();
        if (speed < 0.01) {
            return;
        }
        float s = this.getSize();
        double r = (double)s / 2.0;
        double cx = this.getX();
        double cy = this.getY() + r;
        double cz = this.getZ();
        Vec3 dir = moved.scale(1.0 / speed);
        int dust = Math.min(70, 3 + (int)(s * s * 1.5f) + (int)(speed * 3.0));
        for (int i = 0; i < dust; ++i) {
            Vec3 u = this.trailPoint(dir);
            double t = this.random.nextDouble();
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, cx + u.x * r - moved.x * t, cy + u.y * r - moved.y * t, cz + u.z * r - moved.z * t, moved.x * 0.06 + u.x * 0.03 * (1.0 + (double)s * 0.3), moved.y * 0.06 + u.y * 0.03 * (1.0 + (double)s * 0.3), moved.z * 0.06 + u.z * 0.03 * (1.0 + (double)s * 0.3));
        }
        int bits = (int)(s * 1.5f) + (this.random.nextFloat() < 0.5f ? 1 : 0);
        for (int i = 0; i < bits; ++i) {
            Vec3 u = this.trailPoint(dir);
            BlockState bit = this.isPacked() && this.random.nextInt(3) == 0 ? Blocks.ICE.defaultBlockState() : Blocks.SNOW_BLOCK.defaultBlockState();
            world.addParticle((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, bit), cx + u.x * r, cy + u.y * r, cz + u.z * r, u.x * 0.1, -0.05, u.z * 0.1);
        }
        int crumbs = (int)(s * 0.8f) + (this.random.nextFloat() < 0.4f ? 1 : 0);
        for (int i = 0; i < crumbs; ++i) {
            Vec3 u = this.trailPoint(dir);
            world.addParticle(Compat.snowballCrumbs(), cx + u.x * r, cy + u.y * r, cz + u.z * r, 0.0, 0.0, 0.0);
        }
        if (s >= 1.0f) {
            int puffs = s >= 2.0f ? 1 + (int)(s / 2.0f) : this.tickCount % 2;
            for (int i = 0; i < puffs; ++i) {
                Vec3 u = this.trailPoint(dir);
                world.addParticle((ParticleOptions)(s >= 2.0f ? ParticleTypes.CLOUD : ParticleTypes.WHITE_SMOKE), cx + u.x * r * 0.8 - moved.x * 0.5, cy + u.y * r * 0.8 - moved.y * 0.5, cz + u.z * r * 0.8 - moved.z * 0.5, moved.x * 0.03, 0.01, moved.z * 0.03);
            }
        }
    }

    private void clientGrowEffects(Level world, float from, float to) {
        Vec3 u;
        int i;
        double r = (double)to / 2.0;
        double cx = this.getX();
        double cy = this.getY() + r;
        double cz = this.getZ();
        boolean milestone = (int)(to * 4.0f) > (int)(from * 4.0f);
        int flakes = Compat.clamp(1 + (int)((to - from) * 150.0f), 1, 30) + (milestone ? 8 + (int)(to * 6.0f) : 0);
        for (i = 0; i < flakes; ++i) {
            u = this.randomDirection();
            double push = milestone ? 0.08 : 0.03;
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, cx + u.x * r * 1.1, cy + u.y * r * 1.1, cz + u.z * r * 1.1, u.x * push, u.y * push + 0.01, u.z * push);
        }
        if (milestone) {
            for (i = 0; i < 4 + (int)(to * 3.0f); ++i) {
                u = this.randomDirection();
                world.addParticle(Compat.snowballCrumbs(), cx + u.x * r, cy + u.y * r, cz + u.z * r, 0.0, 0.0, 0.0);
            }
        }
    }

    private void clientFormEffects(Level world) {
        float s = this.getSize();
        for (int i = 0; i < 2; ++i) {
            double a = this.random.nextDouble() * Math.PI * 2.0;
            double d = 0.5 + (double)s * 0.5 + this.random.nextDouble() * 0.4;
            double cos = Math.cos(a);
            double sin = Math.sin(a);
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, this.getX() + cos * d, this.getY() + 0.05 + this.random.nextDouble() * 0.2, this.getZ() + sin * d, -cos * 0.07 - sin * 0.05, 0.03 + (double)s * 0.03, -sin * 0.07 + cos * 0.05);
        }
    }

    private void clientRollEffects(Level world, Vec3 moved) {
        double speed = moved.horizontalDistance();
        if (speed < 0.03 || !this.onGround()) {
            return;
        }
        float s = this.getSize();
        double r = (double)s / 2.0;
        boolean onSnow = this.isOnSnow(world);
        double dx = moved.x / speed;
        double dz = moved.z / speed;
        int chunks = onSnow ? 1 + (int)(s * 1.5f) + (int)(speed * 6.0) : (this.random.nextFloat() < 0.25f ? 1 : 0);
        BlockParticleOption snowBit = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        for (int i = 0; i < chunks; ++i) {
            double side = (this.random.nextDouble() - 0.5) * (double)s * 0.9;
            world.addParticle((ParticleOptions)snowBit, this.getX() - dx * r * 0.9 - dz * side, this.getY() + 0.05 + this.random.nextDouble() * (double)s * 0.25, this.getZ() - dz * r * 0.9 + dx * side, -dx * speed * 0.6, 0.12 + speed * 0.5, -dz * speed * 0.6);
        }
        if (!onSnow) {
            return;
        }
        int dust = 1 + (int)s;
        for (int i = 0; i < dust; ++i) {
            double side = this.random.nextBoolean() ? r : -r;
            double along = (this.random.nextDouble() - 0.5) * (double)s;
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, this.getX() + dx * along - dz * side, this.getY() + 0.1, this.getZ() + dz * along + dx * side, -dz * Math.signum(side) * 0.04, 0.03, dx * Math.signum(side) * 0.04);
        }
    }

    private Vec3 randomDirection() {
        Vec3 u = new Vec3(this.random.nextGaussian(), this.random.nextGaussian(), this.random.nextGaussian());
        double len = u.length();
        return len < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : u.scale(1.0 / len);
    }

    private Vec3 trailPoint(Vec3 dir) {
        Vec3 u = new Vec3(this.random.nextGaussian(), this.random.nextGaussian(), this.random.nextGaussian());
        double len = u.length();
        if (len < 1.0E-4) {
            return dir.scale(-1.0);
        }
        return (u = u.scale(1.0 / len)).dot(dir) > 0.2 ? u.scale(-1.0) : u;
    }

    private void tickThrown(ServerLevel world, @Nullable Player thrower, Vec3 from) {
        List touching;
        LivingEntity direct;
        BigSnowballEntity other;
        Entity entity;
        ++this.thrownTicks;
        Vec3 to = this.position();
        Vec3 offset = new Vec3(0.0, (double)(this.getSize() / 2.0f), 0.0);
        AABB sweep = this.getBoundingBox().expandTowards(from.subtract(to)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult((Level)world, (Entity)this, (Vec3)from.add(offset), (Vec3)to.add(offset), (AABB)sweep, e -> {
            if (!(e instanceof LivingEntity)) return false;
            LivingEntity l = (LivingEntity)e;
            if (!e.isAlive()) return false;
            if (e.isSpectator()) return false;
            if (e == thrower) {
                if (this.thrownTicks <= 10) return false;
            }
            if (this.isBotSide((Entity)e)) return false;
            if (SnowEngulf.isEngulfed(l)) return false;
            return true;
        }, (float)(this.getSize() / 2.0f + 0.3f));
        EntityHitResult ballHit = ProjectileUtil.getEntityHitResult((Level)world, (Entity)this, (Vec3)from.add(offset), (Vec3)to.add(offset), (AABB)sweep, e -> {
            BigSnowballEntity b;
            return !(!(e instanceof BigSnowballEntity) || (b = (BigSnowballEntity)(e)) == this || b.isRemoved() || b.isClashing() || b.isStacked() || b.getState() != 3 && b.getState() != 0 || b.getState() == 3 && this.sameThrower(b));
        }, (float)(this.getSize() / 2.0f + 0.2f));
        if (ballHit != null && (entity = ballHit.getEntity()) instanceof BigSnowballEntity && this.collideWith(world, other = (BigSnowballEntity)entity, ballHit.getLocation())) {
            return;
        }
        if (this.getSize() >= 1.0f && SnowHooks.clashes(this.thrower()) && SnowClash.ballMeets(world, this, from.add(offset), to.add(offset))) {
            return;
        }
        if (this.feedCarriedBall(world, thrower, from.add(offset), to.add(offset))) {
            return;
        }
        LivingEntity livingEntity = direct = hit != null ? (LivingEntity)hit.getEntity() : null;
        if (direct == null && !(touching = world.getEntities((Entity)this, this.getBoundingBox().inflate(0.15), e -> {
            if (!(e instanceof LivingEntity)) return false;
            LivingEntity l = (LivingEntity)e;
            if (!e.isAlive()) return false;
            if (e == thrower) {
                if (this.thrownTicks <= 10) return false;
            }
            if (this.isBotSide((Entity)e)) return false;
            if (SnowEngulf.isEngulfed(l)) return false;
            return true;
        })).isEmpty()) {
            direct = (LivingEntity)touching.getFirst();
        }
        boolean rolls = this.gentle && this.getSize() > SnowHooks.EVERYDAY_MAX_SIZE && this.thrownTicks <= 200;
        if (rolls && (direct != null ? SnowEngulf.tryEngulf(world, direct, this) : this.onGround() && !this.horizontalCollision)) {
            // a soft giant doesn't burst: it takes them in, or lands, and rolls on
            this.land(world);
            return;
        }
        if (direct != null) {
            this.setPos(hit != null ? hit.getLocation().subtract(offset) : to);
            this.explode(world, thrower, direct);
        } else if (this.onGround() || this.horizontalCollision || this.thrownTicks > 200) {
            this.explode(world, thrower, null);
        }
    }

    private float power() {
        return this.getSize() * (float)Math.cbrt(this.getAmmo());
    }

    public static float fedGain(float size, float eatenSize) {
        return eatenSize * 0.2f / (float)Math.sqrt(Math.max(1.0f, size));
    }

    public void grow(ServerLevel world, float eatenSize) {
        this.setSize(this.getSize() + BigSnowballEntity.fedGain(this.getSize(), eatenSize));
        float s = this.getSize();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + (double)(s / 2.0f), this.getZ(), (int)(10.0f + s * 8.0f), (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.15);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + (double)(s / 2.0f), this.getZ(), (int)(6.0f + s * 4.0f), (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.05);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 1.2f - Math.min(0.6f, s * 0.1f));
    }

    private static void pop(ServerLevel world, Vec3 at, float size) {
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, (int)(15.0f + size * 20.0f), (double)size * 0.4 + 0.1, (double)size * 0.4 + 0.1, (double)size * 0.4 + 0.1, 0.2);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 10, 0.3, 0.3, 0.3, 0.08);
        world.sendParticles((ParticleOptions)ParticleTypes.POOF, at.x, at.y, at.z, 3, 0.1, 0.1, 0.1, 0.02);
        world.playSound(null, at.x, at.y, at.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 1.4f);
    }

    private boolean collideWith(ServerLevel world, BigSnowballEntity other, Vec3 at) {
        boolean bothBigThrown;
        float mine = this.power();
        float theirs = other.power();
        if (other.isPile() && other.getState() == 0 && this.getSize() < 1.0f) {
            other.setAmmo(other.getAmmo() + 1);
            BigSnowballEntity.pop(world, at, 0.2f);
            this.discard();
            return true;
        }
        if (other.getState() == 0 && theirs <= mine * 1.25f) {
            return false;
        }
        if (theirs > mine * 1.25f) {
            other.grow(world, this.getSize());
            this.discard();
            return true;
        }
        if (mine > theirs * 1.25f) {
            this.grow(world, theirs);
            other.discard();
            return false;
        }
        boolean bl = bothBigThrown = this.getState() == 3 && other.getState() == 3 && this.getSize() >= 1.0f && other.getSize() >= 1.0f;
        // only Cryo's balls lock in the air (Andy's split); anyone else's burst into each other
        boolean clash = bothBigThrown && (SnowHooks.clashes(this.thrower()) || SnowHooks.clashes(other.thrower()));
        if (clash && SnowClash.mode() == SnowClash.Mode.PHASE) {
            return false;
        }
        if (clash && SnowClash.tryStart(world, this, other)) {
            return true;
        }
        BigSnowballEntity.pop(world, at, Math.max(mine, theirs));
        other.discard();
        this.discard();
        return true;
    }

    private boolean feedCarriedBall(ServerLevel world, @Nullable Player thrower, Vec3 from, Vec3 to) {
        for (Player carrier : world.getEntitiesOfClass(Player.class, new AABB(from, to).inflate(6.0), p -> p != thrower && SnowballChunkItem.isTwoHanded(p.getMainHandItem()))) {
            ItemStack held = carrier.getMainHandItem();
            float s = SnowballChunkItem.getSize(held);
            double yaw = Math.toRadians(carrier.getVisualRotationYInDegrees());
            Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw)).scale(0.5);
            Vec3 center = carrier.position().add(0.0, 1.85 + (double)(s / 2.0f), 0.0).add(forward);
            AABB ballBox = new AABB(center, center).inflate((double)(s / 2.0f + this.getSize() / 2.0f));
            if (!ballBox.contains(from) && !ballBox.clip(from, to).isPresent()) continue;
            SnowballChunkItem.setSize(held, Math.min(SnowHooks.maxSize(carrier), s + BigSnowballEntity.fedGain(s, this.getSize())));
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), center.x, center.y, center.z, 20, (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.15);
            world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, center.x, center.y, center.z, 10, (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.05);
            world.playSound(null, center.x, center.y, center.z, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 1.0f);
            this.discard();
            return true;
        }
        return false;
    }

    /**
     * A packed ball smashes glass, panes and thin ice in its way (Andy's pick: never tunnels or chips anything else).
     */
    private void smashBlocksAhead(ServerLevel world) {
        if (!this.isPacked()) {
            return;
        }
        AABB next = this.getBoundingBox().expandTowards(this.getDeltaMovement());
        int x0 = Mth.floor(next.minX);
        int x1 = Mth.floor(next.maxX);
        int y0 = Mth.floor(next.minY);
        int y1 = Mth.floor(next.maxY);
        int z0 = Mth.floor(next.minZ);
        int z1 = Mth.floor(next.maxZ);
        if ((x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 4000) {
            return;
        }
        for (int x = x0; x <= x1; ++x) {
            for (int y = y0; y <= y1; ++y) {
                for (int z = z0; z <= z1; ++z) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir() || state.getCollisionShape(world, pos).isEmpty()) continue;
                    BlockSmash.smashGlass(world, pos, this);
                }
            }
        }
    }

    private void explode(ServerLevel world, @Nullable Player thrower, @Nullable LivingEntity hitEntity) {
        float size = this.getSize();
        Vec3 center = this.position().add(0.0, (double)(size / 2.0f), 0.0);
        double radius = 0.75 + (double)size;
        boolean big = size >= 1.0f;
        float maxDamage = !big ? (this.isPacked() ? SnowBlow.PACKED_STING : SnowBlow.STING)
            : this.blow > 0.0f ? this.blow : (4.0f + size * 8.0f) * (0.5f + 0.5f * this.charge) * this.damageMultiplier * (this.isPacked() ? 1.5f : 1.0f);
        // it takes a hard one, and a big one, to freeze anyone solid at a blow
        boolean freezes = this.isPacked() && size >= FREEZES_FROM;
        float coat = freezes ? size : Math.min(size, SOFT_COAT);
        double wide = size >= 2.0f ? Math.min(7.0, 1.5 + (double)size * 0.5) : 1.0;
        List<LivingEntity> inside = SnowEngulf.burst(world, this, this.damageSources().thrown((Entity)this, (Entity)thrower), this.gentle ? 0.0f : maxDamage * 1.5f + 6.0f);
        LivingEntity directTarget = hitEntity;
        List<Entity> nearby = world.getEntities((Entity)this, this.getBoundingBox().inflate(radius), e -> e instanceof LivingEntity && e.isAlive() && (e != thrower || e == hitEntity) && !inside.contains(e));
        for (Entity e2 : nearby) {
            boolean face;
            boolean direct;
            LivingEntity living = (LivingEntity)e2;
            double dist = Math.max(0.0, living.position().distanceTo(center) - (double)(size / 2.0f));
            double falloff = Compat.clamp(1.0 - dist / radius, 0.25, 1.0);
            boolean bl = direct = living == hitEntity || hitEntity == null && dist <= 0.6;
            if (direct && !big) {
                Compat.clearHurtCooldown(living);
            }
            if (this.blow > 0.0f && SnowHooks.spares(thrower, living)) {
                continue;
            }
            DamageSource source = this.damageSources().thrown((Entity)this, (Entity)thrower);
            float damage = (float)((double)maxDamage * falloff);
            if (!big && (this.tossed || SnowHooks.play(this.thrower(), living))) {
                // townsfolk take a snowball as play, or grumble: no blow lands
                if (direct) {
                    SnowFrost.hit(world, living, size, this.tossed && Math.abs(center.y - living.getEyeY()) < 0.35 + (double)(size / 2.0f), this.thrower());
                }
                continue;
            }
            boolean fun = this.gentle || SnowHooks.playing(this.thrower(), living);
            if (!fun) {
                SnowBlow.hurt(world, living, source, damage);
            }
            if (direct && big) {
                SnowBlow.floor(living, this.getDeltaMovement(), size);
            }
            Vec3 away = living.position().subtract(center);
            if (away.horizontalDistanceSqr() > 1.0E-4) {
                Compat.knockback(living, (0.4 + (double)size * 0.6) * falloff, -away.x, -away.z, source, damage);
            }
            if (big && this.isPacked()) {
                SnowHooks.struck(living, thrower, size, direct);
            }
            boolean bl2 = face = Math.abs(center.y - living.getEyeY()) < 0.35 + (double)(size / 2.0f);
            if (direct) {
                SnowFrost.hit(world, living, coat, face, this.thrower());
                continue;
            }
            if (!big || !(dist <= (double)(size / 2.0f) + wide)) continue;
            SnowFrost.hit(world, living, coat, false, this.thrower());
        }
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        float burst = big ? 1.0f : 0.35f;
        double speed = big ? 0.25 : 0.1;
        world.sendParticles((ParticleOptions)snow, center.x, center.y, center.z, (int)((25.0f + 60.0f * size) * burst), (double)size * 0.6, (double)size * 0.6, (double)size * 0.6, speed);
        world.sendParticles(Compat.snowballCrumbs(), center.x, center.y, center.z, (int)((10.0f + 25.0f * size) * burst), (double)(size / 2.0f), (double)(size / 2.0f), (double)(size / 2.0f), speed * 0.8);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, center.x, center.y, center.z, (int)((10.0f + 30.0f * size) * burst), (double)size, (double)(size / 2.0f), (double)size, 0.08 * (double)burst);
        if (size >= 1.5f) {
            world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, center.x, center.y, center.z, (int)(size * 8.0f), (double)(size / 2.0f), 0.2, (double)(size / 2.0f), 0.05);
        }
        world.playSound(null, center.x, center.y, center.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.0f + size * 0.3f, 1.1f - size * 0.2f);
        world.playSound(null, center.x, center.y, center.z, ModSounds.SNOW_CRUNCH, SoundSource.PLAYERS, size < 1.0f ? 0.35f + size * 0.3f : Math.min(2.0f, 0.8f + size * 0.3f), Compat.clamp(1.2f - size * 0.1f, 0.55f, 1.2f));
        if (size >= 1.0f) {
            world.playSound(null, center.x, center.y, center.z, BlockSounds.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.0f + size * 0.3f, 0.6f);
        }
        SnowFrost.impactAt(world, center, big ? 3 : 1, directTarget);
        if (size >= 2.0f) {
            double buryRadius = wide;
            for (Entity e3 : !freezes ? List.<Entity>of() : world.getEntities((Entity)this, this.getBoundingBox().inflate(buryRadius), e -> e instanceof LivingEntity && e.isAlive() && e != thrower && !this.isBotSide((Entity)e) && !inside.contains(e) && !(this.blow > 0.0f && SnowHooks.spares(thrower, l(e))))) {
                if (!(e3.position().distanceTo(this.position().add(0.0, (double)(size / 2.0f), 0.0)) <= buryRadius + (double)(size / 2.0f))) continue;
                SnowFrost.bury(world, (LivingEntity)e3, size, this.thrower());
            }
            world.playSound(null, center.x, center.y, center.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 2.0f, 0.4f);
            world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, center.x, this.getY() + 0.2, center.z, (int)(20.0f + size * 10.0f), buryRadius / 2.0, 0.2, buryRadius / 2.0, 0.08);
        }
        if (size > SnowHooks.EVERYDAY_MAX_SIZE) {
            SnowHooks.avalanche(world, this.position());
        }
        SnowPlacer.impact(world, this.position(), size);
        SnowPlacer.crater(world, this.position(), size);
        BigSnowballEntity.shakeNearby(world, center, size);
        if (this.tossed && this.thrower() != null) {
            SnowHooks.tossLanded(this.thrower(), directTarget);
        }
        this.discard();
    }

    private static void shakeNearby(ServerLevel world, Vec3 at, float size) {
        if (size < 2.0f) {
            return;
        }
        double range = 6.0 + (double)size * 4.0;
        for (ServerPlayer p : world.players()) {
            double d = p.position().distanceTo(at);
            if (d > range) continue;
            float near = (float)(1.0 - d / range);
            float degrees = Math.min(8.0f, (1.0f + size * 0.6f) * near);
            int millis = (int)((250.0f + size * 90.0f) * (0.4f + 0.6f * near));
            Platform.send(p, new SnowNetworking.ShakeS2C(degrees, millis));
        }
    }

    private static LivingEntity l(Entity entity) {
        return (LivingEntity)entity;
    }

    /** Kept over its owner's head, ahead of the crown a little, as two hands hold it up. */
    private void tickHeld(Level world, @Nullable Player owner) {
        java.util.Map<Integer, BigSnowballEntity> held = world.isClientSide() ? HELD_CLIENT : HELD;
        this.setDeltaMovement(Vec3.ZERO);
        this.lastRollRot.set((Quaternionfc)this.rollRot);
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.level() != world) {
            if (!world.isClientSide()) {
                this.letGo();
            }
            return;
        }
        held.put(owner.getId(), this);
        this.setPos(BigSnowballEntity.over(owner));
        this.fallDistance = 0.0;
        if (!world.isClientSide() && this.tickCount % 10 == 0) {
            int amp = SnowballChunkItem.slownessFor(this.getSize());
            if (amp >= 0) {
                owner.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, amp, false, false, true));
            }
        }
    }

    /** Where the foot of a ball held up by {@code owner} is. */
    private static Vec3 over(Player owner) {
        double yaw = Math.toRadians(owner.yBodyRot);
        return owner.position().add(-Math.sin(yaw) * 0.35, (double)owner.getBbHeight() + 0.1, Math.cos(yaw) * 0.35);
    }

    /** The ball {@code owner} holds up over their head now (either side), if any. */
    public static @Nullable BigSnowballEntity heldBy(Player owner) {
        java.util.Map<Integer, BigSnowballEntity> held = owner.level().isClientSide() ? HELD_CLIENT : HELD;
        BigSnowballEntity ball = held.get(owner.getId());
        if (ball == null) {
            return null;
        }
        if (ball.isRemoved() || ball.getState() != STATE_HELD || ball.level() != owner.level() || !ball.isOwnedBy(owner)) {
            held.remove(owner.getId(), ball);
            return null;
        }
        return ball;
    }

    /** A new ball, made of cold, held up over {@code owner}'s head. */
    public static BigSnowballEntity raise(ServerLevel world, Player owner, float size, boolean packed) {
        Vec3 at = BigSnowballEntity.over(owner);
        BigSnowballEntity ball = new BigSnowballEntity(world, at.x, at.y, at.z);
        ball.conjured = true;
        ball.setOwner(owner);
        ball.raiseSizeCap(Math.max(size, SnowHooks.maxSize(owner)));
        ball.setSize(size);
        ball.setPacked(packed);
        ball.setState(STATE_HELD);
        world.addFreshEntity(ball);
        HELD.put(owner.getId(), ball);
        return ball;
    }

    /** This ball, lying loose, is heaved up over {@code owner}'s head, with whoever is rolled up in it. */
    public boolean lift(Player owner) {
        if (this.getState() != STATE_FREE || this.isStacked() || this.isPile() || this.isRemoved()) {
            return false;
        }
        this.setOwner(owner);
        this.setState(STATE_HELD);
        this.setPos(BigSnowballEntity.over(owner));
        HELD.put(owner.getId(), this);
        return true;
    }

    /** A held ball grows by {@code by}, to {@code most} across, if there's room over its owner. True if it did. */
    public boolean swell(float by, float most) {
        float was = this.getSize();
        float now = Math.min(most, was + by);
        if (now <= was || !this.level().noCollision(this, AABB.ofSize(this.position().add(0.0, now * 0.5 + 0.05, 0.0), now, now, now).deflate(0.05))) {
            return false;
        }
        this.setSize(now);
        return this.getSize() > was;
    }

    /** A held ball is put down in front of its owner; {@code owner} null or gone, it drops where it is. */
    public void letGo() {
        Player owner = this.getOwner();
        HELD.values().remove(this);
        this.setState(STATE_FREE);
        this.maker = owner;
        this.setOwner(null);
        if (owner != null && owner.isAlive()) {
            Vec3 look = owner.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0.0, look.z);
            flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
            Vec3 at = owner.position().add(flat.scale(0.6 + this.getSize() * 0.6)).add(0.0, 0.1, 0.0);
            if (this.level().noCollision(this, this.getDimensions(this.getPose()).makeBoundingBox(at))) {
                this.setPos(at);
            }
        }
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    /**
     * A held ball leaves its owner's hands along their look. {@code hard}: it hurts at most {@code damage}; else it's soft
     * and never hurts. {@code speed} over 1 throws harder than one pair of arms would.
     */
    public void hurl(ServerLevel world, Player owner, boolean hard, float damage, double speed) {
        HELD.remove(owner.getId(), this);
        this.setPos(BigSnowballEntity.over(owner));
        float size = this.getSize();
        int helpers = TeamThrow.consumeHelpers(world, owner) + SnowHooks.helpers(owner);
        this.setState(STATE_THROWN);
        this.maker = owner;
        this.setPacked(hard);
        this.gentle = !hard;
        this.blow = hard ? damage : 0.0f;
        this.charge = 1.0f;
        this.thrownTicks = 0;
        Vec3 look = owner.getLookAngle();
        double fast = speed * 2.0 / (1.0 + (size - 0.5) * 0.4) * (1.0 + 0.3 * Math.min(3, helpers));
        this.setDeltaMovement(look.scale(fast).add(owner.getDeltaMovement().multiply(1.0, 0.0, 1.0)).add(0.0, 0.08, 0.0));
        this.needsSync = true;
        BigSnowballEntity.throwSound(world, owner.getX(), owner.getEyeY(), owner.getZ(), size, 1.0f);
    }

    /** A soft giant that came down, or took someone in: it rolls on with the way it had. */
    private void land(ServerLevel world) {
        float size = this.getSize();
        this.setState(STATE_FREE);
        this.setOwner(null);
        this.idleTicks = 0;
        Vec3 v = this.getDeltaMovement();
        this.setDeltaMovement(v.x * 0.8, 0.0, v.z * 0.8);
        this.needsSync = true;
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + 0.1, this.getZ(), (int)(12.0f + size * 10.0f), size * 0.5, 0.1, size * 0.5, 0.15);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.0f + size * 0.2f, 0.5f);
        BigSnowballEntity.shakeNearby(world, this.position(), size * 0.6f);
    }

    /** {@code skater} (Cryo's Ice Slide) drives this ball on ahead of them, {@code way} being how they moved this tick. */
    public void skate(Player skater, Vec3 way) {
        this.setOwner(skater);
        this.maker = skater;
        this.raiseSizeCap(SnowHooks.maxSize(skater));
        this.skateAge = this.tickCount;
        this.lastPushAge = this.tickCount;
        this.skating = new Vec3(way.x, 0.0, way.z);
        this.idleTicks = 0;
    }

    private void followSkater(Player skater) {
        double speed = this.skating.horizontalDistance();
        if (speed < 0.02) {
            return;
        }
        Vec3 ahead = skater.position().add(this.skating.scale((1.0 + this.getSize() * 0.55) / speed));
        Vec3 push = new Vec3(ahead.x - this.getX(), 0.0, ahead.z - this.getZ()).scale(0.35).add(this.skating);
        double fast = push.horizontalDistance(), most = speed + 0.35;
        if (fast > most) {
            push = push.scale(most / fast);
        }
        this.setDeltaMovement(push.x, this.getDeltaMovement().y, push.z);
        this.needsSync = true;
    }

    /** Whoever threw this ball or drove it on last, even once it rolls by itself. */
    public @Nullable LivingEntity maker() {
        LivingEntity now = this.thrower();
        return now != null ? now : this.maker;
    }

    private void followPusher(Player pusher) {
        float size = this.getSize();
        Vec3 look = pusher.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            return;
        }
        flat = flat.normalize();
        Vec3 target = pusher.position().add(flat.scale(0.6 + (double)size * 0.55));
        Vec3 to = target.subtract(this.position());
        double maxSpeed = 0.45 / Math.sqrt(Math.max(1.0, (double)size / 0.5));
        Vec3 push = new Vec3(to.x, 0.0, to.z).scale(0.5);
        if (push.horizontalDistance() > maxSpeed) {
            push = push.normalize().scale(maxSpeed);
        }
        double response = Compat.clamp(0.45 / Math.sqrt(Math.max(1.0, (double)size / 0.5)), 0.1, 0.45);
        Vec3 v = this.getDeltaMovement();
        this.setDeltaMovement(v.x + (push.x - v.x) * response, v.y, v.z + (push.z - v.z) * response);
    }

    private void rollOverSnow(ServerLevel world) {
        float size = this.getSize();
        double r = Math.max(0.45, (double)size * 0.5);
        int bite = BigSnowballEntity.layersPerPass(size);
        int baseY = Mth.floor((double)(this.getY() + 0.01));
        int centerX = Mth.floor((double)this.getX());
        int centerZ = Mth.floor((double)this.getZ());
        HashSet<Long> now = new HashSet<Long>();
        int eaten = 0;
        for (int x = Mth.floor((double)(this.getX() - r)); x <= Mth.floor((double)(this.getX() + r)); ++x) {
            for (int z = Mth.floor((double)(this.getZ() - r)); z <= Mth.floor((double)(this.getZ() + r)); ++z) {
                double dz;
                double dx = (double)x + 0.5 - this.getX();
                if (dx * dx + (dz = (double)z + 0.5 - this.getZ()) * dz > r * r && (x != centerX || z != centerZ)) continue;
                long key = BlockPos.asLong((int)x, (int)0, (int)z);
                now.add(key);
                if (this.underBall.contains(key)) continue;
                eaten += BigSnowballEntity.eatColumn(world, x, baseY, z, bite);
            }
        }
        this.underBall.clear();
        this.underBall.addAll(now);
        if (eaten <= 0) {
            return;
        }
        float big = Math.max(1.0f, size);
        if (size < 10.0f) {
            this.setSize(Math.min(10.0f, size + Math.min(0.06f, (float)eaten * 0.07f / big)));
        }
        float s = this.getSize();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + (double)s * 0.2, this.getZ(), Math.min(30, 3 + eaten * 2), (double)s * 0.5, (double)s * 0.2, (double)s * 0.5, 0.08);
        if (this.tickCount % 3 == 0) {
            world.playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.SNOW_CRUNCH, SoundSource.BLOCKS, Math.min(1.5f, 0.5f + s * 0.2f), Compat.clamp(1.15f - s * 0.08f, 0.6f, 1.15f) + this.random.nextFloat() * 0.15f);
        }
    }

    public static int layersPerPass(float size) {
        return Compat.clamp(1 + Mth.floor((float)(size * 0.75f)), 1, 8);
    }

    private static int eatColumn(ServerLevel world, int x, int baseY, int z, int bite) {
        for (int y = baseY; y >= baseY - 1; --y) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = world.getBlockState(pos);
            if (state.is(Blocks.SNOW)) {
                if (SnowFrost.isTrapBlock(world, pos)) {
                    return 0;
                }
                int layers = (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
                int take = Math.min(layers, bite);
                if (take < layers) {
                    world.setBlockAndUpdate(pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers - take)));
                    BigSnowballEntity.puffEaten(world, pos, take);
                    return take;
                }
                BlockState track = ModBlocks.SNOW_TRACK.at(pos);
                BlockPos under = pos.below();
                if (world.getBlockState(under).isFaceSturdy((BlockGetter)world, under, Direction.UP)) {
                    world.setBlockAndUpdate(pos, track);
                } else {
                    world.removeBlock(pos, false);
                }
                BigSnowballEntity.puffEaten(world, pos, take);
                return take;
            }
            if (ModBlocks.isPressedSnow(state)) {
                world.removeBlock(pos, false);
                world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), (double)x + 0.5, (double)y + 0.05, (double)z + 0.5, 2, 0.3, 0.02, 0.3, 0.03);
                return 0;
            }
            if (state.is(Blocks.SNOW_BLOCK) && y < baseY) {
                if (SnowFrost.isTrapBlock(world, pos)) {
                    return 0;
                }
                int take = Math.min(8, bite);
                if (take >= 8) {
                    BlockPos under = pos.below();
                    world.setBlockAndUpdate(pos, world.getBlockState(under).isFaceSturdy((BlockGetter)world, under, Direction.UP) ? ModBlocks.SNOW_TRACK.at(pos) : Blocks.AIR.defaultBlockState());
                } else {
                    world.setBlockAndUpdate(pos, (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(8 - take)));
                }
                BigSnowballEntity.puffEaten(world, pos.above(), take);
                return take;
            }
            if (state.isAir() || state.canBeReplaced()) continue;
            return 0;
        }
        return 0;
    }

    private static void puffEaten(ServerLevel world, BlockPos pos, int layers) {
        double x = (double)pos.getX() + 0.5;
        double y = (double)pos.getY() + 0.1;
        double z = (double)pos.getZ() + 0.5;
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), x, y, z, 3 + layers, 0.3, 0.05 + (double)layers * 0.02, 0.3, 0.06);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, x, y + 0.1, z, 1 + layers / 2, 0.3, 0.1, 0.3, 0.02);
    }

    private void bowlOverEntities(ServerLevel world, Vec3 moved, @Nullable Player pusher) {
        float size = this.getSize();
        Vec3 dir = moved.normalize();
        for (Entity e2 : world.getEntities((Entity)this, this.getBoundingBox().inflate(0.1), e -> e instanceof LivingEntity && e.isAlive() && e != pusher && e != this.maker && !SnowEngulf.isEngulfed((LivingEntity)e))) {
            LivingEntity living = (LivingEntity)e2;
            if (SnowEngulf.tryEngulf(world, living, this)) continue;
            Compat.knockback(living, 0.4 + (double)size * 0.4, -dir.x, -dir.z, this.damageSources().thrown((Entity)this, (Entity)pusher), 1.0f + size * 2.0f);
            if (size < SnowBlow.FLOORS_FROM) continue;
            if (!this.gentle && !SnowHooks.playing(pusher, living)) {
                SnowBlow.hurt(world, living, this.damageSources().thrown(this, pusher), 1.0f + size * 2.0f);
            }
            SnowBlow.floor(living, dir, size);
        }
    }

    private boolean tickStomp(ServerLevel world) {
        AABB top = this.getBoundingBox().inflate(0.1, 0.0, 0.1).expandTowards(0.0, 0.6, 0.0);
        List stompers = world.getEntitiesOfClass(LivingEntity.class, top, e -> e.isAlive() && !e.isSpectator() && e.fallDistance > 0.4 && e.getY() >= this.getY() + (double)this.getSize() * 0.4);
        if (stompers.isEmpty()) {
            return false;
        }
        float s = this.getSize();
        double cx = this.getX();
        double cy = this.getY() + 0.1;
        double cz = this.getZ();
        int balls = this.getAmmo();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), cx, cy, cz, 10 + balls * 4, (double)s * 0.4 + 0.1, 0.05, (double)s * 0.4 + 0.1, 0.12);
        world.sendParticles(Compat.snowballCrumbs(), cx, cy + 0.1, cz, 4 + balls, (double)s * 0.3, 0.05, (double)s * 0.3, 0.15);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, cx, cy + 0.1, cz, 6, (double)s * 0.4, 0.05, (double)s * 0.4, 0.03);
        world.playSound(null, cx, cy, cz, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 1.3f);
        world.playSound(null, cx, cy, cz, BlockSounds.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8f, 0.8f);
        this.discard();
        return true;
    }

    private void tickMelt(ServerLevel world) {
        if (this.tickCount % 20 != 0) {
            return;
        }
        BlockPos at = BlockPos.containing((double)this.getX(), (double)(this.getY() + (double)(this.getSize() / 2.0f)), (double)this.getZ());
        float rate = 0.005f;
        if (world.isDarkOutside()) {
            rate *= 0.35f;
        }
        if (DeepSnow.isStormAt((Level)world, at)) {
            rate *= 0.12f;
        } else if (world.isRaining() && ((Biome)world.getBiome(at).value()).getPrecipitationAt(at, world.getSeaLevel()) == Biome.Precipitation.SNOW) {
            rate *= 0.5f;
        }
        if (world.getBrightness(LightLayer.BLOCK, at) >= 11) {
            rate *= 3.0f;
        }
        if (this.conjured) {
            rate *= CONJURED_MELTS;
        }
        float size = this.getSize() - rate;
        double cx = this.getX();
        double cz = this.getZ();
        double r = this.getSize() / 2.0f;
        if (this.random.nextFloat() < 0.6f) {
            world.sendParticles((ParticleOptions)ParticleTypes.FALLING_WATER, cx + (this.random.nextDouble() - 0.5) * r * 1.6, this.getY() + 0.05, cz + (this.random.nextDouble() - 0.5) * r * 1.6, 1 + (int)r, r * 0.4, 0.0, r * 0.4, 0.0);
        }
        if (size > 0.25f) {
            this.setSize(size);
            return;
        }
        world.sendParticles((ParticleOptions)ParticleTypes.SPLASH, cx, this.getY() + 0.1, cz, 8, 0.15, 0.05, 0.15, 0.05);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, cx, this.getY() + 0.15, cz, 4, 0.1, 0.05, 0.1, 0.01);
        world.playSound(null, cx, this.getY(), cz, BlockSounds.POWDER_SNOW_STEP, SoundSource.BLOCKS, 0.4f, 1.4f);
        this.discard();
    }

    /** A ball of a standing snowman melts a little at a time where snow would (no snow lies there, or a strong light is by it), and what's on it settles. */
    private void meltStanding(ServerLevel world) {
        BlockPos at = BlockPos.containing(this.getX(), this.getY() + (double)(this.getSize() / 2.0f), this.getZ());
        if (this.tickCount % 20 != 0 || SnowHooks.snowLies(world, at) && world.getBrightness(LightLayer.BLOCK, at) < 12) {
            return;
        }
        float size = this.getSize() - MELT_PER_SECOND * STANDING_MELTS;
        double r = this.getSize() / 2.0f;
        if (this.random.nextFloat() < 0.3f) {
            world.sendParticles((ParticleOptions)ParticleTypes.FALLING_WATER, this.getX() + (this.random.nextDouble() - 0.5) * r * 1.6, this.getY() + 0.05, this.getZ() + (this.random.nextDouble() - 0.5) * r * 1.6, 1, r * 0.4, 0.0, r * 0.4, 0.0);
        }
        if (size > SnowmanBuilder.MIN_SCRAPED) {
            SnowmanBuilder.resize(world, this, size);
        } else {
            this.unstack();
            this.discard();
        }
    }

    private void applyPowderSnowInside(Level world, @Nullable Player pusher) {
        float size = this.getSize();
        if (size < 0.75f) {
            return;
        }
        BlockState powder = Blocks.POWDER_SNOW.defaultBlockState();
        boolean soft = size >= 2.0f;
        AABB inside = soft ? this.getBoundingBox().deflate(0.15) : this.getBoundingBox();
        for (LivingEntity living : world.getEntitiesOfClass(LivingEntity.class, inside, e -> e.isAlive() && e != pusher && !e.isSpectator())) {
            living.makeStuckInBlock(powder, soft ? new Vec3(0.35, 1.0, 0.35) : new Vec3(0.9, 1.5, 0.9));
            living.setIsInPowderSnow(true);
            if (!world.isClientSide()) {
                if (living.canFreeze()) {
                    SnowFrost.chill(living, living.getTicksFrozen() + 3);
                }
                if (!living.isOnFire()) continue;
                living.extinguishFire();
                continue;
            }
            if (this.random.nextInt(3) != 0) continue;
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, living.getX(), living.getEyeY(), living.getZ(), ((double)this.random.nextFloat() - 0.5) * 0.1, 0.05, ((double)this.random.nextFloat() - 0.5) * 0.1);
        }
    }

    private boolean isOnSnow(Level world) {
        BlockPos pos = this.blockPosition();
        BlockState here = world.getBlockState(pos);
        BlockState below = world.getBlockState(pos.below());
        return here.is(Blocks.SNOW) || ModBlocks.isPressedSnow(here) || below.is(Blocks.SNOW_BLOCK) || below.is(Blocks.POWDER_SNOW) || below.is(Blocks.SNOW);
    }

    private void updateRollVisual(Vec3 moved, double rolled) {
        this.lastRollRot.set((Quaternionfc)this.rollRot);
        if (rolled > 0.001) {
            float size = Math.max(0.1f, this.getSize());
            boolean flying = this.getState() == 3 || !this.onGround();
            float angle = Math.min(flying ? 0.07f : 0.35f, (float)(rolled / (double)(size / 2.0f)));
            float ax = (float)(moved.z / rolled);
            float az = (float)(-moved.x / rolled);
            this.rollRot.premul((Quaternionfc)new Quaternionf().rotationAxis(angle, ax, 0.0f, az)).normalize();
        }
    }

    public InteractionResult interact(Player player, InteractionHand hand, Vec3 hitPos) {
        InteractionResult building = this.buildClick(player, hitPos, hand);
        return building != InteractionResult.PASS ? building : this.click(player, hand);
    }

    public InteractionResult click(Player player, InteractionHand hand) {
        boolean small;
        if (hand != InteractionHand.MAIN_HAND || this.getState() != 0) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getMainHandItem();
        boolean bl = small = this.getSize() < 1.0f;
        if (!player.isShiftKeyDown() && small && held.is(ModItems.SNOWBALL_CHUNK) && !SnowballChunkItem.isTwoHanded(held) && SnowballChunkItem.isPacked(held) == this.isPacked()) {
            Level level = this.level();
            if (level instanceof ServerLevel) {
                ServerLevel world = (ServerLevel)level;
                if (this.getAmmo() < 16) {
                    int add = Math.min(held.getCount(), 16 - this.getAmmo());
                    this.setAmmo(this.getAmmo() + add);
                    held.consume(add, (LivingEntity)player);
                    this.idleTicks = 0;
                    world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX(), this.getY() + 0.4, this.getZ(), 8, 0.2, 0.1, 0.2, 0.05);
                    world.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 0.8f, 1.4f);
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown() && this.isPile()) {
            return InteractionResult.PASS;
        }
        if (this.isStacked()) {
            return InteractionResult.SUCCESS;
        }
        Level add = this.level();
        if (add instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)add;
            if (player.isShiftKeyDown()) {
                this.keepPushing(player);
            } else {
                boolean picked;
                ItemStack stack = SnowballChunkItem.create(this.getSize(), this.isPacked());
                stack.setCount(this.getAmmo());
                if (this.getSize() >= 1.0f) {
                    boolean bl2 = picked = player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
                    if (picked) {
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        if (player instanceof ServerPlayer) {
                            ServerPlayer sp = (ServerPlayer)player;
                            SnowNetworking.sendToSelfAndTracking(sp, new SnowNetworking.CarryAnimS2C(sp.getId(), true));
                        }
                    } else {
                    }
                } else {
                    int before = stack.getCount();
                    player.getInventory().add(stack);
                    picked = stack.isEmpty();
                    if (!picked && stack.getCount() < before) {
                        this.setAmmo(stack.getCount());
                        world.playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.SNOW_CRUNCH_LOUD, SoundSource.PLAYERS, 1.0f, 1.0f + this.random.nextFloat() * 0.2f);
                    }
                }
                if (picked) {
                    SnowEngulf.pickUp(this, player);
                    player.getCooldowns().addCooldown(SnowballChunkItem.create(this.getSize()), 8);
                    world.playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.SNOW_CRUNCH_LOUD, SoundSource.PLAYERS, 1.0f, 1.0f + this.random.nextFloat() * 0.2f);
                    this.discard();
                }
            }
        }
        return player.isShiftKeyDown() ? InteractionResult.CONSUME : InteractionResult.SUCCESS;
    }

    public boolean skipAttackInteraction(Entity attacker) {
        Level level;
        Player player;
        block10: {
            block9: {
                if (!(attacker instanceof Player)) break block9;
                player = (Player)attacker;
                if (this.getState() == 0) break block10;
            }
            return true;
        }
        if (this.level().isClientSide()) {
            player.resetOnlyAttackStrengthTicker();
            return true;
        }
        this.setOwner(null);
        if (this.isStacked() && (level = this.level()) instanceof ServerLevel) {
            ServerLevel sw0 = (ServerLevel)level;
            if (SnowmanBuilder.hasBallOnTop(sw0, this)) {
                return true;
            }
            this.unstack();
        }
        float size = this.getSize();
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
        double base = Math.min(0.6, 0.45 / Math.pow(Math.max(0.5, (double)size), 1.5));
        float swing = player.getAttackStrengthScale(0.5f);
        double power = Math.min(0.9, base * (0.35 + 0.65 * (double)swing) * (player.isSprinting() ? 1.6 : 1.0));
        double lift = size < 2.0f ? Compat.clamp(0.12 + look.y * 0.4, 0.04, 0.4) * Math.min(1.0, power / 0.5) : 0.0;
        Vec3 old = this.getDeltaMovement();
        double nx = old.x * 0.25 + flat.x * power;
        double nz = old.z * 0.25 + flat.z * power;
        double cap = Math.max(power, Math.sqrt(old.x * old.x + old.z * old.z)) * 1.1;
        double ns = Math.sqrt(nx * nx + nz * nz);
        if (ns > cap) {
            nx *= cap / ns;
            nz *= cap / ns;
        }
        this.setDeltaMovement(nx, Math.max(old.y, lift), nz);
        this.needsSync = true;
        this.idleTicks = 0;
        player.resetOnlyAttackStrengthTicker();
        Level level2 = this.level();
        if (level2 instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel)level2;
            float strength = (float)Math.min(1.0, power / 1.2);
            sw.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), this.getX() - flat.x * (double)size / 2.0, this.getY() + (double)(size / 2.0f), this.getZ() - flat.z * (double)size / 2.0, (int)(4.0f + 16.0f * strength), 0.15, 0.15, 0.15, 0.1 + 0.2 * (double)strength);
            sw.playSound(null, this.getX(), this.getY(), this.getZ(), BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 0.5f + 0.7f * strength, 0.5f + 0.4f * strength);
            if (strength > 0.6f) {
                sw.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.6f, 0.8f);
            }
        }
        return true;
    }

    public boolean isPickable() {
        return !this.isRemoved() && this.getState() != 1 && this.getState() != STATE_HELD;
    }

    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        return false;
    }

    protected void addAdditionalSaveData(ValueOutput view) {
        view.putFloat("size_cap", this.sizeCap);
        view.putBoolean("gentle", this.gentle);
        view.putBoolean("conjured", this.conjured);
        view.putFloat("size", this.getSize());
        view.putInt("ammo", this.getAmmo());
        view.putInt("idle", this.idleTicks);
        view.putBoolean("packed", this.isPacked());
        view.putBoolean("stacked", this.isStacked());
        if (this.stackBelow != null) {
            view.putString("stackBelow", this.stackBelow.toString());
        }
        view.putString("decor", (String)this.entityData.get(DECOR));
        if (this.builder != null) {
            view.putString("builder", this.builder.toString());
        }
    }

    protected void readAdditionalSaveData(ValueInput view) {
        this.sizeCap = Math.max(SnowHooks.EVERYDAY_MAX_SIZE, view.getFloatOr("size_cap", SnowHooks.EVERYDAY_MAX_SIZE));
        this.gentle = view.getBooleanOr("gentle", false);
        this.conjured = view.getBooleanOr("conjured", false);
        this.setSize(view.getFloatOr("size", 0.25f));
        this.setAmmo(view.getIntOr("ammo", 1));
        this.idleTicks = view.getIntOr("idle", 0);
        this.setPacked(view.getBooleanOr("packed", false));
        this.entityData.set(STACKED, view.getBooleanOr("stacked", false));
        String below = view.getStringOr("stackBelow", "");
        try {
            this.stackBelow = below.isEmpty() ? null : UUID.fromString(below);
        }
        catch (IllegalArgumentException e) {
            this.stackBelow = null;
        }
        this.entityData.set(DECOR, view.getStringOr("decor", ""));
        String by = view.getStringOr("builder", "");
        try {
            this.builder = by.isEmpty() ? null : UUID.fromString(by);
        }
        catch (IllegalArgumentException e) {
            this.builder = null;
        }
    }

    private InteractionResult buildClick(Player player, Vec3 hitPos, InteractionHand hand) {
        if (!SnowmanBuilder.handles(this, player)) {
            return InteractionResult.PASS;
        }
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.SUCCESS;
        }
        Level level = this.level();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            SnowmanBuilder.interact(world, this, player, hitPos);
        }
        return InteractionResult.SUCCESS;
    }

    static {
        clientClashHook = b -> {};
    }
}

