package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowAvalanche {
    public static final float TRIGGER_SIZE = 2.0f;
    public static final int AVALANCHE_DROP = 2;
    private static final int SLOPE_REACH = 4;
    private static final double MAX_DISTANCE = 70.0;
    private static final int MAX_TICKS = 500;
    private static final int MAX_FALLING_PER_TICK = 18;
    private static final int BURY_TICKS = 30;
    private static final List<Slide> ACTIVE = new ArrayList<Slide>();

    private SnowAvalanche() {
    }

    public static void register() {
        Platform.onLevelTick(SnowAvalanche::tick);
    }

    public static boolean activeNear(ServerLevel world, Vec3 pos, double range) {
        for (Slide s : ACTIVE) {
            if (s.world != world || !(s.origin.distanceToSqr(pos) < range * range)) continue;
            return true;
        }
        return false;
    }

    public static boolean tryTrigger(ServerLevel world, Vec3 at) {
        if (SnowAvalanche.activeNear(world, at, 24.0)) {
            return false;
        }
        if (!SnowAvalanche.snowAround(world, at)) {
            return false;
        }
        Vec3 down = SnowAvalanche.downhill(world, at.x, at.z);
        if (down == null) {
            return false;
        }
        SnowAvalanche.start(world, at, down);
        return true;
    }

    public static void force(ServerLevel world, Vec3 at, Vec3 fallbackDir) {
        Vec3 down = SnowAvalanche.downhill(world, at.x, at.z);
        if (down == null) {
            Vec3 flat = new Vec3(fallbackDir.x, 0.0, fallbackDir.z);
            down = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
        }
        SnowAvalanche.start((ServerLevel)world, (Vec3)at, (Vec3)down).forced = true;
    }

    public static String describe(ServerLevel world, Vec3 at) {
        return "busy=" + SnowAvalanche.activeNear(world, at, 24.0) + " snow=" + SnowAvalanche.snowAround(world, at) + " downhill=" + String.valueOf(SnowAvalanche.downhill(world, at.x, at.z)) + " topY=" + SnowAvalanche.topY(world, at.x, at.z) + " topBlock=" + String.valueOf(world.getBlockState(SnowAvalanche.topBlock(world, Mth.floor((double)at.x), Mth.floor((double)at.z))));
    }

    public static int activeCount() {
        return ACTIVE.size();
    }

    private static Slide start(ServerLevel world, Vec3 at, Vec3 dir) {
        Slide s = new Slide(world, at, dir);
        ACTIVE.add(s);
        world.playSound(null, at.x, at.y, at.z, (SoundEvent)SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.5f, 0.45f);
        world.playSound(null, at.x, at.y, at.z, BlockSounds.SNOW_BREAK, SoundSource.BLOCKS, 3.0f, 0.5f);
        for (ServerPlayer p : world.players()) {
            if (!(p.position().distanceToSqr(at) < 3600.0)) continue;
        }
        int balls = 2 + world.getRandom().nextInt(2);
        for (int i = 0; i < balls; ++i) {
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x).scale(((double)i - (double)(balls - 1) / 2.0) * 2.5);
            Vec3 p = at.add(side).add(dir.scale(-1.0));
            BigSnowballEntity ball = new BigSnowballEntity((Level)world, p.x, SnowAvalanche.topY(world, p.x, p.z), p.z);
            ball.setSize(2.0f + world.getRandom().nextFloat());
            ball.noAvalanche = true;
            ball.setDeltaMovement(dir.x * 0.6, 0.1, dir.z * 0.6);
            world.addFreshEntity((Entity)ball);
            s.balls.add(ball);
        }
        return s;
    }

    private static void tick(ServerLevel world) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        for (int i = ACTIVE.size() - 1; i >= 0; --i) {
            Slide s = ACTIVE.get(i);
            if (s.world != world || s.tick()) continue;
            ACTIVE.remove(i);
        }
    }

    private static double topY(ServerLevel world, double x, double z) {
        return world.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor((double)x), Mth.floor((double)z));
    }

    static @Nullable Vec3 downhill(ServerLevel world, double x, double z) {
        double here = SnowAvalanche.topY(world, x, z);
        Vec3 best = null;
        double bestDrop = 1.99;
        for (int a = 0; a < 16; ++a) {
            double dz;
            double ang = (double)a * Math.PI / 8.0;
            double dx = Math.cos(ang);
            double drop = here - SnowAvalanche.topY(world, x + dx * 4.0, z + (dz = Math.sin(ang)) * 4.0);
            if (!(drop > bestDrop)) continue;
            bestDrop = drop;
            best = new Vec3(dx, 0.0, dz);
        }
        return best;
    }

    private static boolean snowAround(ServerLevel world, Vec3 at) {
        int n = 0;
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dz = -2; dz <= 2; ++dz) {
                if (!SnowAvalanche.isLooseSnow(world.getBlockState(SnowAvalanche.topBlock(world, Mth.floor((double)at.x) + dx, Mth.floor((double)at.z) + dz)))) continue;
                ++n;
            }
        }
        return n >= 6;
    }

    private static BlockPos topBlock(ServerLevel world, int x, int z) {
        return new BlockPos(x, world.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
    }

    private static boolean isLooseSnow(BlockState state) {
        return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) || ModBlocks.isPressedSnow(state);
    }

    private static final class Slide {
        final ServerLevel world;
        final Vec3 origin;
        Vec3 dir;
        double fx;
        double fz;
        double travelled;
        double speed = 0.35;
        int age;
        int flatTicks;
        int emptyTicks;
        boolean forced;
        final Set<Long> released = new HashSet<Long>();
        final List<BigSnowballEntity> balls = new ArrayList<BigSnowballEntity>();
        final Map<LivingEntity, Integer> caught = new WeakHashMap<LivingEntity, Integer>();

        Slide(ServerLevel world, Vec3 origin, Vec3 dir) {
            this.world = world;
            this.origin = origin;
            this.dir = dir;
            this.fx = origin.x;
            this.fz = origin.z;
        }

        boolean tick() {
            ++this.age;
            if (this.age > 500 || this.travelled > 70.0) {
                return false;
            }
            if (this.age % 4 == 0) {
                Vec3 down = SnowAvalanche.downhill(this.world, this.fx, this.fz);
                if (down != null) {
                    this.dir = this.dir.scale(0.6).add(down.scale(0.4)).normalize();
                    this.speed = Math.min(0.9, this.speed + 0.06);
                    this.flatTicks = 0;
                } else {
                    this.speed = Math.max(0.15, this.speed * 0.85);
                    this.flatTicks += 4;
                }
            }
            if (this.flatTicks > (this.forced ? 40 : 24)) {
                return false;
            }
            this.fx += this.dir.x * this.speed;
            this.fz += this.dir.z * this.speed;
            this.travelled += this.speed;
            double fy = SnowAvalanche.topY(this.world, this.fx, this.fz);
            int width = (int)Math.min(6.0, 2.0 + this.travelled / 8.0);
            int released = this.releaseSnow(width);
            this.emptyTicks = released == 0 ? ++this.emptyTicks : 0;
            if (this.emptyTicks > 30) {
                return false;
            }
            this.effects(fy, width);
            this.hitEntities(fy, width);
            this.driveBalls();
            return true;
        }

        private int releaseSnow(int width) {
            int spawned = 0;
            int cx = Mth.floor((double)this.fx);
            int cz = Mth.floor((double)this.fz);
            for (int dx = -width; dx <= width; ++dx) {
                for (int dz = -width; dz <= width; ++dz) {
                    BlockPos pos;
                    BlockState state;
                    int z;
                    int x;
                    long key;
                    if (spawned >= 18) {
                        return spawned;
                    }
                    if (dx * dx + dz * dz > width * width || this.released.contains(key = BlockPos.asLong((int)(x = cx + dx), (int)0, (int)(z = cz + dz)))) continue;
                    this.released.add(key);
                    BlockPos top = SnowAvalanche.topBlock(this.world, x, z);
                    for (int depth = 0; depth < 2 && SnowAvalanche.isLooseSnow(state = this.world.getBlockState(pos = top.below(depth))) && !SnowFrost.isTrapBlock(this.world, pos); ++depth) {
                        this.launch(pos, state);
                        ++spawned;
                    }
                }
            }
            return spawned;
        }

        private void launch(BlockPos pos, BlockState state) {
            if (ModBlocks.isPressedSnow(state)) {
                this.world.removeBlock(pos, false);
                return;
            }
            int layers = state.is(Blocks.SNOW) ? (Integer)state.getValue((Property)SnowLayerBlock.LAYERS) : 8;
            BlockState falling = layers >= 8 && this.world.getRandom().nextBoolean() ? Blocks.SNOW_BLOCK.defaultBlockState() : (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(Compat.clamp(layers, 2, 7)));
            this.world.removeBlock(pos, false);
            FallingBlockEntity fb = FallingBlockEntity.fall((Level)this.world, (BlockPos)pos, (BlockState)falling);
            fb.dropItem = false;
            if (this.world.getRandom().nextFloat() < 0.5f) {
                fb.disableDrop();
            }
            double sp = this.speed * (0.9 + this.world.getRandom().nextDouble() * 0.8);
            Vec3 side = new Vec3(-this.dir.z, 0.0, this.dir.x).scale((this.world.getRandom().nextDouble() - 0.5) * 0.3);
            fb.setDeltaMovement(this.dir.x * sp + side.x, 0.25 + this.world.getRandom().nextDouble() * 0.3, this.dir.z * sp + side.z);
            fb.needsSync = true;
        }

        private void effects(double fy, int width) {
            ServerLevel w = this.world;
            BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
            w.sendParticles((ParticleOptions)snow, this.fx, fy + 0.6, this.fz, 25 + width * 6, (double)width * 0.6, 0.8, (double)width * 0.6, 0.2);
            w.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, this.fx, fy + 1.5, this.fz, 10 + width * 3, (double)width * 0.7, 1.2, (double)width * 0.7, 0.08);
            w.sendParticles((ParticleOptions)ParticleTypes.CLOUD, this.fx - this.dir.x * 2.0, fy + 1.0, this.fz - this.dir.z * 2.0, 4 + width, (double)width * 0.5, 0.6, (double)width * 0.5, 0.02);
            if (this.age % 6 == 0) {
                w.playSound(null, this.fx, fy, this.fz, BlockSounds.SNOW_BREAK, SoundSource.BLOCKS, 2.0f, 0.5f + w.getRandom().nextFloat() * 0.2f);
                w.playSound(null, this.fx, fy, this.fz, BlockSounds.POWDER_SNOW_BREAK, SoundSource.BLOCKS, 2.0f, 0.6f);
            }
            if (this.age % 10 == 0) {
                Vec3 at = new Vec3(this.fx, fy, this.fz);
                for (ServerPlayer p : w.players()) {
                    double d = p.position().distanceTo(at);
                    if (d > 40.0) continue;
                    float near = (float)(1.0 - d / 40.0);
                    Platform.send(p, new SnowNetworking.ShakeS2C(0.5f + 3.0f * near, 600));
                }
            }
        }

        private void hitEntities(double fy, int width) {
            double r = (double)width + 1.5;
            AABB box = new AABB(this.fx - r, fy - 3.0, this.fz - r, this.fx + r, fy + 4.0, this.fz + r);
            for (LivingEntity e2 : this.world.getEntitiesOfClass(LivingEntity.class, box, e -> {
                ServerPlayer p;
                return e.isAlive() && !e.isSpectator() && !SnowEngulf.isEngulfed(e) && !SnowFrost.isFrozen(e) && (!(e instanceof ServerPlayer) || !(p = (ServerPlayer)e).isCreative());
            })) {
                double dz;
                double dx = e2.getX() - this.fx;
                if (dx * dx + (dz = e2.getZ() - this.fz) * dz > r * r) continue;
                e2.push(this.dir.x * 0.25, 0.05, this.dir.z * 0.25);
                Compat.syncVelocity((Entity)e2);
                e2.needsSync = true;
                int t = this.caught.merge(e2, 1, Integer::sum);
                if (t % 10 == 1) {
                    SnowFrost.hit(this.world, e2, 0.5f, false);
                }
                if (t != 30) continue;
                SnowFrost.bury(this.world, e2, 2.5f);
            }
        }

        private void driveBalls() {
            for (BigSnowballEntity ball : this.balls) {
                if (ball.isRemoved() || ball.getState() != 0 || !ball.onGround()) continue;
                Vec3 down = SnowAvalanche.downhill(this.world, ball.getX(), ball.getZ());
                Vec3 pull = down != null ? down : this.dir;
                Vec3 v = ball.getDeltaMovement();
                double h = Math.sqrt(v.x * v.x + v.z * v.z);
                if (!(h < 0.8)) continue;
                ball.setDeltaMovement(v.add(pull.x * 0.08, 0.0, pull.z * 0.08));
                ball.needsSync = true;
            }
        }
    }
}

