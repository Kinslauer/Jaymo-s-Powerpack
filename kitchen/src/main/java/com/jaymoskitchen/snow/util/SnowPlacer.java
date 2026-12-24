package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowPlacer {
    private SnowPlacer() {
    }

    private static boolean canReplace(BlockState state) {
        return state.isAir() || state.is(Blocks.SNOW) || state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    private static boolean occupied(ServerLevel world, BlockPos pos) {
        return !world.getEntitiesOfClass(LivingEntity.class, new AABB(pos), e -> e.isAlive()).isEmpty();
    }

    public static void encase(ServerLevel world, LivingEntity target, int thickness) {
        AABB body = target.getBoundingBox();
        int x0 = Mth.floor((double)body.minX);
        int x1 = Mth.floor((double)(body.maxX - 1.0E-4));
        int y0 = Mth.floor((double)body.minY);
        int y1 = Mth.floor((double)(body.maxY - 1.0E-4));
        int z0 = Mth.floor((double)body.minZ);
        int z1 = Mth.floor((double)(body.maxZ - 1.0E-4));
        int t = Math.max(1, thickness);
        for (int x = x0 - t; x <= x1 + t; ++x) {
            for (int y = y0 - 1; y <= y1 + t; ++y) {
                for (int z = z0 - t; z <= z1 + t; ++z) {
                    boolean inBody;
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState here = world.getBlockState(p);
                    boolean bl = inBody = x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
                    if (inBody) {
                        if (!SnowPlacer.canReplace(here) || here.is(Blocks.POWDER_SNOW)) continue;
                        world.setBlockAndUpdate(p, Blocks.POWDER_SNOW.defaultBlockState());
                        continue;
                    }
                    if (!SnowPlacer.canReplace(here) && !here.is(Blocks.POWDER_SNOW)) continue;
                    if (SnowPlacer.occupied(world, p)) {
                        world.setBlockAndUpdate(p, Blocks.POWDER_SNOW.defaultBlockState());
                        continue;
                    }
                    world.setBlockAndUpdate(p, Blocks.SNOW_BLOCK.defaultBlockState());
                }
            }
        }
    }

    public static List<BlockPos> encaseIce(ServerLevel world, LivingEntity target, BlockPos center, int thickness) {
        ArrayList<BlockPos> shell = new ArrayList<BlockPos>();
        AABB body = target.getBoundingBox();
        int x0 = Mth.floor((double)body.minX);
        int x1 = Mth.floor((double)(body.maxX - 1.0E-4));
        int y0 = center.getY();
        int y1 = Mth.floor((double)(body.maxY - 1.0E-4));
        int z0 = Mth.floor((double)body.minZ);
        int z1 = Mth.floor((double)(body.maxZ - 1.0E-4));
        int t = Math.max(1, thickness);
        BlockState ice = Blocks.BLUE_ICE.defaultBlockState();
        for (int x = x0 - t; x <= x1 + t; ++x) {
            for (int y = y0 - 1; y <= y1 + t; ++y) {
                for (int z = z0 - t; z <= z1 + t; ++z) {
                    BlockPos p;
                    BlockState here;
                    boolean inBody;
                    boolean bl = inBody = x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
                    if (inBody || !SnowPlacer.canReplace(here = world.getBlockState(p = new BlockPos(x, y, z))) && !here.is(Blocks.POWDER_SNOW) || SnowPlacer.occupied(world, p)) continue;
                    world.setBlockAndUpdate(p, ice);
                    shell.add(p);
                }
            }
        }
        return shell;
    }

    public static void snowBox(ServerLevel world, List<BlockPos> ice, int thickness) {
        if (ice.isEmpty()) {
            return;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos p : ice) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        int t = Math.max(1, thickness);
        for (int x = minX - t; x <= maxX + t; ++x) {
            for (int y = minY - 1; y <= maxY + t; ++y) {
                for (int z = minZ - t; z <= maxZ + t; ++z) {
                    BlockPos p;
                    BlockState here;
                    if (x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ || !SnowPlacer.canReplace(here = world.getBlockState(p = new BlockPos(x, y, z))) && !here.is(Blocks.POWDER_SNOW) || SnowPlacer.occupied(world, p)) continue;
                    world.setBlockAndUpdate(p, Blocks.SNOW_BLOCK.defaultBlockState());
                }
            }
        }
    }

    public static void powderRing(ServerLevel world, List<BlockPos> ice) {
        for (BlockPos p : ice) {
            for (BlockPos n : new BlockPos[]{p.north(), p.south(), p.east(), p.west(), p.above()}) {
                if (ice.contains(n) || !world.getBlockState(n).isAir()) continue;
                world.setBlockAndUpdate(n, Blocks.POWDER_SNOW.defaultBlockState());
            }
        }
    }

    public static void powderAround(ServerLevel world, LivingEntity target) {
        AABB body = target.getBoundingBox();
        int x0 = Mth.floor((double)body.minX);
        int x1 = Mth.floor((double)(body.maxX - 1.0E-4));
        int y0 = Mth.floor((double)body.minY);
        int y1 = Mth.floor((double)(body.maxY - 1.0E-4));
        int z0 = Mth.floor((double)body.minZ);
        int z1 = Mth.floor((double)(body.maxZ - 1.0E-4));
        for (int x = x0 - 1; x <= x1 + 1; ++x) {
            for (int y = y0; y <= y1; ++y) {
                for (int z = z0 - 1; z <= z1 + 1; ++z) {
                    BlockPos p;
                    boolean inBody;
                    boolean bl = inBody = x >= x0 && x <= x1 && z >= z0 && z <= z1;
                    if (!inBody && y > y0 || !SnowPlacer.canReplace(world.getBlockState(p = new BlockPos(x, y, z)))) continue;
                    world.setBlockAndUpdate(p, Blocks.POWDER_SNOW.defaultBlockState());
                }
            }
        }
    }

    public static boolean addLayers(ServerLevel world, BlockPos around, int amount) {
        for (int dy = 1; dy >= -3; --dy) {
            BlockPos p = around.above(dy);
            BlockState state = world.getBlockState(p);
            if (state.is(Blocks.SNOW)) {
                int layers = (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
                if (layers >= 8) {
                    return false;
                }
                world.setBlockAndUpdate(p, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(Math.min(8, layers + amount))));
                return true;
            }
            BlockState layer = (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(Compat.clamp(amount, 1, 8)));
            if (!SnowPlacer.canReplace(state) || !layer.canSurvive((LevelReader)world, p)) continue;
            world.setBlockAndUpdate(p, layer);
            return true;
        }
        return false;
    }

    public static void placeBlock(ServerLevel world, BlockPos pos, BlockState block) {
        if (SnowPlacer.canReplace(world.getBlockState(pos)) && !SnowPlacer.occupied(world, pos)) {
            world.setBlockAndUpdate(pos, block);
        }
    }

    public static void impact(ServerLevel world, Vec3 hitPos, float size) {
        RandomSource random = world.getRandom();
        BlockPos center = BlockPos.containing((double)hitPos.x, (double)(hitPos.y + 0.1), (double)hitPos.z);
        if (size < 0.75f) {
            SnowPlacer.addLayers(world, center, 1);
            return;
        }
        double r = ((double)size - 0.5) * 0.6;
        int ri = Mth.ceil((double)r);
        BlockPos ground = SnowPlacer.findGround(world, center);
        for (int dx = -ri; dx <= ri; ++dx) {
            for (int dy = 0; dy <= ri; ++dy) {
                for (int dz = -ri; dz <= ri; ++dz) {
                    if (!((double)(dx * dx + dy * dy + dz * dz) <= (r + 0.5) * (r + 0.5))) continue;
                    BlockPos p = ground.offset(dx, dy, dz);
                    boolean core = size >= 2.5f && dx == 0 && dy == 0 && dz == 0;
                    SnowPlacer.placeBlock(world, p, core ? Blocks.POWDER_SNOW.defaultBlockState() : Blocks.SNOW_BLOCK.defaultBlockState());
                }
            }
        }
        double ringR = r + 1.5 + (double)size;
        int rr = Mth.ceil((double)ringR);
        for (int dx = -rr; dx <= rr; ++dx) {
            for (int dz = -rr; dz <= rr; ++dz) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > ringR || d <= r) continue;
                double closeness = 1.0 - d / ringR;
                if (!(random.nextDouble() < 0.35 + closeness * 0.6)) continue;
                int layers = 1 + (int)(closeness * 3.0 * random.nextDouble());
                SnowPlacer.addLayers(world, ground.offset(dx, ri + 1, dz), layers);
            }
        }
        SnowPlacer.spawnDebris(world, hitPos, size);
    }

    public static void spawnDebris(ServerLevel world, Vec3 from, float size) {
        RandomSource random = world.getRandom();
        int count = Math.min(24, (int)(size * 4.0f));
        BlockPos start = BlockPos.containing((double)from.x, (double)(from.y + (double)size + 0.5), (double)from.z);
        for (int i = 0; i < count; ++i) {
            BlockPos p = start.offset(random.nextInt(3) - 1, random.nextInt(2), random.nextInt(3) - 1);
            if (!world.getBlockState(p).isAir()) continue;
            BlockState chunk = size >= 2.0f && random.nextInt(3) == 0 ? Blocks.SNOW_BLOCK.defaultBlockState() : (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(1 + random.nextInt(2)));
            FallingBlockEntity fb = FallingBlockEntity.fall((Level)world, (BlockPos)p, (BlockState)chunk);
            fb.dropItem = false;
            double angle = random.nextDouble() * Math.PI * 2.0;
            double speed = 0.15 + random.nextDouble() * 0.12 * (double)size;
            fb.setDeltaMovement(Math.cos(angle) * speed, 0.3 + random.nextDouble() * 0.3, Math.sin(angle) * speed);
        }
    }

    public static void freezeInto(ServerLevel world, Vec3 pos, float size) {
        if (size < 0.875f) {
            int layers = Compat.clamp(Math.round(size * 8.0f), 1, 8);
            SnowPlacer.addLayers(world, BlockPos.containing((double)pos.x, (double)(pos.y + 0.1), (double)pos.z), layers);
            return;
        }
        int n = Compat.clamp(Math.round(size), 1, 10);
        int x0 = Mth.floor((double)(pos.x - (double)n / 2.0 + 0.5));
        int y0 = Mth.floor((double)(pos.y + 0.01));
        int z0 = Mth.floor((double)(pos.z - (double)n / 2.0 + 0.5));
        for (int dx = 0; dx < n; ++dx) {
            for (int dy = 0; dy < n; ++dy) {
                for (int dz = 0; dz < n; ++dz) {
                    boolean core;
                    BlockPos p = new BlockPos(x0 + dx, y0 + dy, z0 + dz);
                    if (!SnowPlacer.canReplace(world.getBlockState(p))) continue;
                    boolean bl = core = n >= 3 && dx > 0 && dx < n - 1 && dy > 0 && dy < n - 1 && dz > 0 && dz < n - 1;
                    if (core || SnowPlacer.occupied(world, p)) {
                        world.setBlockAndUpdate(p, Blocks.POWDER_SNOW.defaultBlockState());
                        continue;
                    }
                    world.setBlockAndUpdate(p, Blocks.SNOW_BLOCK.defaultBlockState());
                }
            }
        }
    }

    private static BlockPos findGround(ServerLevel world, BlockPos pos) {
        BlockPos p = pos;
        for (int i = 0; i < 4; ++i) {
            BlockPos below = p.below();
            if (!SnowPlacer.canReplace(world.getBlockState(below))) {
                return p;
            }
            p = below;
        }
        return pos;
    }

    public static void crater(ServerLevel world, Vec3 hitPos, float size) {
        if (size < 1.0f) {
            return;
        }
        double inner = ((double)size - 0.5) * 0.6 + 0.5;
        double outer = inner + 1.0 + (double)size * 0.5;
        int ro = Mth.ceil((double)outer);
        int cx = Mth.floor((double)hitPos.x);
        int cz = Mth.floor((double)hitPos.z);
        int baseY = Mth.floor((double)(hitPos.y + 0.1));
        RandomSource random = world.getRandom();
        for (int dx = -ro; dx <= ro; ++dx) {
            block1: for (int dz = -ro; dz <= ro; ++dz) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < inner || d > outer || d > outer - 1.0 && random.nextFloat() < 0.45f) continue;
                for (int dy = 2; dy >= -2; --dy) {
                    BlockPos p = new BlockPos(cx + dx, baseY + dy, cz + dz);
                    BlockState state = world.getBlockState(p);
                    if (!state.is(Blocks.SNOW) || SnowFrost.isTrapBlock(world, p)) continue;
                    BlockPos under = p.below();
                    if (!world.getBlockState(under).isFaceSturdy((BlockGetter)world, under, Direction.UP)) continue block1;
                    world.setBlockAndUpdate(p, ModBlocks.SNOW_TRACK.at(p));
                    continue block1;
                }
            }
        }
    }
}

