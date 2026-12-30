package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Swinging into a wall ({@link WebSmash}): glass breaks for a slinger, nothing else does, and a hard wall cracks. */
public final class WebSmashTests {
	private static final Vec3 FAST = new Vec3(0.0, 0.0, 1.6);

	/** A wall two blocks ahead of the slinger, one of {@code of} and one of stone beside it; the blocks as they are in the world. */
	private static List<BlockPos> wall(GameTestHelper helper, Block of) {
		List<BlockPos> wall = new ArrayList<>();
		for (int x = 3; x <= 5; x++) {
			for (int y = 1; y <= 3; y++) {
				BlockPos at = new BlockPos(x, y, 4);
				helper.setBlock(at, x == 5 ? Blocks.STONE : of);
				wall.add(helper.absolutePos(at));
			}
		}
		return wall;
	}

	@GameTest
	public void glassBreaksAndStoneHolds(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		List<BlockPos> wall = wall(helper, Blocks.GLASS);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		int broken = WebSmash.through(player, wall, FAST);
		helper.assertTrue(broken == 6, "the six panes of glass break, not the stone: " + broken);
		for (int i = 0; i < wall.size(); i++) {
			// (the stone went in last: the column at x 5)
			net.minecraft.world.level.block.state.BlockState there = helper.getLevel().getBlockState(wall.get(i));
			helper.assertTrue(i < 6 ? there.isAir() : there.is(Blocks.STONE), "glass gone, stone there: " + i + " is " + there);
		}
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void onlySomebodyWhoSwingsBreaksIt(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		List<BlockPos> wall = wall(helper, Blocks.GLASS);
		ServerPlayer player = PowerFightTests.holder(helper, "wind", ItemStack.EMPTY);
		helper.assertTrue(WebSmash.through(player, wall, FAST) == 0, "no web, no way through");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void farOffGlassHolds(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		List<BlockPos> wall = wall(helper, Blocks.GLASS);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		player.snapTo(player.getX(), player.getY() + 20.0, player.getZ(), 0.0F, 0.0F);
		helper.assertTrue(WebSmash.through(player, wall, FAST) == 0, "nothing out of reach breaks");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void aHardWallCracks(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		List<BlockPos> wall = wall(helper, Blocks.STONE);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		player.snapTo(player.getX(), player.getY(), player.getZ() + 1.0, 0.0F, 0.0F);
		helper.assertTrue(!WebSmash.wall(player, new Vec3(0.0, 0.0, 0.5)), "a slow bump leaves no mark");
		helper.assertTrue(WebSmash.wall(player, FAST), "a fast one cracks it");
		helper.assertTrue(!WebSmash.wall(player, FAST), "not twice in one hit");
		for (BlockPos pos : wall) {
			helper.assertTrue(!helper.getLevel().getBlockState(pos).isAir(), "and it stands");
		}
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
