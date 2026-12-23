package com.jaymoskingdoms;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Game tests for where a seat may be raised ({@link SiteGround}) and how the land round its clearing is banked back
 * ({@link GrandSeats#bank}): Selcrest's seat cut in half by the castle raised beside it, out on the sea (2026-12-23).
 * Each lays its own ground in the test's 8 x 8 and looks no further than that.
 */
public final class SeatSiteTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Stone at y 0 and air over it across the test's ground. */
	private static void flat(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				for (int y = 1; y < 8; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
	}

	/** Why a seat 5 across in the middle of the test, floored on its ground, may not stand; null if it may. */
	private static String why(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos middle = helper.absolutePos(new BlockPos(3, 1, 3));
		return SiteGround.land(level, middle, 2, middle.getY(), 0, SiteGround.Need.WHOLE);
	}

	@GameTest(skyAccess = true)
	public void levelGroundTakesASeat(final GameTestHelper helper) {
		flat(helper);
		final String why = why(helper);
		check(helper, why == null, "level stone should take a seat: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void waterOverTheFloorTurnsASiteDown(final GameTestHelper helper) {
		flat(helper);
		// a pool lying level with the floor, walled round: it would run in over the cleared floor
		for (int x = 4; x <= 6; x++) {
			for (int z = 4; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 1, z), x == 5 && z == 5 ? Blocks.WATER : Blocks.STONE);
			}
		}
		final String why = why(helper);
		check(helper, why != null && why.startsWith("water stands over its floor"), "water at the floor: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void theSeaTurnsASiteDown(final GameTestHelper helper) {
		flat(helper);
		// water under the floor: no flood, but a seat isn't built out on the water
		for (int x = 0; x < 8; x++) {
			for (int z = 4; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
			}
		}
		final String why = why(helper);
		check(helper, why != null && why.endsWith("% water"), "a site half out on the water: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void builtGroundTurnsASiteDown(final GameTestHelper helper) {
		flat(helper);
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 0, 2), Blocks.STONE_BRICKS);
		}
		final String why = why(helper);
		check(helper, why != null && why.endsWith("% built on"), "a paved yard: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aSeatThatMustStandStillCutsNoBuilding(final GameTestHelper helper) {
		flat(helper);
		final ServerLevel level = helper.getLevel();
		final BlockPos middle = helper.absolutePos(new BlockPos(3, 1, 3));
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 0, 6), Blocks.WATER);
		}
		String why = SiteGround.land(level, middle, 2, middle.getY(), 0, SiteGround.Need.NOTHING_BUILT);
		check(helper, why == null, "by the water, if it must: %s", why);
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 0, 2), Blocks.STONE_BRICKS);
		}
		why = SiteGround.land(level, middle, 2, middle.getY(), 0, SiteGround.Need.NOTHING_BUILT);
		check(helper, why != null && why.endsWith("% built on"), "never over a building: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aHillTurnsASiteDownAndATreeDoesNot(final GameTestHelper helper) {
		flat(helper);
		// a tree as tall as the test on the ground: its ground is level, so the site stands
		for (int y = 1; y < 8; y++) {
			helper.setBlock(new BlockPos(5, y, 5), Blocks.OAK_LOG);
		}
		String why = why(helper);
		check(helper, why == null, "a tree is cleared, not a hill: %s", why);
		for (int y = 1; y < 8; y++) {
			helper.setBlock(new BlockPos(5, y, 5), Blocks.AIR);
		}
		// a knoll of earth higher than may be cut away
		for (int y = 1; y < 8; y++) {
			helper.setBlock(new BlockPos(1, y, 1), Blocks.DIRT);
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos middle = helper.absolutePos(new BlockPos(3, 1, 3));
		// (the test is 8 high: the floor is put 2 under its ground, so the knoll's top stands 8 over it)
		why = SiteGround.land(level, middle, 2, middle.getY() - 2, 0, SiteGround.Need.WHOLE);
		check(helper, why != null && why.startsWith("a hill would be cut away"), "a knoll 8 over the floor: %s", why);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void cutLandIsBankedBackAndBuildingsAreLeft(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		// a dirt hill up to y 6 across the test, a plank post standing in it
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 8; y++) {
					helper.setBlock(new BlockPos(x, y, z), y <= 6 ? Blocks.DIRT : Blocks.AIR);
				}
			}
		}
		helper.setBlock(new BlockPos(6, 4, 6), Blocks.OAK_PLANKS);
		// cleared from y 1 up over 3..4 x 3..4, banked back 3 round it
		final BlockPos a = helper.absolutePos(new BlockPos(3, 1, 3)), b = helper.absolutePos(new BlockPos(4, 6, 4));
		final BoundingBox box = BoundingBox.fromCorners(a, b);
		GrandSeats.clear(level, List.of(box), a.getY(), box.maxY(), 3);
		check(helper, helper.getBlockState(new BlockPos(3, 1, 3)).isAir(), "the clearing is cleared from its floor");
		check(helper, helper.getBlockState(new BlockPos(3, 0, 3)).is(Blocks.DIRT), "under the floor is left");
		// a block out: cut down to the floor's height plus one, no more
		check(helper, helper.getBlockState(new BlockPos(2, 1, 3)).is(Blocks.DIRT), "one out, the floor's own height stands");
		check(helper, helper.getBlockState(new BlockPos(2, 2, 3)).isAir(), "one out, cut down to one over the floor");
		// three out: three over the floor stand, the rest is cut
		check(helper, helper.getBlockState(new BlockPos(0, 3, 3)).is(Blocks.DIRT), "three out, three over the floor stand");
		check(helper, helper.getBlockState(new BlockPos(0, 4, 3)).isAir(), "three out, the hill over it is cut");
		// the post (two out) is never cut, nor the ground under it
		check(helper, helper.getBlockState(new BlockPos(6, 4, 6)).is(Blocks.OAK_PLANKS), "what was built stays");
		check(helper, helper.getBlockState(new BlockPos(6, 3, 6)).is(Blocks.DIRT), "and the ground under it");
		check(helper, helper.getBlockState(new BlockPos(6, 5, 6)).isAir(), "the hill over it is cut: %s", helper.getBlockState(new BlockPos(6, 5, 6)));
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aStreetIsOpenGroundAndAHouseIsNot(final GameTestHelper helper) {
		check(helper, SiteGround.open("minecraft:village/plains/streets/straight_01"), "a village street");
		check(helper, SiteGround.open("jaymoskingdoms:castle/terrain_01"), "a castle's earth");
		check(helper, !SiteGround.open("epic_structures:village/plains/town_centers/plains_fountain_01"), "a town's seat");
		check(helper, !SiteGround.open("minecraft:village/plains/houses/plains_armorer_house_1"), "a house");
		helper.succeed();
	}
}
