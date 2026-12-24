package com.jaymoskitchen.snow.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockSmash {
    private BlockSmash() {
    }

    /** Glass, glass panes and thin (frosted) ice: what a packed ball smashes. */
    public static boolean isGlass(BlockState state) {
        return state.is(BlockTags.IMPERMEABLE) || state.getBlock() instanceof IronBarsBlock && !state.is(Blocks.IRON_BARS) || state.is(Blocks.FROSTED_ICE);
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
}
