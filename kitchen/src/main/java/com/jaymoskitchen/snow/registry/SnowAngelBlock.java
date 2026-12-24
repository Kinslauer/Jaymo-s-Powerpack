package com.jaymoskitchen.snow.registry;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.jaymoskitchen.snow.registry.SnowAngelBlockEntity;

public class SnowAngelBlock
extends CarpetBlock
implements EntityBlock {
    private static final VoxelShape SHAPE = Block.column((double)16.0, (double)0.0, (double)2.0);

    public SnowAngelBlock(BlockBehaviour.Properties settings) {
        super(settings);
    }

    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SnowAngelBlockEntity(pos, state);
    }

    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}

