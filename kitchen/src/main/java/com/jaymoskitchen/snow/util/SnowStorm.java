package com.jaymoskitchen.snow.util;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.SnowConfig;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowStorm {
    private static final int RADIUS = 48;
    private static final int SPOTS_SNOWING = 3;
    private static final int SPOTS_STORM = 18;
    public static final double MAX_WIND = 0.07;
    private static final int MELT_RADIUS = 24;
    private static final int MELT_SPOTS = 8;
    private static final int MELT_LIGHT = 11;
    private static final int ICE_SPOTS = 40;
    private static final int[][] SIDES = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private SnowStorm() {
    }

    public static void register() {
        Platform.onLevelTick(SnowStorm::tick);
        Platform.onChunkGenerated(SnowStorm::thicken);
    }

    public static void setStorm(ServerLevel world, boolean on, int minutes) {
        if (on) {
            Compat.setWeather(world, 0, minutes * 1200, true, true);
        } else {
            Compat.setWeather(world, 6000, 0, false, false);
        }
    }

    public static boolean isStormAt(Level world, BlockPos pos) {
        return world.isThundering() && ((Biome)world.getBiome(pos).value()).getPrecipitationAt(pos, world.getSeaLevel()) == Biome.Precipitation.SNOW;
    }

    public static Vec3 wind(Level world) {
        long t = world.getGameTime();
        double angle = (double)t * 8.0E-4 + Math.sin((double)t * 0.004) * 0.7;
        double gust = 0.5 + 0.5 * Math.sin((double)t * 0.035);
        gust *= gust;
        double strength = 0.02 + 0.05 * gust;
        return new Vec3(Math.cos(angle) * strength, 0.0, Math.sin(angle) * strength);
    }

    public static boolean exposed(Level world, Entity entity) {
        if (!world.canSeeSky(BlockPos.containing((double)entity.getX(), (double)entity.getEyeY(), (double)entity.getZ()))) {
            return false;
        }
        Vec3 dir = SnowStorm.wind(world).normalize();
        double chest = entity.getY() + (double)entity.getBbHeight() * 0.6;
        for (int d = 1; d <= 2; ++d) {
            BlockPos p = BlockPos.containing((double)(entity.getX() - dir.x * (double)d), (double)chest, (double)(entity.getZ() - dir.z * (double)d));
            if (world.getBlockState(p).getCollisionShape((BlockGetter)world, p).isEmpty()) continue;
            return false;
        }
        return true;
    }

    public static void push(Entity entity, Vec3 wind, double scale) {
        if (!entity.onGround()) {
            scale *= 0.35;
        }
        if (entity.isShiftKeyDown()) {
            scale *= 0.5;
        }
        entity.push(wind.x * scale, 0.0, wind.z * scale);
    }

    private static void blowMobs(ServerLevel world) {
        Vec3 wind = SnowStorm.wind((Level)world);
        HashSet<LivingEntity> done = new HashSet<LivingEntity>();
        for (ServerPlayer player : world.players()) {
            for (LivingEntity mob : world.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(32.0, 16.0, 32.0), e -> !(e instanceof Player) && e.isAlive() && !e.isPassenger())) {
                if (!done.add(mob) || SnowFrost.isFrozen(mob) || SnowEngulf.isEngulfed(mob) || !SnowStorm.isStormAt((Level)world, mob.blockPosition()) || !SnowStorm.exposed((Level)world, (Entity)mob)) continue;
                SnowStorm.push((Entity)mob, wind, 1.0);
            }
        }
    }

    private static void tick(ServerLevel world) {
        if (world.isThundering()) {
            SnowStorm.blowMobs(world);
            SnowStorm.freezeWater(world);
        }
        RandomSource melt = world.getRandom();
        for (ServerPlayer player : world.players()) {
            for (int i = 0; i < 8; ++i) {
                SnowStorm.meltAt(world, player.getBlockX() + melt.nextInt(49) - 24, player.getBlockZ() + melt.nextInt(49) - 24);
            }
        }
        if (!SnowConfig.pileUp() || !world.isRaining()) {
            return;
        }
        int spots = world.isThundering() ? 18 : 3;
        RandomSource random = world.getRandom();
        for (ServerPlayer player : world.players()) {
            if (player.isSpectator()) continue;
            for (int i = 0; i < spots; ++i) {
                int x = player.getBlockX() + random.nextInt(97) - 48;
                int z = player.getBlockZ() + random.nextInt(97) - 48;
                SnowStorm.addSnow(world, x, z, true);
            }
        }
    }

    private static void meltAt(ServerLevel world, int x, int z) {
        BlockPos top = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
        if (!world.hasChunkAt(top)) {
            return;
        }
        BlockState state = world.getBlockState(top);
        BlockPos pos = top;
        if (!(state.is(Blocks.SNOW) || ModBlocks.isPressedSnow(state) || (state = world.getBlockState(pos = top.below())).is(Blocks.SNOW_BLOCK))) {
            return;
        }
        if (world.getBrightness(LightLayer.BLOCK, top) < 11 || SnowFrost.isTrapBlock(world, pos)) {
            return;
        }
        if (state.is(Blocks.SNOW_BLOCK)) {
            world.setBlockAndUpdate(pos, (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(7)));
        } else if (state.is(Blocks.SNOW) && (Integer)state.getValue((Property)SnowLayerBlock.LAYERS) > 1) {
            world.setBlockAndUpdate(pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf((Integer)state.getValue((Property)SnowLayerBlock.LAYERS) - 1)));
        } else {
            world.removeBlock(pos, false);
        }
        world.sendParticles((ParticleOptions)ParticleTypes.FALLING_WATER, (double)x + 0.5, (double)top.getY() + 0.2, (double)z + 0.5, 2, 0.25, 0.05, 0.25, 0.0);
    }

    private static void freezeWater(ServerLevel world) {
        RandomSource random = world.getRandom();
        for (ServerPlayer player : world.players()) {
            if (player.isSpectator()) continue;
            for (int i = 0; i < 40; ++i) {
                int z;
                int x = player.getBlockX() + random.nextInt(97) - 48;
                BlockPos water = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z = player.getBlockZ() + random.nextInt(97) - 48)).below();
                if (!world.hasChunkAt(water) || !SnowStorm.isStormAt((Level)world, water) || !((Biome)world.getBiome(water).value()).shouldFreeze((LevelReader)world, water)) continue;
                world.setBlockAndUpdate(water, Blocks.ICE.defaultBlockState());
            }
        }
    }

    private static int surface(ServerLevel world, BlockPos top) {
        BlockState state = world.getBlockState(top);
        return top.getY() * 8 + (state.is(Blocks.SNOW) ? (Integer)state.getValue((Property)SnowLayerBlock.LAYERS) : 0);
    }

    private static void addSnow(ServerLevel world, int x, int z, boolean settle) {
        BlockState state;
        int max;
        BlockPos top = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
        if (!world.hasChunkAt(top)) {
            return;
        }
        if (ModBlocks.isPressedSnow(world.getBlockState(top))) {
            world.removeBlock(top, false);
        }
        if (!((Biome)world.getBiome(top).value()).shouldSnow((LevelReader)world, top) || SnowFrost.isTrapBlock(world, top)) {
            return;
        }
        if (settle) {
            int here;
            int lowest = here = SnowStorm.surface(world, top);
            int lx = x;
            int lz = z;
            for (int[] side : SIDES) {
                int h;
                BlockPos n = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x + side[0], 0, z + side[1]));
                if (!world.hasChunkAt(n) || (h = SnowStorm.surface(world, n)) >= lowest || here - h >= 8) continue;
                lowest = h;
                lx = x + side[0];
                lz = z + side[1];
            }
            if (here - lowest >= 2) {
                SnowStorm.addSnow(world, lx, lz, false);
                return;
            }
        }
        if ((max = SnowConfig.maxSnowDepth()) > 0) {
            int depth;
            BlockPos.MutableBlockPos p = top.mutable().move(0, -1, 0);
            for (depth = 0; depth < max && world.getBlockState((BlockPos)p).is(Blocks.SNOW_BLOCK); ++depth) {
                p.move(0, -1, 0);
            }
            if (depth >= max) {
                return;
            }
        }
        if ((state = world.getBlockState(top)).is(Blocks.SNOW)) {
            int layers = (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
            if (layers >= 7) {
                world.setBlockAndUpdate(top, Blocks.SNOW_BLOCK.defaultBlockState());
            } else {
                world.setBlockAndUpdate(top, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers + 1)));
            }
        } else {
            world.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState());
        }
    }

    private static void thicken(ServerLevel world, LevelChunk chunk) {
        if (!SnowConfig.thickSnow()) {
            return;
        }
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; ++dx) {
            for (int dz = 0; dz < 16; ++dz) {
                int x = startX + dx;
                int z = startZ + dz;
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, dx, dz) + 1;
                pos.set(x, y, z);
                BlockState state = chunk.getBlockState((BlockPos)pos);
                if (!state.is(Blocks.SNOW) || (Integer)state.getValue((Property)SnowLayerBlock.LAYERS) != 1) continue;
                int layers = SnowStorm.driftDepth(chunk, dx, dz, x, y, z);
                chunk.setBlockState((BlockPos)pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers)), 2);
            }
        }
    }

    private static int driftDepth(LevelChunk chunk, int dx, int dz, int x, int y, int z) {
        if (chunk.getBlockState(new BlockPos(x, y - 1, z)).is(BlockTags.LEAVES)) {
            return SnowStorm.noise((double)x * 0.5, (double)z * 0.5) > 0.55 ? 2 : 1;
        }
        double depth = 1.5 + SnowStorm.noise((double)x / 18.0, (double)z / 18.0) * 3.5 + SnowStorm.noise((double)x / 5.0 + 40.0, (double)z / 5.0 - 17.0) * 1.5;
        depth += Compat.clamp((double)(y - 90) / 30.0, 0.0, 2.0);
        if (dx > 0 && dx < 15 && dz > 0 && dz < 15) {
            for (int[] side : SIDES) {
                if (chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, dx + side[0], dz + side[1]) + 1 <= y) continue;
                depth += 1.5;
                break;
            }
        }
        return Compat.clamp((int)Math.round(depth), 1, 7);
    }

    private static double noise(double x, double z) {
        int x0 = Mth.floor((double)x);
        int z0 = Mth.floor((double)z);
        double fx = x - (double)x0;
        double fz = z - (double)z0;
        fx = fx * fx * (3.0 - 2.0 * fx);
        fz = fz * fz * (3.0 - 2.0 * fz);
        double a = Mth.lerp((double)fx, (double)SnowStorm.grid(x0, z0), (double)SnowStorm.grid(x0 + 1, z0));
        double b = Mth.lerp((double)fx, (double)SnowStorm.grid(x0, z0 + 1), (double)SnowStorm.grid(x0 + 1, z0 + 1));
        return Mth.lerp((double)fz, (double)a, (double)b);
    }

    private static double grid(int x, int z) {
        long h = (long)x * 341873128712L + (long)z * 132897987541L;
        h = (h ^ h >>> 31) * -7046029254386353131L;
        return (double)((h ^ h >>> 29) & 0xFFFFL) / 65535.0;
    }
}

