package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game test for the far bank of the ford, where the dead rise: past the water, not on the crossing's stones in the middle of it. */
public final class SecondDefenceTests {
	@GameTest(skyAccess = true)
	public void theFarBankIsPastTheWater(final GameTestHelper helper) {
		// (the test room's roof would be the highest block everywhere)
		OpenSky.over(helper);
		// a river four wide (x 1 to 4) with a crossing of stones along z 3, and dry ground beyond it
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 1, z), x >= 1 && x <= 4 && z > 0 && z < 7 && z != 3 ? Blocks.WATER : Blocks.STONE);
			}
		}
		final BlockPos ford = helper.absolutePos(new BlockPos(1, 1, 3));
		final Vec3 away = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(2, 1, 3)).subtract(ford));
		final int bank = SecondDefence.farBank(helper.getLevel(), ford, away, 2);
		if (bank != 4) {
			throw helper.assertionException("the far bank was found %s blocks on, not 4", bank);
		}
		helper.succeed();
	}
}
