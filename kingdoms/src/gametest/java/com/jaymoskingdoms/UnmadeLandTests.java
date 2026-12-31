package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Game tests that looks at land which isn't made yet turn it down, without making it: that wait froze the server. */
public final class UnmadeLandTests {
	/** How far off (blocks) nothing in the tests ever loads. */
	private static final int FAR = 200_000;

	/** A chain's post, a room's floor and new ore all leave far land alone. */
	@GameTest
	public void farLandIsLeftUnmade(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(FAR, 0, FAR);
		helper.assertFalse(Loaded.made(level, far), "the far land was already there");
		helper.assertTrue(Shackles.stakeSpot(level, far) == null, "found a spot for a post in land not made");
		helper.assertFalse(Rooms.passable(level, far), "walked into land not made");
		helper.assertFalse(GroundChanges.settled(level, ChunkPos.containing(far)), "would lay ore in land not made");
		helper.assertFalse(Loaded.made(level, far), "looking at the far land made it");
		helper.succeed();
	}

	/** Where the land is there, the same looks still answer. */
	@GameTest
	public void loadedLandStillAnswers(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos at = new BlockPos(2, 3, 2);
		helper.assertTrue(Rooms.passable(level, helper.absolutePos(at)), "open air was no way through");
		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, 2, z), net.minecraft.world.level.block.Blocks.STONE);
			}
		}
		helper.assertTrue(Shackles.stakeSpot(level, helper.absolutePos(at)) != null, "no room for a post on open stone");
		helper.succeed();
	}
}
