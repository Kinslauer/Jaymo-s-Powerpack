package com.jaymoskitchen.snow.util;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class BlockSmash {
    public static final float WEAK_HARDNESS = 0.8f;
    private static final int HITS_TO_BREAK = 3;
    private static final Map<ServerLevel, Map<BlockPos, Integer>> HITS = new WeakHashMap<ServerLevel, Map<BlockPos, Integer>>();

    private BlockSmash() {
    }

    public static boolean isGlass(BlockState state) {
        return state.is(BlockTags.IMPERMEABLE) || state.getBlock() instanceof IronBarsBlock && !state.is(Blocks.IRON_BARS);
    }

    public static boolean canSmash(ServerLevel world, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity()) {
            return false;
        }
        float hardness = state.getDestroySpeed((BlockGetter)world, pos);
        if (hardness < 0.0f) {
            return false;
        }
        if (state.is(Blocks.ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.PACKED_ICE)) {
            return false;
        }
        return !SnowFrost.isTrapBlock(world, pos);
    }

    public static boolean smashGlass(ServerLevel world, BlockPos pos, Entity breaker) {
        BlockState state = world.getBlockState(pos);
        if (BlockSmash.isGlass(state) && BlockSmash.canSmash(world, pos, state)) {
            world.destroyBlock(pos, false, breaker);
            return true;
        }
        return false;
    }

    public static boolean isSnow(BlockState state) {
        return state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW);
    }

    public static boolean smashSnow(ServerLevel world, BlockPos pos, Entity breaker) {
        BlockState state = world.getBlockState(pos);
        if (BlockSmash.isSnow(state) && BlockSmash.canSmash(world, pos, state)) {
            world.destroyBlock(pos, false, breaker);
            return true;
        }
        return false;
    }

    public static boolean chip(ServerLevel world, BlockPos pos, Entity breaker) {
        BlockPos key;
        BlockState state = world.getBlockState(pos);
        if (!BlockSmash.canSmash(world, pos, state) || state.getDestroySpeed((BlockGetter)world, pos) > 0.8f) {
            return false;
        }
        if (BlockSmash.smashGlass(world, pos, breaker)) {
            return true;
        }
        Map<BlockPos, Integer> hits = HITS.computeIfAbsent(world, w -> new HashMap<>());
        int n = hits.merge(key = pos.immutable(), 1, Integer::sum);
        if (n >= 3) {
            hits.remove(key);
            world.destroyBlockProgress(key.hashCode(), key, -1);
            world.destroyBlock(key, true, breaker);
            return true;
        }
        world.destroyBlockProgress(key.hashCode(), key, n * 3);
        world.playSound(null, key, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.8f, 1.0f);
        return false;
    }

    public static boolean tunnel(ServerLevel world, BlockPos pos, float maxHardness, Entity breaker) {
        BlockState state = world.getBlockState(pos);
        if (!BlockSmash.canSmash(world, pos, state) || state.getDestroySpeed((BlockGetter)world, pos) > maxHardness) {
            return false;
        }
        world.destroyBlock(pos, false, breaker);
        world.playSound(null, pos, BlockSounds.SNOW_BREAK, SoundSource.BLOCKS, 0.6f, 0.7f);
        return true;
    }
}

