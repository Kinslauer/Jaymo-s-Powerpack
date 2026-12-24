package com.jaymoskitchen.snow.registry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import com.jaymoskitchen.snow.registry.SnowballLookBlock;

public class SnowTrackBlock
extends CarpetBlock {
    public SnowTrackBlock(BlockBehaviour.Properties settings) {
        super(settings);
        this.registerDefaultState((BlockState)this.defaultBlockState().setValue((Property)SnowballLookBlock.VARIANT, (Comparable)Integer.valueOf(0)));
    }

    public BlockState at(BlockPos pos) {
        int v = (int)Math.floorMod(Mth.getSeed((int)pos.getX(), (int)0, (int)pos.getZ()), 4L);
        return (BlockState)this.defaultBlockState().setValue((Property)SnowballLookBlock.VARIANT, (Comparable)Integer.valueOf(v));
    }

    /** Falling snow covers a track again. */
    @Override
    protected void randomTick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (world.precipitationAt(pos) == Biome.Precipitation.SNOW) {
            world.setBlockAndUpdate(pos, Blocks.SNOW.defaultBlockState());
        }
    }

    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(new Property[]{SnowballLookBlock.VARIANT});
    }
}

