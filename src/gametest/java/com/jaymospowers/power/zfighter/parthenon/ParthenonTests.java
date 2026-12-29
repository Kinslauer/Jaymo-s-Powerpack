package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.power.zfighter.SpaceFlight;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/** The Parthenon: where it hangs, how it goes from world to world, and the land it drains and gives back. */
public final class ParthenonTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void hangsOffTheWorldItHolds(final GameTestHelper helper) {
		for (final int world : Parthenon.WORLDS) {
			final Parthenon.Star coming = Parthenon.Star.QUIET.over(world, 0.4), holds = coming.held(1000);
			check(helper, !coming.holds() && coming.near() == 0.0F && holds.holds() && holds.near() == 1.0F, "over %s it should come in first and then hold", world);
			final Vec3 target = SpaceFlight.centre(world);
			final double off = Parthenon.centre(holds).distanceTo(target) - SpaceFlight.size(world) - holds.radius();
			check(helper, Math.abs(off - Parthenon.GAP) < 0.01, "over world %s it should hang %s off, hangs %s", world, Parthenon.GAP, off);
			check(helper, Parthenon.centre(coming).distanceTo(target) > Parthenon.FROM, "it should be far off when it's first seen");
			check(helper, Parthenon.halfWidth(holds) > 5.0 * Parthenon.halfWidth(coming), "it should be far wider in the sky once it has hold");
		}
		helper.succeed();
	}

	@GameTest
	public void growsWithEveryWorldAndStartsAgainSmall(final GameTestHelper helper) {
		Parthenon.Star star = Parthenon.Star.QUIET;
		for (final int world : Parthenon.WORLDS) {
			final double was = star.radius();
			star = star.over(world, 0.0).held(Parthenon.HOLD).onward(100);
			check(helper, !star.on() && star.radius() > was, "it should let go of %s and be bigger", world);
		}
		check(helper, star.had() == (1 << Parthenon.WORLDS.length) - 1, "it should have had them all, has %s", star.had());
		check(helper, star.gone(5).radius() == Parthenon.RADIUS && star.gone(5).had() == 0, "gone, it should start again from small");
		check(helper, Parthenon.Star.QUIET.over(1, 0.0).held(Parthenon.HOLD - 1).day() == Parthenon.HOLD_DAYS, "its last day should be the last");
		helper.succeed();
	}

	@GameTest
	public void theLandGoesGreyInPatchesAndAllOfIt(final GameTestHelper helper) {
		int third = 0;
		final int all = 128 * 128;
		for (int x = 0; x < 128; x++) {
			for (int z = 0; z < 128; z++) {
				final int goes = GreyLand.goes(x - 64, z - 64);
				check(helper, goes >= 1 && goes <= GreyLand.STEPS, "every place should go at some step, one goes at %s", goes);
				third += goes <= GreyLand.STEPS / 2 ? 1 : 0;
			}
		}
		check(helper, third > all / 4 && third < all * 3 / 4, "about half should be grey halfway through, %s of %s are", third, all);
		check(helper, GreyLand.step(0.0F) == 0 && GreyLand.step(1.0F) == GreyLand.STEPS, "none at first and all at the last");
		helper.succeed();
	}

	/** Grass with flowers, a tree's leaves, and a hut's floor in the middle: all grey but the hut and its yard, then all as it was. */
	@GameTest
	public void theLandIsGivenBackAsItWas(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final int cx = 1400, cz = 1400, x0 = cx * 16, z0 = cz * 16, y = 120;
		final LevelChunk chunk = level.getChunk(cx, cz);
		for (int i = 0; i < 256; i++) {
			final BlockPos at = new BlockPos(x0 + (i & 15), y, z0 + (i >> 4));
			level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (i % 5 == 0) {
				level.setBlock(at.above(), Blocks.DANDELION.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		final BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);
		level.setBlock(new BlockPos(x0 + 2, y + 5, z0 + 2), leaves, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		final BlockPos hut = new BlockPos(x0 + 8, y + 1, z0 + 8);
		level.setBlock(hut, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
		final BlockState[] before = new BlockState[256 * 8];
		for (int i = 0; i < before.length; i++) {
			before[i] = level.getBlockState(new BlockPos(x0 + (i & 15), y + (i >> 8), z0 + (i >> 4 & 15)));
		}
		GreyLand.bring(level, chunk, GreyLand.STEPS / 2);
		GreyLand.bring(level, chunk, GreyLand.STEPS);
		int spent = 0;
		for (int i = 0; i < 256; i++) {
			spent += GreyLand.spent(level, new BlockPos(x0 + (i & 15), y, z0 + (i >> 4))) ? 1 : 0;
		}
		check(helper, spent > 200, "nearly all of it should be grey, only %s of 256 are", spent);
		check(helper, level.getBlockState(hut).is(Blocks.OAK_PLANKS) && level.getBlockState(hut.below()).is(Blocks.GRASS_BLOCK) && level.getBlockState(hut.offset(GreyLand.ROOM, -1, 0)).is(Blocks.GRASS_BLOCK),
			"the hut and the ground round it should be left alone");
		check(helper, level.getBlockState(new BlockPos(x0 + 2, y + 5, z0 + 2)).isAir() && level.getBlockState(new BlockPos(x0, y + 1, z0)).isAir(), "its leaves and flowers should be gone");
		GreyLand.bring(level, chunk, GreyLand.STEPS / 3);
		GreyLand.bring(level, chunk, 0);
		for (int i = 0; i < before.length; i++) {
			final BlockPos at = new BlockPos(x0 + (i & 15), y + (i >> 8), z0 + (i >> 4 & 15));
			check(helper, level.getBlockState(at) == before[i], "it should be as it was at %s: %s, not %s", at, before[i], level.getBlockState(at));
		}
		check(helper, !chunk.hasAttached(GreyLand.DRAINED), "nothing should be kept once it's all back");
		helper.succeed();
	}
}
