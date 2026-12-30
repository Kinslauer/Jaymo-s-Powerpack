package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Game tests for the ground a written start or a wayside inn may stand on ({@link WaysideInns#groundY}): grass was turned
 * down, so a guided first hour never found a site (Deck, 2026-12-30).
 */
public final class NaturalGroundTests {
	private static int groundOn(final GameTestHelper helper, final Block block) {
		final BlockPos at = new BlockPos(3, 1, 3);
		helper.setBlock(at.below(), Blocks.STONE);
		helper.setBlock(at, block);
		for (int y = 2; y < 8; y++) {
			helper.setBlock(new BlockPos(3, y, 3), Blocks.AIR);
		}
		final BlockPos there = helper.absolutePos(at);
		final int y = WaysideInns.groundY(helper.getLevel(), there.getX(), there.getZ());
		return y == Integer.MIN_VALUE ? y : y - there.getY();
	}

	@GameTest(skyAccess = true)
	public void landTakesABuild(final GameTestHelper helper) {
		for (final Block block : new Block[] {Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.DIRT, Blocks.SAND, Blocks.STONE}) {
			final int y = groundOn(helper, block);
			if (y != 0) {
				throw helper.assertionException("%s should be natural ground", block);
			}
		}
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void whatWasBuiltTakesNone(final GameTestHelper helper) {
		for (final Block block : new Block[] {Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.WATER}) {
			if (groundOn(helper, block) != Integer.MIN_VALUE) {
				throw helper.assertionException("%s shouldn't be natural ground", block);
			}
		}
		helper.succeed();
	}
}
