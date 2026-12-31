package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.blasts.Strikes;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Andy's destruction picks (2026-12-23): a player's blast on a realm is weighed as a crime by how much broke, counts as a
 * disaster when it is great ({@link Strikes}), and a castle seat is written down so its masons can lay back what a strike
 * broke of it ({@link SeatPlans}).
 */
public final class StrikeTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aStrikeIsWeighedByWhatBroke(final GameTestHelper helper) {
		check(helper, Strikes.weight(Strikes.LEAST) == Theft.Weight.LIGHT, "a few blocks are a light crime");
		check(helper, Strikes.weight(Strikes.MEDIUM_AT) == Theft.Weight.MEDIUM, "a house's worth is a middling one");
		check(helper, Strikes.weight(Strikes.HEAVY_AT) == Theft.Weight.HEAVY, "a street's worth is heavy");
		check(helper, !Strikes.great(Strikes.GREAT_BLOCKS - 1, 0, false), "under the mark, no disaster");
		check(helper, Strikes.great(Strikes.GREAT_BLOCKS, 0, false), "a great many blocks are a disaster");
		check(helper, Strikes.great(Strikes.LEAST, Strikes.GREAT_DEATHS, false), "enough dead are a disaster");
		check(helper, Strikes.great(Strikes.GREAT_SEAT, 0, true), "less, broken out of the seat, is one too");
		check(helper, !Strikes.great(Strikes.GREAT_SEAT, 0, false), "as much elsewhere isn't");
		check(helper, Strikes.magnitude(Strikes.GREAT_BLOCKS, 0) == Strikes.MAGNITUDE, "a plain great strike (got %s)", Strikes.magnitude(Strikes.GREAT_BLOCKS, 0));
		check(helper, Strikes.magnitude(100_000, 100) == Strikes.MAGNITUDE_MOST, "never past the most (got %s)", Strikes.magnitude(100_000, 100));
		check(helper, Theft.Crime.WRECKING.weight == Theft.Weight.MEDIUM, "wrecking is its own crime");
		helper.succeed();
	}

	@GameTest
	public void aSeatsPlanKnowsWhatABlastTookFromIt(final GameTestHelper helper) {
		// a little keep: a stone floor and a wall of bricks, three high
		for (int x = 0; x < 6; x++) {
			for (int z = 0; z < 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
			for (int y = 1; y < 4; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.STONE_BRICKS);
			}
		}
		final BlockPos a = helper.absolutePos(new BlockPos(0, 0, 0)), b = helper.absolutePos(new BlockPos(5, 3, 5));
		final BoundingBox box = BoundingBox.fromCorners(a, b);
		final SeatPlans.Plan plan = SeatPlans.read(helper.getLevel(), box);
		check(helper, plan != null, "the seat is written down");
		check(helper, plan.blocks().length == 36 + 18, "every block of it (got %s)", plan.blocks().length);
		check(helper, plan.palette().size() == 2, "two kinds (got %s)", plan.palette().size());

		// a blast takes two bricks near one end and one far off; the far one is out of the blast's reach
		helper.setBlock(new BlockPos(0, 2, 0), Blocks.AIR);
		helper.setBlock(new BlockPos(1, 2, 0), Blocks.AIR);
		helper.setBlock(new BlockPos(5, 2, 0), Blocks.AIR);
		final BlockPos at = helper.absolutePos(new BlockPos(0, 2, 0));
		final Map<Long, BlockState> broken = SeatPlans.broken(helper.getLevel(), plan, List.of(new double[] {at.getX() + 0.5, at.getZ() + 0.5, 2.0}));
		check(helper, broken.size() == 2, "the two in its reach are missed (got %s)", broken.size());
		check(helper, broken.get(at.asLong()) != null && broken.get(at.asLong()).is(Blocks.STONE_BRICKS), "as the bricks they were");
		check(helper, !broken.containsKey(helper.absolutePos(new BlockPos(5, 2, 0)).asLong()), "the far one is another blast's");
		helper.succeed();
	}
}
