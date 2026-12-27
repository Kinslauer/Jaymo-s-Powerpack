package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** What a Druid with Chronokinesis walks through and over ({@link WoodWalk}), more than any Druid does. */
public final class TimeWalkTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static boolean stepped(final GameTestHelper helper, final Block block) {
		final BlockPos at = new BlockPos(2, 2, 2);
		helper.setBlock(at, block);
		final BlockPos there = helper.absolutePos(at);
		final boolean stepped = WoodWalk.steppedBack(helper.getLevel(), there, helper.getLevel().getBlockState(there));
		helper.setBlock(at, Blocks.AIR);
		return stepped;
	}

	@GameTest
	public void anythingBuiltButNotWhatHoldsSomething(final GameTestHelper helper) {
		check(helper, stepped(helper, Blocks.STONE_BRICKS) && stepped(helper, Blocks.IRON_BLOCK) && stepped(helper, Blocks.GLASS), "walls, iron and glass open");
		check(helper, !stepped(helper, Blocks.CHEST), "a chest stays shut");
		check(helper, !stepped(helper, Blocks.BEDROCK), "so does bedrock");
		check(helper, !stepped(helper, Blocks.WATER), "and water is bridged, not opened");
		helper.succeed();
	}

	@GameTest
	public void onlyADeepDropIsBridged(final GameTestHelper helper) {
		final BlockPos top = new BlockPos(3, 6, 3);
		for (int y = 1; y <= 6; y++) {
			helper.setBlock(new BlockPos(3, y, 3), Blocks.AIR);
		}
		helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
		check(helper, !WoodWalk.gap(helper.getLevel(), helper.absolutePos(top)), "a slope is walked down");
		helper.setBlock(new BlockPos(3, 4, 3), Blocks.AIR);
		check(helper, WoodWalk.gap(helper.getLevel(), helper.absolutePos(top)), "a drop is bridged");
		helper.succeed();
	}
}
