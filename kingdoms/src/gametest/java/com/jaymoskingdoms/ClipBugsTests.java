package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;

/**
 * Andy's clips of 2026-12-29: a captive whose post is gone gets loose, and the future's people keep their own clothes.
 * In a batch of their own, so the other tests keep theirs.
 */
public final class ClipBugsTests {
	@GameTest(environment = "jaymoskingdoms-test:clip_bugs", maxTicks = 100)
	public void aCaptiveWhosePostIsGoneIsLoose(final GameTestHelper helper) {
		final BlockPos post = new BlockPos(2, 1, 2);
		helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
		helper.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
		helper.setBlock(post, Blocks.SPRUCE_FENCE);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
		player.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		player.setAttached(StoryHard.SHACKLE, new StoryHard.Shackle(at, -1));
		player.setAttached(Shackles.TETHER, new Shackles.Tether(helper.absolutePos(post), true));
		helper.runAfterDelay(30, () -> {
			if (!StoryHard.shackled(player)) {
				throw helper.assertionException("the captive got loose with the post still standing");
			}
			// (burnt: what the camp's fire leaves where the post was)
			helper.setBlock(post, Blocks.AIR);
		});
		helper.runAfterDelay(60, () -> {
			final boolean held = StoryHard.shackled(player), tied = player.hasAttached(Shackles.TETHER);
			player.discard();
			if (held || tied) {
				throw helper.assertionException("the post is gone: still shackled %s, still tied %s", held, tied);
			}
			helper.succeed();
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:clip_bugs")
	public void aSurvivorKeepsTheirOwnClothes(final GameTestHelper helper) {
		final Villager plain = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
		final Villager survivor = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(3, 1, 3));
		survivor.addTag(ZFighterFolk.SURVIVOR_TAG);
		if (Everyday.ownClothes(plain) || !Everyday.ownClothes(survivor)) {
			throw helper.assertionException("own clothes: a villager %s, a survivor %s", Everyday.ownClothes(plain), Everyday.ownClothes(survivor));
		}
		helper.succeed();
	}
}
