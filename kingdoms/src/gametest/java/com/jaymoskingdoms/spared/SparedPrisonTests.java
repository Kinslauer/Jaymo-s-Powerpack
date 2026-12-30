package com.jaymoskingdoms.spared;

import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The prison: it's drawn whole, what's taken comes back where it was, and the hole its gate leaves is a hole. */
public final class SparedPrisonTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theCellsHaveDoorsAndTheGateHasStones(final GameTestHelper helper) {
		final Map<BlockPos, BlockState> all = SparedPrison.sketch().all();
		check(helper, SparedSketch.unknown().isEmpty(), "blocks nobody's heard of: %s", SparedSketch.unknown());
		for (int i = 0; i < SparedPrison.CELLS; i++) {
			final BlockPos door = new BlockPos(SparedPrison.cell(i), 1, SparedPrison.FRONT);
			check(helper, all.get(door).is(Blocks.IRON_DOOR) && all.get(door.above()).is(Blocks.IRON_DOOR), "no door on cell %s", i);
			check(helper, all.get(door.south(3)).isAir() && all.get(door.south(3).above()).isAir() && all.get(door.south(3).below()).is(Blocks.POLISHED_BLACKSTONE), "nowhere to stand in cell %s", i);
			check(helper, all.get(door.south(6)).is(Blocks.POLISHED_BLACKSTONE_BRICKS), "cell %s has no back wall", i);
		}
		for (final BlockPos stone : SparedPrison.STONES) {
			check(helper, all.get(stone).is(Blocks.CHISELED_POLISHED_BLACKSTONE) && !all.get(stone.below()).isAir(), "no stone at %s", stone);
		}
		check(helper, all.get(SparedPrison.STORE).is(Blocks.BARREL), "nothing to get your things out of");
		check(helper, all.get(new BlockPos(0, 3, SparedPrison.GATE)).is(Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.BLACK)), "the gate isn't shut");
		helper.succeed();
	}

	@GameTest
	public void whatsTakenComesBack(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		try {
			player.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 5));
			player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			SparedPrison.strips(player);
			check(helper, player.getInventory().isEmpty() && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "they missed something");
			// (caught again, with something picked up in the yard)
			player.getInventory().setItem(3, new ItemStack(Items.IRON_SWORD));
			SparedPrison.strips(player);
			check(helper, player.getInventory().isEmpty(), "and the sword");
			check(helper, SparedPrison.gives(player), "nothing to give back");
			check(helper, player.getInventory().getItem(3).is(Items.DIAMOND) && player.getInventory().getItem(3).getCount() == 5, "the diamonds aren't where they were");
			check(helper, player.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the helmet's not back on");
			check(helper, player.getInventory().contains(stack -> stack.is(Items.IRON_SWORD)), "the sword's lost");
			check(helper, !SparedPrison.gives(player), "they'd be given twice");
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void theGateTakesAPieceWithIt(final GameTestHelper helper) {
		check(helper, SparedPiece.depth(0, 0) == (int) SparedPiece.DEEP, "%s deep in the middle", SparedPiece.depth(0, 0));
		check(helper, SparedPiece.depth(20, 0) > 0 && SparedPiece.depth(0, -20) > 0, "it's too narrow");
		check(helper, SparedPiece.depth(33, 0) == 0 && SparedPiece.depth(0, 33) == 0 && SparedPiece.depth(-24, 24) == 0, "it's too wide");
		final ServerLevel level = helper.getLevel();
		final CompoundTag had = SparedBook.read(level).copy();
		try {
			check(helper, !SparedPiece.gone(level), "it's gone already");
			SparedPiece.goes(level);
			check(helper, SparedPiece.gone(level) && !SparedPrison.stands(level), "there's nowhere left to be put");
		} finally {
			SparedBook.write(level, book -> {
				java.util.List.copyOf(book.keySet()).forEach(book::remove);
				book.merge(had);
			});
		}
		helper.succeed();
	}

	@GameTest
	public void theTwoWhoLedLeadStill(final GameTestHelper helper) {
		final ServerLevel spared = Spared.level(helper.getLevel().getServer());
		if (spared == null) {
			// (no such world on a plain test server)
			check(helper, SparedKnown.led(helper.getLevel().getServer(), true, "").isEmpty() && !SparedEnd.settled(helper.getLevel().getServer()), "there's nobody to lead anything");
			helper.succeed();
			return;
		}
		final CompoundTag had = SparedBook.read(spared).copy();
		try {
			final CompoundTag who = new CompoundTag();
			who.putString("name", "Maud");
			who.putBoolean("female", true);
			SparedBook.person(spared, SparedFolk.LORD, who);
			check(helper, SparedKnown.led(spared.getServer(), true, "").getStringOr("name", "").equals("Maud"), "it should be Maud");
			check(helper, SparedKnown.led(spared.getServer(), true, "Maud").getStringOr("name", "").equals("Maud"), "and still Maud");
			check(helper, SparedKnown.led(spared.getServer(), true, "").isEmpty(), "and somebody else after her");
		} finally {
			SparedBook.write(spared, book -> {
				java.util.List.copyOf(book.keySet()).forEach(book::remove);
				book.merge(had);
			});
		}
		helper.succeed();
	}
}
