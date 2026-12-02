package com.jaymoskitchen.mythos;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * An olive sapling: grows into a small olive tree (5-7 log trunk, a 2-radius crown
 * of olive leaves) using the {@code jaymoskitchen:olive_tree} feature.
 */
public class OliveSaplingBlock extends SaplingBlock {
	/** The feature that grows the olive tree. */
	public static final ResourceKey<Feature> OLIVE_TREE =
			ResourceKey.create(Registries.FEATURE, JaymosKitchen.id("olive_tree"));

	public OliveSaplingBlock(BlockBehaviour.Properties properties) {
		super(TreeGrower.OAK, properties);
	}

	@Override
	public void advanceTree(ServerLevel level, BlockPos pos, BlockState state, RandomSource random) {
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.registryAccess().lookupOrThrow(Registries.FEATURE).get(OLIVE_TREE).ifPresent(holder -> {
			if (!holder.value().place(level, level.getChunkSource().getGenerator(), random, pos)) {
				level.setBlock(pos, state, Block.UPDATE_CLIENTS);
			}
		});
	}
}
