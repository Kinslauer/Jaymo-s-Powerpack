package com.jaymoskitchen.snow.util;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;

/**
 * Deep snow in new land (Snownanigans' thick snow): freshly made snowy ground gets 1 to 7 layers at once, deeper on high
 * ground and in the lee of walls and cliffs, thin on leaves. His snowstorm and pile-up are left out: Kingdoms' blizzards
 * and Immersive Snow Reloaded already do those (Andy's picks).
 */
public final class DeepSnow {
    private static final int[][] SIDES = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private DeepSnow() {
    }

    public static void register() {
        Platform.onChunkGenerated(DeepSnow::thicken);
    }

    /** A snowy thunderstorm over {@code pos}: snow on the ground melts slower under it. */
    public static boolean isStormAt(Level world, BlockPos pos) {
        return world.isThundering() && world.getBiome(pos).value().getPrecipitationAt(pos, world.getSeaLevel()) == Biome.Precipitation.SNOW;
    }

    private static void thicken(ServerLevel world, LevelChunk chunk) {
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
                int layers = DeepSnow.driftDepth(chunk, dx, dz, x, y, z);
                chunk.setBlockState((BlockPos)pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers)), 2);
            }
        }
    }

    private static int driftDepth(LevelChunk chunk, int dx, int dz, int x, int y, int z) {
        if (chunk.getBlockState(new BlockPos(x, y - 1, z)).is(BlockTags.LEAVES)) {
            return DeepSnow.noise((double)x * 0.5, (double)z * 0.5) > 0.55 ? 2 : 1;
        }
        double depth = 1.5 + DeepSnow.noise((double)x / 18.0, (double)z / 18.0) * 3.5 + DeepSnow.noise((double)x / 5.0 + 40.0, (double)z / 5.0 - 17.0) * 1.5;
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
        double a = Mth.lerp((double)fx, (double)DeepSnow.grid(x0, z0), (double)DeepSnow.grid(x0 + 1, z0));
        double b = Mth.lerp((double)fx, (double)DeepSnow.grid(x0, z0 + 1), (double)DeepSnow.grid(x0 + 1, z0 + 1));
        return Mth.lerp((double)fz, (double)a, (double)b);
    }

    private static double grid(int x, int z) {
        long h = (long)x * 341873128712L + (long)z * 132897987541L;
        h = (h ^ h >>> 31) * -7046029254386353131L;
        return (double)((h ^ h >>> 29) & 0xFFFFL) / 65535.0;
    }
}
