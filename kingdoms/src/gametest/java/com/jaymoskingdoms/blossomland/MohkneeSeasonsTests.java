package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.seas.Mohknee;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Mohknee's pink moss hillsides ({@link PinkMoss}) and its trees bare in winter ({@link WinterBoughs}). */
public final class MohkneeSeasonsTests {
	private static final String SPRING = "jaymoskingdoms-test:mohknee_spring", WINTER = "jaymoskingdoms-test:mohknee_winter";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static BlockState mossAfterATick(final GameTestHelper helper, final boolean flowering) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = new BlockPos(2, 2, 2);
		helper.setBlock(at.below(), Blocks.GRASS_BLOCK);
		helper.setBlock(at, BlossomWilds.PINK_MOSS.defaultBlockState().setValue(PinkMoss.FLOWERING, flowering));
		final BlockPos abs = helper.absolutePos(at);
		level.getBlockState(abs).randomTick(level, abs, level.getRandom());
		return level.getBlockState(abs);
	}

	@GameTest(environment = SPRING)
	public void pinkMossFlowersInSpring(final GameTestHelper helper) {
		check(helper, "spring".equals(KitchenCompat.season(helper.getLevel())), "it is spring, not %s", KitchenCompat.season(helper.getLevel()));
		check(helper, mossAfterATick(helper, false).getValue(PinkMoss.FLOWERING), "green moss comes into flower");
		helper.succeed();
	}

	@GameTest(environment = WINTER)
	public void pinkMossIsGreenInWinter(final GameTestHelper helper) {
		check(helper, "winter".equals(KitchenCompat.season(helper.getLevel())), "it is winter, not %s", KitchenCompat.season(helper.getLevel()));
		check(helper, !mossAfterATick(helper, true).getValue(PinkMoss.FLOWERING), "flowering moss goes green");
		helper.succeed();
	}

	@GameTest(environment = WINTER)
	public void treesStandBareTillSpring(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos log = new BlockPos(3, 1, 3), cherry = log.above().east(), maple = log.above().west(), placed = log.above().north();
		helper.setBlock(log, Blocks.CHERRY_LOG);
		helper.setBlock(cherry, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 2));
		helper.setBlock(maple, BlossomWilds.MAPLE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 2));
		helper.setBlock(placed, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
		final BlockPos c = helper.absolutePos(cherry), m = helper.absolutePos(maple), p = helper.absolutePos(placed);
		check(helper, !Mohknee.on(c.getX(), c.getZ()), "the test plot isn't on Mohknee");
		check(helper, level.getBlockState(c).isRandomlyTicking(), "a tree's own cherry leaves tick");
		level.getBlockState(c).randomTick(level, c, level.getRandom());
		check(helper, level.getBlockState(c).is(Blocks.CHERRY_LEAVES), "off Mohknee, they keep their leaves in winter");

		check(helper, WinterBoughs.turn(level.getBlockState(c), level, c, true) && WinterBoughs.turn(level.getBlockState(m), level, m, true), "they shed");
		check(helper, !WinterBoughs.turn(level.getBlockState(p), level, p, true), "leaves a player set down don't");
		final BlockState bare = level.getBlockState(c);
		check(helper, bare.is(BlossomWilds.WINTER_BOUGHS) && bare.getValue(WinterBoughs.TREE) == WinterBoughs.Tree.CHERRY && bare.getValue(LeavesBlock.DISTANCE) == 2,
			"bare cherry boughs, as far from the trunk: %s", bare);
		check(helper, level.getBlockState(m).getValue(WinterBoughs.TREE) == WinterBoughs.Tree.MAPLE, "and bare maple");
		check(helper, bare.getLightDampening() == 0, "that let the sun through");
		check(helper, !WinterBoughs.turn(bare, level, c, true), "already bare, nothing changes");

		check(helper, WinterBoughs.turn(bare, level, c, false) && WinterBoughs.turn(level.getBlockState(m), level, m, false), "in spring they leaf again");
		check(helper, level.getBlockState(c).is(Blocks.CHERRY_LEAVES) && level.getBlockState(c).getValue(LeavesBlock.DISTANCE) == 2, "as cherry, %s", level.getBlockState(c));
		check(helper, level.getBlockState(m).is(BlossomWilds.MAPLE_LEAVES) && !level.getBlockState(m).getValue(BlossomWilds.TurningLeaves.TURNED), "and green maple");
		helper.succeed();
	}

	@GameTest(environment = SPRING, structure = "jaymoskingdoms-test:wide", skyAccess = true)
	public void pinkMossCoversAHillside(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 24; x++) {
			for (int z = 0; z < 24; z++) {
				// a slope rising one block in every three toward the east, grass on top
				final int top = 1 + x / 3;
				for (int y = 0; y < top; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
				}
				helper.setBlock(new BlockPos(x, top, z), Blocks.GRASS_BLOCK);
			}
		}
		final BlockPos middle = helper.absolutePos(new BlockPos(12, 6, 12));
		final PinkMoss.Slopes slopes = new PinkMoss.Slopes();
		check(helper, slopes.place(level, level.getChunkSource().getGenerator(), level.getRandom(), middle), "moss is laid on the hillside");
		int laid = 0;
		for (final BlockPos p : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(23, 7, 23)))) {
			if (level.getBlockState(p).is(BlossomWilds.PINK_MOSS)) {
				laid++;
				check(helper, level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK), "each on the grass, not %s", level.getBlockState(p.below()));
			}
		}
		check(helper, laid >= 60, "a good patch of it, not %s", laid);

		for (int x = 0; x < 24; x++) {
			for (int z = 0; z < 24; z++) {
				for (int y = 1; y < 9; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
				helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
			}
		}
		check(helper, !slopes.place(level, level.getChunkSource().getGenerator(), level.getRandom(), helper.absolutePos(new BlockPos(12, 1, 12))), "and none on flat ground");
		helper.succeed();
	}
}
