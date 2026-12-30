package com.jaymospowers.power.web.reef;

import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/** The Black Reef's land, as far as it can be asked without making it: the test server has only the Overworld. */
public final class ReefLandTests {
	private static final long[] SEEDS = {1L, 7919L, -40405L, 123456789L};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static byte[] column(final ReefShape shape, final int x, final int z) {
		final byte[] out = new byte[ReefShape.HEIGHT];
		shape.column(x, z, shape.beasts(x & ~15, z & ~15), out);
		return out;
	}

	private static byte at(final byte[] column, final int y) {
		return column[y - ReefShape.BOTTOM];
	}

	@GameTest
	public void theStarHangsInItsBelly(final GameTestHelper helper) {
		for (final long seed : SEEDS) {
			final ReefShape shape = new ReefShape(seed);
			final byte[] middle = column(shape, 0, 0);
			check(helper, at(middle, ReefShape.STAR_Y) == ReefShape.STAR, "seed %s: the star should be in the middle", seed);
			check(helper, at(middle, ReefShape.BELLY_FLOOR + 6) == ReefShape.AIR && at(middle, ReefShape.BELLY_FLOOR - 4) != ReefShape.AIR, "seed %s: over a floor, clear of it", seed);
			check(helper, shape.ground(0, 0) > ReefShape.BELLY_Y + ReefShape.BELLY_HIGH + 20, "seed %s: with ground over it", seed);
			for (int up = 1; up < 12; up++) {
				check(helper, at(column(shape, 0, ReefShape.SEAT_Z), ReefShape.BELLY_FLOOR + up) == ReefShape.AIR, "seed %s: there should be room for the throne, %s up", seed, up);
			}
			check(helper, at(column(shape, 0, ReefShape.SEAT_Z), ReefShape.BELLY_FLOOR) != ReefShape.AIR, "seed %s: and a floor under it", seed);
		}
		final BlockPos seat = ReefLand.seat();
		check(helper, ReefLand.belly(Vec3.atCenterOf(seat)) && !ReefLand.belly(new Vec3(400.0, 70.0, 0.0)), "the seat is in the belly, and the ground outside isn't");
		helper.succeed();
	}

	/** From open ground by the middle there should be a way down to the belly's floor with no digging: looked for as water would find it, down and across. */
	@GameTest
	public void aThroatGoesAllTheWayDown(final GameTestHelper helper) {
		final ReefShape shape = new ReefShape(SEEDS[1]);
		final int wide = 200, size = wide * 2 + 1;
		final byte[][] land = new byte[size * size][];
		for (int x = -wide; x <= wide; x++) {
			for (int z = -wide; z <= wide; z++) {
				if (x * x + z * z <= wide * wide) {
					land[(x + wide) * size + z + wide] = column(shape, x, z);
				}
			}
		}
		final java.util.BitSet seen = new java.util.BitSet(size * size * ReefShape.HEIGHT);
		final java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
		open.add(new int[] {wide - 5, 200, 0});
		final int[][] ways = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
		boolean down = false;
		while (!open.isEmpty() && !down) {
			final int[] p = open.poll();
			for (final int[] way : ways) {
				final int x = p[0] + way[0], y = p[1] + way[1], z = p[2] + way[2];
				if (Math.abs(x) > wide || Math.abs(z) > wide || y <= ReefShape.BOTTOM) {
					continue;
				}
				final int place = (x + wide) * size + z + wide;
				if (land[place] == null || at(land[place], y) != ReefShape.AIR || seen.get(place * ReefShape.HEIGHT + y - ReefShape.BOTTOM)) {
					continue;
				}
				seen.set(place * ReefShape.HEIGHT + y - ReefShape.BOTTOM);
				open.add(new int[] {x, y, z});
				down |= y < ReefShape.BELLY_FLOOR + 8;
			}
		}
		check(helper, down, "there should be a way down into the belly");
		helper.succeed();
	}

	@GameTest
	public void somewhereToComeDown(final GameTestHelper helper) {
		for (final long seed : SEEDS) {
			final ReefShape shape = new ReefShape(seed);
			for (int i = 0; i < 6; i++) {
				final int x = (int) (Math.cos(i) * 460.0), z = (int) (Math.sin(i) * 460.0);
				final int[] spot = shape.landing(x, z);
				check(helper, spot != null, "seed %s: nowhere to come down near %s, %s", seed, x, z);
				final byte[] column = column(shape, spot[0], spot[2]);
				check(helper, at(column, spot[1]) == ReefShape.AIR && at(column, spot[1] + 1) == ReefShape.AIR && at(column, spot[1] - 1) != ReefShape.AIR && at(column, spot[1] - 1) != ReefShape.POOL,
					"seed %s: nowhere to stand at %s, %s, %s", seed, spot[0], spot[1], spot[2]);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void bonesRidgesAndRooms(final GameTestHelper helper) {
		final ReefShape shape = new ReefShape(SEEDS[0]);
		int high = 0, beasts = 0;
		for (int x = -1600; x <= 1600; x += 40) {
			for (int z = -1600; z <= 1600; z += 40) {
				high = Math.max(high, shape.ground(x, z));
			}
		}
		final java.util.Set<String> seen = new java.util.HashSet<>();
		for (int x = -1600; x <= 1600; x += 64) {
			for (int z = -1600; z <= 1600; z += 64) {
				for (final ReefShape.Beast beast : shape.beasts(x, z)) {
					if (seen.add(beast.cx + " " + beast.cz)) {
						beasts++;
						final int[] hoard = beast.hoard();
						final byte[] room = column(shape, hoard[0], hoard[2]);
						check(helper, at(room, hoard[1] + 1) == ReefShape.AIR && at(room, hoard[1] - 1) != ReefShape.AIR, "the skull at %s, %s has no room in it", hoard[0], hoard[2]);
					}
				}
			}
		}
		check(helper, high > 130 && high < 200, "its ridges go up to %s", high);
		check(helper, beasts > 25, "only %s skeletons", beasts);
		helper.succeed();
	}

	@GameTest
	public void itEatsWhatIsLaidOnIt(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos early = helper.absolutePos(new BlockPos(1, 2, 1)), late = helper.absolutePos(new BlockPos(2, 2, 1));
		level.setBlockAndUpdate(early, Blocks.OAK_PLANKS.defaultBlockState());
		level.setBlockAndUpdate(late, Blocks.OAK_PLANKS.defaultBlockState());
		final LevelChunk chunk = level.getChunkAt(early);
		final long now = level.getGameTime();
		final int took = ReefHunger.eat(level, chunk, List.of(new ReefHunger.Morsel(early, now), new ReefHunger.Morsel(late, now + 500L)), now, 6);
		check(helper, took == 1 && level.getBlockState(early).isAir() && level.getBlockState(late).is(Blocks.OAK_PLANKS), "only what's due should go, not %s", took);
		check(helper, chunk.getAttachedOrElse(ReefHunger.LAID, List.of()).size() == 1, "and the rest should be kept in mind");
		chunk.removeAttached(ReefHunger.LAID);
		level.setBlockAndUpdate(late, Blocks.AIR.defaultBlockState());
		helper.succeed();
	}

	@GameTest
	public void aPieceOfTheStarFillsATank(final GameTestHelper helper) {
		final ItemStack piece = new ItemStack(PodFuel.STAR_PIECE);
		check(helper, PodFuel.grade(piece) == PodFuel.MAX_GRADE && PodFuel.worth(piece) == ZFighterSpace.MAX_FUEL, "a star piece is grade %s, worth %s", PodFuel.grade(piece), PodFuel.worth(piece));
		check(helper, !ReefWorld.is(helper.getLevel()), "and this isn't the Reef");
		helper.succeed();
	}
}
