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
import org.jspecify.annotations.Nullable;

/**
 * A Starlight sapling: grows one of the dimension's own tree features ({@code jaymoskingdoms:starlight/...}), and takes
 * root on nightfall grass and dirt as well as on vanilla ground. Light, random growth and bone meal are the vanilla sapling's.
 * A sapling with a big tree grows it from four saplings in a square, like a dark oak or a giant spruce; one without a small
 * tree (the northland sapling, as upstream) grows only that way.
 */
public class StarlightSaplingBlock extends SaplingBlock {
	private final @Nullable ResourceKey<Feature> tree, bigTree;

	public StarlightSaplingBlock(@Nullable ResourceKey<Feature> tree, @Nullable ResourceKey<Feature> bigTree, BlockBehaviour.Properties properties) {
		// (the grower is never asked: advanceTree is replaced below)
		super(TreeGrower.OAK, properties);
		this.tree = tree;
		this.bigTree = bigTree;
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
		if (this.bigTree != null) {
			for (int dx = 0; dx >= -1; dx--) {
				for (int dz = 0; dz >= -1; dz--) {
					BlockPos corner = pos.offset(dx, 0, dz);
					if (this.square(level, corner)) {
						this.grow(level, this.bigTree, corner, random, corner, corner.east(), corner.south(), corner.south().east());
						return;
					}
				}
			}
		}
		if (this.tree != null) {
			this.grow(level, this.tree, pos, random, pos);
		}
	}

	private boolean square(ServerLevel level, BlockPos corner) {
		return level.getBlockState(corner).is(this) && level.getBlockState(corner.east()).is(this)
			&& level.getBlockState(corner.south()).is(this) && level.getBlockState(corner.south().east()).is(this);
	}

	/** Clears the saplings and places the tree at {@code at}; puts them back if it doesn't fit. */
	private void grow(ServerLevel level, ResourceKey<Feature> feature, BlockPos at, RandomSource random, BlockPos... saplings) {
		level.registryAccess().lookupOrThrow(Registries.FEATURE).get(feature).ifPresent(holder -> {
			BlockState[] was = new BlockState[saplings.length];
			for (int i = 0; i < saplings.length; i++) {
				was[i] = level.getBlockState(saplings[i]);
				level.setBlock(saplings[i], Blocks.AIR.defaultBlockState(), Block.UPDATE_NONE);
			}
			if (!holder.value().place(level, level.getChunkSource().getGenerator(), random, at)) {
				for (int i = 0; i < saplings.length; i++) {
					level.setBlock(saplings[i], was[i], Block.UPDATE_NONE);
				}
			}
		});
	}
}
