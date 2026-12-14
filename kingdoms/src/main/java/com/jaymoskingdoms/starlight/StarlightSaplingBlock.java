package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * A Starlight sapling: grows one of the dimension's own tree features ({@code jaymoskingdoms:starlight/lunar}), and takes
 * root on nightfall grass and dirt as well as on vanilla ground. Light, random growth and bone meal are the vanilla sapling's.
 */
public class StarlightSaplingBlock extends SaplingBlock {
	private final ResourceKey<Feature> tree;

	public StarlightSaplingBlock(ResourceKey<Feature> tree, BlockBehaviour.Properties properties) {
		// (the grower is never asked: advanceTree is replaced below)
		super(TreeGrower.OAK, properties);
		this.tree = tree;
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return state.is(Starlight.NIGHTFALL_GRASS_BLOCK) || state.is(Starlight.NIGHTFALL_DIRT) || super.mayPlaceOn(state, level, pos);
	}

	@Override
	public void advanceTree(ServerLevel level, BlockPos pos, BlockState state, RandomSource random) {
		if (state.getValue(STAGE) == 0) {
			level.setBlock(pos, state.cycle(STAGE), Block.UPDATE_CLIENTS);
			return;
		}
		level.registryAccess().lookupOrThrow(Registries.FEATURE).get(this.tree).ifPresent(holder -> {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (!holder.value().place(level, level.getChunkSource().getGenerator(), random, pos)) {
				level.setBlock(pos, state, Block.UPDATE_CLIENTS);
			}
		});
	}
}
