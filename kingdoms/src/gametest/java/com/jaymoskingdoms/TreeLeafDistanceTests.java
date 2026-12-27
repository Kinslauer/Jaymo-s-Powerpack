package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/** A tree the game grows has leaves that know how far they are from its trunk, with Quick Leaf Decay there too. */
public final class TreeLeafDistanceTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(skyAccess = true)
	public void aGrownTreesLeavesKnowTheirTrunk(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
			}
		}
		final ResourceKey<Feature> tree = ResourceKey.create(Registries.FEATURE, JaymosKingdoms.id("starlight/lunar"));
		final Feature lunar = level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(tree).value();
		final BlockPos foot = helper.absolutePos(new BlockPos(3, 1, 3));
		boolean grown = false;
		for (int tries = 0; tries < 10 && !grown; tries++) {
			grown = lunar.place(level, level.getChunkSource().getGenerator(), level.getRandom(), foot);
		}
		check(helper, grown, "the tree grew");
		int leaves = 0, far = 0;
		for (final BlockPos at : BlockPos.betweenClosed(foot.offset(-3, 0, -3), foot.offset(3, 14, 3))) {
			final BlockState state = level.getBlockState(at);
			if (state.getBlock() instanceof LeavesBlock) {
				leaves++;
				if (state.getValue(LeavesBlock.DISTANCE) >= LeavesBlock.DECAY_DISTANCE) {
					far++;
				}
			}
		}
		check(helper, leaves > 20, "it has leaves: %s", leaves);
		check(helper, far == 0, "all of them near its wood: %s of %s aren't", far, leaves);
		for (final BlockPos at : BlockPos.betweenClosed(foot.offset(-3, 0, -3), foot.offset(3, 14, 3))) {
			level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
		}
		helper.succeed();
	}
}
