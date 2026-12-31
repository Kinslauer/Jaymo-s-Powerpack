package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Ship;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The ship going down under the Reef King's sky ({@link ShellWreck}): she's launched with her people below, and lets them all out as she goes. */
public final class ShellWreckTests {
	private static final int HALF = 20, DEEP = 8;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** (On a tank of water of its own, high over the plot, all in one tick and cleared away.) */
	@GameTest
	public void shePutsHerPeopleInTheWaterAsSheGoes(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos top = helper.absolutePos(new BlockPos(4, 90, 4));
		Ship ship = null;
		List<Villager> people = List.of();
		try {
			for (final BlockPos pos : BlockPos.betweenClosed(top.offset(-HALF, -DEEP, -HALF), top.offset(HALF, 0, HALF))) {
				final boolean wall = Math.abs(pos.getX() - top.getX()) == HALF || Math.abs(pos.getZ() - top.getZ()) == HALF || pos.getY() == top.getY() - DEEP;
				put(level, pos, wall ? Blocks.GLASS.defaultBlockState() : Blocks.WATER.defaultBlockState());
			}
			check(helper, ShellWreck.launch(level, top.offset(0, 0, -8), Direction.SOUTH, 3), "she should be launched with somebody aboard");
			ship = ShellWreck.ship();
			people = ShellWreck.people();
			check(helper, ship != null && people.size() == 3, "with three of them (%s)", people.size());
			for (final Villager v : people) {
				check(helper, v.getVehicle() == ship, "each of them in her (%s)", v.getVehicle());
				check(helper, !McaCompat.LOADED || v.getType() != EntityTypes.VILLAGER, "and with MCA, one of its people (%s)", v.getType());
			}
			check(helper, ShellWreck.mast() != null && ShellWreck.mast().y > top.getY() + 4.0, "her mast should stand over the water (%s)", ShellWreck.mast());
			check(helper, ShellWreck.tick(level), "and it goes on while they're in her");
			ship.founder();
			check(helper, ship.foundering(), "she should be going down");
			for (final Villager v : people) {
				check(helper, v.isAlive() && v.getVehicle() == null, "and every one of them out of her");
			}
		} finally {
			for (final Villager v : people) {
				v.discard();
			}
			if (ship != null) {
				ship.discard();
			}
			ShellWreck.ends(level);
			for (final BlockPos pos : BlockPos.betweenClosed(top.offset(-HALF, -DEEP, -HALF), top.offset(HALF, 26, HALF))) {
				if (!level.getBlockState(pos).isAir()) {
					level.removeBlockEntity(pos);
					put(level, pos, Blocks.AIR.defaultBlockState());
				}
			}
		}
		helper.succeed();
	}

	private static void put(final ServerLevel level, final BlockPos pos, final BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
	}
}
