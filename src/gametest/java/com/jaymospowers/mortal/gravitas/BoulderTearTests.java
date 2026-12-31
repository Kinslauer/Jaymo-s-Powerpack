package com.jaymospowers.mortal.gravitas;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Tearing a boulder out ({@link Boulders#tear}) at the least strength (Andy, 2026-12-30: "it tears unreliably, and seemingly doesnt
 * grab stone"): stone comes from the first day, the block looked at is the one that comes, and grass on top means the ground under it.
 */
public final class BoulderTearTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer tearer(final GameTestHelper helper) {
		for (int x = 0; x < 6; x++) {
			for (int z = 0; z < 6; z++) {
				helper.setBlock(x, 0, z, Blocks.DIRT);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 30.0F);
		return player;
	}

	private static BlockHitResult on(final GameTestHelper helper, final BlockPos relative) {
		final BlockPos pos = helper.absolutePos(relative);
		return new BlockHitResult(Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0), Direction.UP, pos, false);
	}

	private static void done(final GameTestHelper helper, final ServerPlayer player) {
		Boulders.drop(player);
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	@GameTest
	public void stoneComesFromTheFirstDay(final GameTestHelper helper) {
		final ServerPlayer player = tearer(helper);
		final BlockPos stone = new BlockPos(1, 1, 3);
		helper.setBlock(stone, Blocks.STONE);
		check(helper, Boulders.tear(player, GravitasKit.LEAST, on(helper, stone)), "stone should tear at the least strength");
		check(helper, helper.getBlockState(stone).isAir(), "and the stone looked at should be the block that came, not %s", helper.getBlockState(stone));
		done(helper, player);
	}

	@GameTest
	public void obsidianIsTooHardYet(final GameTestHelper helper) {
		final ServerPlayer player = tearer(helper);
		final BlockPos obsidian = new BlockPos(1, 1, 3);
		helper.setBlock(obsidian, Blocks.OBSIDIAN);
		check(helper, !Boulders.tear(player, GravitasKit.LEAST, on(helper, obsidian)), "obsidian shouldn't tear at the least strength");
		check(helper, helper.getBlockState(obsidian).is(Blocks.OBSIDIAN) && helper.getBlockState(new BlockPos(1, 0, 3)).is(Blocks.DIRT),
			"and nothing round it should come in its place");
		done(helper, player);
	}

	@GameTest
	public void grassOnTopMeansTheGroundUnderIt(final GameTestHelper helper) {
		final ServerPlayer player = tearer(helper);
		final BlockPos ground = new BlockPos(1, 1, 3);
		helper.setBlock(ground, Blocks.GRASS_BLOCK);
		helper.setBlock(ground.above(), Blocks.SHORT_GRASS);
		check(helper, Boulders.tear(player, GravitasKit.LEAST, on(helper, ground.above())), "the crosshair on short grass should tear the ground under it");
		check(helper, helper.getBlockState(ground).isAir(), "the grass block should be gone, not %s", helper.getBlockState(ground));
		done(helper, player);
	}
}
