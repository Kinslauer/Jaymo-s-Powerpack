package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.util.GoalUtils;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/** Game tests that looks at land which isn't made yet turn it down, without making it: that wait froze the server. */
public final class UnmadeLandTests {
	/** How far off (blocks) nothing in the tests ever loads. */
	private static final int FAR = 200_000;

	/** A chain's post and new ore both leave far land alone. */
	@GameTest
	public void farLandIsLeftUnmade(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(FAR, 0, FAR);
		helper.assertFalse(Loaded.made(level, far), "the far land was already there");
		helper.assertTrue(Shackles.stakeSpot(level, far) == null, "found a spot for a post in land not made");
		helper.assertFalse(GroundChanges.settled(level, ChunkPos.containing(far)), "would lay ore in land not made");
		helper.assertFalse(Loaded.made(level, far), "looking at the far land made it");
		helper.succeed();
	}

	/** An animal sent along a path that ends in land not made sets off without that land being made for it. */
	@GameTest
	public void pathIntoUnmadeLand(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(FAR, 0, -FAR);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
		helper.assertFalse(Loaded.made(level, far), "the far land was already there");
		Path path = new Path(new ArrayList<>(List.of(new Node(cow.getBlockX() + 1, cow.getBlockY(), cow.getBlockZ()), new Node(far.getX(), far.getY(), far.getZ()))), far, true);
		cow.getNavigation().moveTo(path, 1.0);
		helper.assertFalse(Loaded.made(level, far), "setting off along the path made the land at its end");
		helper.succeed();
	}

	/** A path over a cauldron in land that is there still goes over its rim. */
	@GameTest
	public void loadedPathStillTrimmed(GameTestHelper helper) {
		BlockPos cauldron = new BlockPos(3, 2, 2);
		helper.setBlock(cauldron, Blocks.CAULDRON);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
		BlockPos at = helper.absolutePos(cauldron);
		Path path = new Path(new ArrayList<>(List.of(new Node(at.getX(), at.getY(), at.getZ()), new Node(at.getX() + 1, at.getY(), at.getZ()))), at.east(), true);
		cow.getNavigation().moveTo(path, 1.0);
		helper.assertTrue(path.getNode(0).y == at.getY() + 1, "the step into the cauldron wasn't lifted to its rim");
		helper.succeed();
	}

	/** A mob picks nowhere in land not made to walk to, and the land's kind, a grave and a pyre are looked for without making it. */
	@GameTest
	public void looksFarOffMakeNothing(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(-FAR, 0, FAR);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
		helper.assertFalse(Loaded.made(level, far), "the far land was already there");
		helper.assertFalse(GoalUtils.isOutsideLimits(cow.blockPosition(), cow), "where a mob stands counts as outside the world");
		helper.assertTrue(GoalUtils.isOutsideLimits(far, cow), "a mob may pick land not made to walk to");
		HomeLands.landsAt(level, far);
		helper.assertFalse(Undertakers.clear(level, far), "land not made was taken for clear ground");
		helper.assertTrue(Undertakers.spot(level, far) == null, "found a spot to burn a corpse in land not made");
		helper.assertFalse(Loaded.made(level, far), "looking at the far land made it");
		helper.succeed();
	}

	/** Where the land is there, the same looks still answer. */
	@GameTest
	public void loadedLandStillAnswers(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos at = new BlockPos(2, 3, 2);
		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
			}
		}
		helper.assertTrue(Shackles.stakeSpot(level, helper.absolutePos(at)) != null, "no room for a post on open stone");
		helper.succeed();
	}
}
