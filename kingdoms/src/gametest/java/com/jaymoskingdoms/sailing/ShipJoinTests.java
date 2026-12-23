package com.jaymoskingdoms.sailing;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;

/**
 * Andy (2026-12-23), of Towns and Towers' pillager ship: a helm set on her and "she did not bail". Her sails and spars
 * touched the rest of her only at a corner, so they stayed in the world when she cast off and held her where she lay. A
 * block touching her only at an edge or a corner is hers ({@link Ship#AROUND}), but never the ground ({@link Ship#cornerPart}).
 */
public final class ShipJoinTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 20)
	public void aSailTouchingHerOnlyAtACornerIsHers(final GameTestHelper helper) {
		// a deck of planks, x 2 to 5 at z 3, y 2; her helm on it (kept off the test's walls: a barrier is land to her)
		for (int x = 2; x <= 5; x++) {
			helper.setBlock(new BlockPos(x, 2, 3), Blocks.OAK_PLANKS);
		}
		helper.setBlock(new BlockPos(3, 3, 3), Sailing.HELM.defaultBlockState().setValue(HelmBlock.FACING, Direction.EAST));
		// a sail touching her only at an edge (over x 5's corner) and another only at a corner, and its own sail beyond that
		helper.setBlock(new BlockPos(6, 3, 3), Blocks.WOOL.pick(DyeColor.WHITE));
		helper.setBlock(new BlockPos(6, 3, 4), Blocks.OAK_PLANKS);
		helper.setBlock(new BlockPos(1, 3, 4), Blocks.WOOL.pick(DyeColor.WHITE));
		helper.setBlock(new BlockPos(1, 4, 4), Blocks.WOOL.pick(DyeColor.WHITE));
		// the ground touching her only at a corner
		helper.setBlock(new BlockPos(1, 1, 2), Blocks.STONE);
		final Object found = Ship.joined(helper.getLevel(), helper.absolutePos(new BlockPos(3, 3, 3)), false, null);
		check(helper, found instanceof List<?>, "she's found (%s)", found);
		final List<?> all = (List<?>) found;
		check(helper, all.contains(helper.absolutePos(new BlockPos(6, 3, 3))), "the sail over her end's edge is hers");
		check(helper, all.contains(helper.absolutePos(new BlockPos(6, 3, 4))), "the spar at her corner is hers");
		check(helper, all.contains(helper.absolutePos(new BlockPos(1, 3, 4))), "the sail at her other corner is hers");
		check(helper, all.contains(helper.absolutePos(new BlockPos(1, 4, 4))), "and the sail joined to it");
		check(helper, !all.contains(helper.absolutePos(new BlockPos(1, 1, 2))), "the stone at her corner isn't hers");
		check(helper, all.size() == 9, "she's her deck, her helm, two sails, a spar and the sail beyond (%s blocks)", all.size());
		helper.succeed();
	}
}
