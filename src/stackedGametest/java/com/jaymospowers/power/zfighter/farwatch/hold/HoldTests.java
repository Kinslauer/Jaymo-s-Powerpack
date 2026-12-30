package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Spot;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Stuff;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The Farwatch's hold, whose world only a server with every dimension of ours has. */
public final class HoldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Every kind of stuff has a block of its own, all of it is laid, and what it cost. */
	@GameTest(maxTicks = 400)
	public void theHoldStands(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		check(helper, hold != null, "its world should be there");
		final long began = System.nanoTime();
		final HoldPlan plan = HoldLand.plan();
		final long drawn = System.nanoTime();
		int chunks = 0;
		for (int x = -HoldPlan.X >> 4; x <= HoldPlan.X >> 4; x++) {
			for (int z = -HoldPlan.Z >> 4; z <= HoldPlan.Z >> 4; z++) {
				hold.getChunk(x, z);
				chunks++;
			}
		}
		JaymosPowers.LOGGER.info("The Farwatch's hold: drawn in {} ms, {} chunks laid in {} ms", (drawn - began) / 1000000, chunks, (System.nanoTime() - drawn) / 1000000);
		final Map<Stuff, BlockPos> one = new LinkedHashMap<>();
		int wrong = 0;
		for (int y = HoldPlan.LOW; y <= HoldPlan.HIGH; y += 3) {
			for (int z = -HoldPlan.Z; z <= HoldPlan.Z; z++) {
				for (int x = -HoldPlan.X; x <= HoldPlan.X; x += 2) {
					final Stuff stuff = plan.at(x, y, z);
					if (stuff != Stuff.AIR) {
						one.putIfAbsent(stuff, FarwatchHold.pos(x, y, z));
						wrong += hold.getBlockState(FarwatchHold.pos(x, y, z)) == HoldLand.state(plan, x, y, z) ? 0 : 1;
					}
				}
			}
		}
		check(helper, wrong == 0, "%s blocks aren't what the plan says", wrong);
		one.forEach((stuff, at) -> check(helper, !hold.getBlockState(at).isAir(), "%s has no block (at %s)", stuff, at));
		final BlockState core = hold.getBlockState(FarwatchHold.pos(0, 1, 0));
		check(helper, core == HoldLand.state(plan, 0, 1, 0), "the core should be in the middle of the table, there's %s", core);
		check(helper, hold.getBlockEntity(FarwatchHold.pos(0, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z)) != null && hold.getBlockState(FarwatchHold.pos(0, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z)).is(Blocks.BELL),
			"the garden's bell should be whole");
		helper.succeed();
	}

	/** Everywhere somebody is put has a floor, room to stand, and light. */
	@GameTest(maxTicks = 400)
	public void everyPlaceCanBeStoodIn(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		check(helper, hold != null, "its world should be there");
		final Map<String, Spot> spots = new LinkedHashMap<>();
		spots.put("the door", HoldPlan.door());
		spots.put("the bunks", HoldPlan.bunks());
		for (int i = 0; i < 4; i++) {
			spots.put("pad " + i, HoldPlan.pad(i));
			spots.put("bunk " + i, HoldPlan.bunk(i));
			spots.put("own room " + i, HoldPlan.own(i));
		}
		for (int i = 0; i < HoldPlan.DOORS_SIDE * 2; i++) {
			spots.put("way " + i, HoldPlan.way(i));
		}
		for (int i = 0; i < HoldPlan.cells(); i++) {
			spots.put("cell " + i, HoldPlan.cell(i));
		}
		spots.forEach((name, spot) -> {
			final BlockPos at = BlockPos.containing(FarwatchHold.at(spot));
			hold.getChunkAt(at);
			check(helper, hold.getBlockState(at.below()).isFaceSturdy(hold, at.below(), net.minecraft.core.Direction.UP), "%s has no floor at %s", name, at);
			check(helper, hold.getBlockState(at).getCollisionShape(hold, at).isEmpty() && hold.getBlockState(at.above()).getCollisionShape(hold, at.above()).isEmpty(), "%s has no room at %s", name, at);
		});
		helper.runAfterDelay(60, () -> {
			spots.forEach((name, spot) -> {
				final BlockPos at = BlockPos.containing(FarwatchHold.at(spot));
				hold.getChunkAt(at);
				check(helper, hold.getBrightness(LightLayer.BLOCK, at) > 0, "%s is dark, at %s", name, at);
			});
			helper.succeed();
		});
	}
}
