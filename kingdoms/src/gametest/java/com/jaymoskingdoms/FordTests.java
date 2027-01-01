package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** Game tests for the crossing below the Keep: walked dry from bank to bank with the river running under it, a new one and an old one mended. */
public final class FordTests {
	@GameTest(maxTicks = 60)
	public void theFordIsWalkedDry(final GameTestHelper helper) {
		cross(helper, false);
	}

	@GameTest(maxTicks = 60)
	public void anOldFordIsMended(final GameTestHelper helper) {
		cross(helper, true);
	}

	private static void cross(final GameTestHelper helper, final boolean old) {
		// a stone basin with four deep of water in it, or the old bed of gravel across it, one under the surface
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 6; y++) {
					final boolean water = y > 1 && x > 0 && x < 7 && z > 0 && z < 7;
					helper.setBlock(new BlockPos(x, y, z), !water ? Blocks.STONE : old && y < 5 && z >= 2 && z <= 4 ? Blocks.GRAVEL : Blocks.WATER);
				}
			}
		}
		final BlockPos from = helper.absolutePos(new BlockPos(1, 5, 3)), on = helper.absolutePos(new BlockPos(2, 5, 3)).subtract(from);
		Ford.crossing(helper.getLevel(), from, Direction.getApproximateNearest(on.getX(), 0, on.getZ()), helper.getLevel().getRandom(), old);
		helper.runAfterDelay(30, () -> {
			for (int x = 1; x < 7; x++) {
				for (int z = 2; z <= 4; z++) {
					final boolean pier = x == 1 || x == 5;
					for (int y = 2; y < 6; y++) {
						final BlockPos at = helper.absolutePos(new BlockPos(x, y, z));
						final boolean solid = !helper.getLevel().getBlockState(at).getCollisionShape(helper.getLevel(), at).isEmpty();
						if (solid != (y == 5 || pier)) {
							throw helper.assertionException("the crossing has %s at %s %s %s", helper.getLevel().getBlockState(at), x, y, z);
						}
					}
				}
			}
			helper.succeed();
		});
	}
}
