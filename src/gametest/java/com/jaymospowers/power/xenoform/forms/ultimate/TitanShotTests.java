package com.jaymospowers.power.xenoform.forms.ultimate;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** What Titan's packed shot goes through ({@link Titan}). */
public final class TitanShotTests {
	private static boolean through(GameTestHelper helper, ServerPlayer player, Block block) {
		BlockPos at = new BlockPos(2, 3, 2);
		helper.setBlock(at, block);
		boolean through = Titan.breakable(player, helper.absolutePos(at));
		helper.setBlock(at, Blocks.AIR);
		return through;
	}

	@GameTest
	public void wallsButNotWhatHoldsSomething(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "xenoform", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		boolean walls = through(helper, player, Blocks.STONE_BRICKS) && through(helper, player, Blocks.OAK_PLANKS);
		boolean held = through(helper, player, Blocks.CHEST) || through(helper, player, Blocks.OBSIDIAN) || through(helper, player, Blocks.WATER);
		PowerFightTests.gone(helper, player);
		if (!walls || held) {
			throw helper.assertionException("through walls (%s), and not a chest, obsidian or water (%s)", walls, held);
		}
		helper.succeed();
	}
}
