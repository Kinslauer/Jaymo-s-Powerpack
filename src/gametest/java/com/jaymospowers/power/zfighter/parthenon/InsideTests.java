package com.jaymospowers.power.zfighter.parthenon;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Inside the Parthenon: that it can all be got to, that it's laid as it's drawn, and what its heart takes in and holds. */
public final class InsideTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everyRoomAndTheHeartCanBeGotTo(final GameTestHelper helper) {
		final Set<BlockPos> seen = new HashSet<>();
		final Deque<BlockPos> next = new ArrayDeque<>();
		next.add(new BlockPos(0, 1, 3));
		seen.add(new BlockPos(0, 1, 3));
		while (!next.isEmpty()) {
			final BlockPos at = next.poll();
			for (final Direction way : Direction.values()) {
				final BlockPos to = at.relative(way);
				if (to.getY() >= 1 && to.getY() < 40 && Math.abs(to.getX()) < 40 && to.getZ() > -10 && to.getZ() < 156 && HullLand.open(to.getX(), to.getY(), to.getZ()) && seen.add(to)) {
					next.add(to);
				}
			}
		}
		for (final HullLand.Room room : new HullLand.Room[] {HullLand.CELLS[0], HullLand.CELLS[1], HullLand.CELLS[2], HullLand.BREACH, HullLand.WIRED, HullLand.CRATES}) {
			for (final int off : new int[] {0, room.deep() - 1}) {
				final BlockPos at = room.at(off, 1, 0).below(HullLand.FLOOR);
				check(helper, seen.contains(at), "the room at %s along should be got to at %s", room.z(), at);
				check(helper, HullLand.at(at.getX(), 1, at.getZ()) == null && HullLand.at(at.getX(), 0, at.getZ()) != null, "there should be a floor to stand on at %s", at);
			}
		}
		for (int i = 0; i < HullLand.CABLES; i++) {
			final BlockPos clamp = HullLand.clamp(i).below(HullLand.FLOOR);
			check(helper, seen.contains(clamp) && HullLand.at(clamp.getX(), clamp.getY(), clamp.getZ()).is(Hull.CLAMP), "cable %s should be clamped in the chamber", i);
		}
		check(helper, seen.contains(new BlockPos(0, HullLand.HEART_UP, HullLand.HEART_Z)), "the heart should be got to");
		for (final HullLand.Room cell : HullLand.CELLS) {
			check(helper, HullLand.at(cell.from() - cell.side(), 2, cell.z()).is(Blocks.IRON_BARS), "the cell at %s should be barred", cell.z());
		}
		helper.succeed();
	}

	@GameTest
	public void itsWorldIsLaidAndEachHoldHasItsOwn(final GameTestHelper helper) {
		final ServerLevel inside = helper.getLevel().getServer().getLevel(Inside.LEVEL);
		check(helper, inside != null, "its world should be there");
		for (final int hold : new int[] {1, 2}) {
			final BlockPos clamp = HullLand.clamp(4).offset(Inside.middle(hold), 0, 0), start = new BlockPos(Inside.middle(hold), HullLand.FLOOR, 3);
			inside.getChunkAt(clamp);
			inside.getChunkAt(start);
			check(helper, inside.getBlockState(clamp).is(Hull.CLAMP), "hold %s should have its clamp at %s, there's %s", hold, clamp, inside.getBlockState(clamp));
			check(helper, Hull.of(inside.getBlockState(start)) && inside.getBlockState(start.above()).isAir(), "hold %s should have a floor to come in on", hold);
		}
		check(helper, HullLand.middle(Inside.middle(3) + 39) == Inside.middle(3) && HullLand.middle(Inside.middle(3) - 39) == Inside.middle(3), "each should be its own");
		helper.succeed();
	}

	@GameTest
	public void theHeartHoldsLessForEveryRootAndCable(final GameTestHelper helper) {
		final float whole = Inside.holds(1, 0, 0, 0);
		check(helper, whole == Inside.HOLDS && Inside.holds(2, 0, 0, 0) > whole && Inside.holds(1, 2, 0, 0) > whole, "more for two, and for a star that has had worlds before");
		check(helper, Inside.holds(1, 0, 3, 0) < whole * 0.7F && Inside.holds(1, 0, 3, 0b11111) < Inside.holds(1, 0, 3, 0), "less for every root and cable");
		check(helper, Inside.holds(1, 0, 4, 0b111111) > 0.0F, "never nothing");
		final ServerLevel level = helper.getLevel();
		check(helper, StarHeart.power(level.damageSources().lightningBolt(), 5.0F) > 5.0F, "a bolt is power");
		check(helper, StarHeart.power(level.damageSources().generic(), 5.0F) == 0.0F, "a plain knock isn't");
		helper.succeed();
	}
}
