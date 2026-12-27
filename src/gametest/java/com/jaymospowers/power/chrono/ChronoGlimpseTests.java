package com.jaymospowers.power.chrono;

import com.jaymospowers.power.chrono.ChronoGlimpse.View;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;

/** What the wormhole's window is told of the land it looks out on ({@link ChronoGlimpse#read}). */
public final class ChronoGlimpseTests {
	private static final int MIDDLE = ChronoGlimpse.SIZE / 2;

	private static void check(GameTestHelper helper, boolean right, String what, Object... with) {
		if (!right) {
			throw helper.assertionException(String.format(what, with));
		}
	}

	private static void column(View view, GameTestHelper helper, int i, int top, int floor, MapColor topColour, MapColor floorColour) {
		int at = MIDDLE + i;
		check(helper, view.top(at, MIDDLE) == top && view.floor(at, MIDDLE) == floor, "column %s should run from %s to %s, not %s to %s", i, floor, top,
			view.floor(at, MIDDLE), view.top(at, MIDDLE));
		check(helper, view.colour(at, MIDDLE, false) == topColour.id && view.colour(at, MIDDLE, true) == floorColour.id, "column %s has the wrong colours", i);
	}

	private static void put(GameTestHelper helper, Block block, int x, int y) {
		helper.setBlock(new BlockPos(x, y, 2), block);
	}

	/** Under open sky: a test gets a barrier roof otherwise, and the window would take it for a room. */
	@GameTest(skyAccess = true)
	public void theWindowShowsTreesAndWallsInTheOpen(GameTestHelper helper) {
		for (int x = 1; x <= 4; x++) {
			put(helper, Blocks.STONE, x, 1);
		}
		put(helper, Blocks.GOLD_BLOCK, 2, 2);
		put(helper, Blocks.OAK_LEAVES, 3, 5);
		View view = ChronoGlimpse.read(helper.getLevel(), helper.absolutePos(new BlockPos(1, 2, 2)), 0.0F);
		column(view, helper, 0, -1, -1, MapColor.STONE, MapColor.STONE);
		column(view, helper, 1, 0, 0, MapColor.GOLD, MapColor.GOLD);
		column(view, helper, 2, 3, -1, MapColor.PLANT, MapColor.STONE);
		helper.succeed();
	}

	@GameTest
	public void theWindowShowsARoomFromInside(GameTestHelper helper) {
		for (int x = 1; x <= 3; x++) {
			put(helper, Blocks.STONE, x, 1);
			put(helper, Blocks.STONE, x, 9);
		}
		for (int y = 2; y < 9; y++) {
			put(helper, Blocks.GOLD_BLOCK, 3, y);
		}
		View view = ChronoGlimpse.read(helper.getLevel(), helper.absolutePos(new BlockPos(1, 2, 2)), 0.0F);
		column(view, helper, 1, -1, -1, MapColor.STONE, MapColor.STONE);
		check(helper, view.floor(MIDDLE + 2, MIDDLE) > 4 && view.colour(MIDDLE + 2, MIDDLE, false) == MapColor.GOLD.id, "the wall should stand over the eye");
		helper.succeed();
	}
}
