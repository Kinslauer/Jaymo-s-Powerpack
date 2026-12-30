package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.tinkering.SelfMending;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What's kept of the Parthenon: the part grows only among scrap and only where there's nothing, and mendsteel mends. */
public final class SmallStarTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void turn(final ServerLevel level, final BlockPos at) {
		SmallStar.turn(level, at, level.getBlockState(at));
	}

	private static int grown(final ServerLevel level, final BlockPos at) {
		return level.getBlockState(at).getValue(SmallStar.Part.GROWN);
	}

	@GameTest
	public void thePartSleepsUntilThereIsScrap(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4)), plank = at.offset(0, 1, 1);
		level.setBlockAndUpdate(plank, Blocks.OAK_PLANKS.defaultBlockState());
		level.setBlockAndUpdate(at, SmallStar.PART.defaultBlockState());
		for (int i = 0; i < SmallStar.WAKES - 1; i++) {
			level.setBlockAndUpdate(at.offset(i - 1, 0, 2), Blocks.IRON_BLOCK.defaultBlockState());
		}
		turn(level, at);
		check(helper, grown(level, at) == 0, "too little scrap should leave it asleep");
		level.setBlockAndUpdate(at.offset(2, 0, 2), Blocks.RAW_COPPER_BLOCK.defaultBlockState());
		for (int i = 1; i <= SmallStar.WAKES; i++) {
			turn(level, at);
			check(helper, grown(level, at) == i, "it should have taken %s, not %s", i, grown(level, at));
		}
		turn(level, at);
		check(helper, grown(level, at) == SmallStar.WAKES, "no scrap left, so no bigger, not %s", grown(level, at));
		int hull = 0;
		for (final BlockPos near : BlockPos.betweenClosed(at.offset(-4, -4, -4), at.offset(4, 4, 4))) {
			final BlockState state = level.getBlockState(near);
			hull += Hull.of(state) ? 1 : 0;
			check(helper, !state.is(Blocks.IRON_BLOCK) && !state.is(Blocks.RAW_COPPER_BLOCK), "the scrap at %s should be used", near);
		}
		check(helper, hull > 8, "it should have a hull round it, not %s blocks", hull);
		check(helper, level.getBlockState(plank).is(Blocks.OAK_PLANKS), "what was built by it should be let be");
		helper.succeed();
	}

	@GameTest
	public void mendsteelMendsAndIronDoesNot(final GameTestHelper helper) {
		final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		final ItemStack mending = ToolStats.build(ToolType.PICKAXE, List.of(TinkerMaterial.MENDSTEEL, TinkerMaterial.MENDSTEEL, TinkerMaterial.MENDSTEEL));
		final ItemStack iron = ToolStats.build(ToolType.PICKAXE, List.of(TinkerMaterial.IRON, TinkerMaterial.IRON, TinkerMaterial.IRON));
		mending.setDamageValue(50);
		iron.setDamageValue(50);
		player.getInventory().setItem(3, mending);
		player.getInventory().setItem(4, iron);
		check(helper, SelfMending.mend(player) == 1, "one of the two should mend");
		check(helper, player.getInventory().getItem(3).getDamageValue() == 45, "mendsteel should be at 45, not %s", player.getInventory().getItem(3).getDamageValue());
		check(helper, player.getInventory().getItem(4).getDamageValue() == 50, "iron should be as it was");
		helper.succeed();
	}
}
