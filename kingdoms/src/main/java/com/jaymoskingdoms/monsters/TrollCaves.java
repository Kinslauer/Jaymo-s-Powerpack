package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.VillageStyles;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Troll;
import com.jaymoskingdoms.creatures.TrollPropBlock;
import com.jaymoskingdoms.creatures.Trolls;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A troll cave: the other home a rock troll may have ({@link TrollHolds}, one in {@link #ONE_IN}). Where a hold is built up
 * out of the ground, a cave is cut into a hillside or cliff face: a widened mouth in the rock, a short tunnel and a round
 * chamber behind it, big enough for one to three trolls, with their bed of hide, a cold fire, bones and bone blocks about the
 * floor, barrels of what they have taken from travellers ({@link #BARREL_LOOT}) and, out in front, the toll sign.
 * <p>
 * It is cut only where the hill is solid all round the chamber (a few breaches of the rock are plugged with stone; water
 * in the way, or more breaches than that, and no cave is cut here: the hold is built instead). Only rock trolls live in
 * caves. Each cave is remembered with the holds ({@link TrollHolds#HOLDS}).
 */
final class TrollCaves {
	// ---- tuning ----
	/** One rock-troll home in this many is a cave. */
	static final int ONE_IN = 3;
	/** The tunnel's length and the chamber's start and end along the way in (blocks from the mouth). */
	static final int TUNNEL = 3, CHAMBER_FROM = 4, CHAMBER_TO = 12;
	/** The chamber's middle along the way in, and its half-length and half-width (blocks). */
	static final double CHAMBER_MIDDLE = 8.0, HALF_LONG = 4.6, HALF_WIDE = 4.6;
	/** How high the chamber is at its middle and at its edge (blocks over the floor), and the mouth's height. */
	static final int CHAMBER_HIGH = 4, CHAMBER_LOW = 3, MOUTH_HIGH = 4;
	/** The rock must rise at least this far over the floor at the chamber's middle. */
	static final int HILL = 7;
	/** How many gaps in the rock round the cave are plugged with stone before it is given up. */
	static final int BREACHES = 14;
	/** How far (blocks) round the mouth the land must be made. */
	static final int LOAD = 16;
	/** Barrels inside, at least and at most, and the trolls (as in a hold). */
	static final int BARRELS_LEAST = 2, BARRELS_MOST = 4;
	/** What the barrels hold: what trolls have taken off travellers. */
	static final ResourceKey<LootTable> BARREL_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/troll_cave"));

	private TrollCaves() {
	}

	/** The world position {@code u} across (to the right facing in) and {@code v} deep from the mouth's foot at {@code mouth}, at height {@code y}. */
	private static BlockPos at(BlockPos mouth, Direction in, int u, int v, int y) {
		return mouth.relative(in.getClockWise(), u).relative(in, v).atY(y);
	}

	/** Cuts a cave at {@code site}, facing whichever way the hill is; false (nothing changed) if the ground won't take one. */
	static boolean dig(ServerLevel level, TrollHolds.Site site, RandomSource random) {
		BlockPos mouth = site.at();
		if (!Loaded.made(level, mouth.getX() - LOAD, mouth.getZ() - LOAD, mouth.getX() + LOAD, mouth.getZ() + LOAD)) {
			return false;
		}
		// the way the road faces is tried first, then the others: the hill may lie any way
		List<Direction> ways = new ArrayList<>(List.of(site.toRoad().getOpposite()));
		for (Direction d : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			if (!ways.contains(d)) {
				ways.add(d);
			}
		}
		for (Direction in : ways) {
			if (cut(level, site, mouth, in, random)) {
				return true;
			}
		}
		return false;
	}

	private static boolean cut(ServerLevel level, TrollHolds.Site site, BlockPos mouth, Direction in, RandomSource random) {
		int floor = mouth.getY();
		// a hill: the ground well over the chamber, and no water over or beside it
		BlockPos heart = at(mouth, in, 0, (int)CHAMBER_MIDDLE, floor);
		if (VillageStyles.groundY(level, heart.getX(), heart.getZ()) - floor < HILL) {
			return false;
		}
		Set<BlockPos> room = new HashSet<>();
		for (int v = 0; v <= CHAMBER_TO; v++) {
			for (int u = -4; u <= 4; u++) {
				int high = height(u, v);
				for (int y = 1; y <= high; y++) {
					room.add(at(mouth, in, u, v, floor + y).immutable());
				}
			}
		}
		// the rock round the room: solid, or plugged; water, a block kept or a way back to the sky and it is no place
		Set<BlockPos> plug = new HashSet<>();
		for (BlockPos p : room) {
			if (!level.getFluidState(p).isEmpty() || level.getBlockEntity(p) != null) {
				return false;
			}
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (room.contains(n) || outside(mouth, in, n, floor)) {
					continue;
				}
				BlockState s = level.getBlockState(n);
				if (!s.getFluidState().isEmpty() || level.getBlockEntity(n) != null) {
					return false;
				}
				if (!s.isSolid()) {
					plug.add(n.immutable());
				}
			}
		}
		if (plug.size() > BREACHES) {
			return false;
		}
		BlockState air = Blocks.AIR.defaultBlockState();
		for (BlockPos p : plug) {
			level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (BlockPos p : room) {
			level.setBlock(p, air, Block.UPDATE_CLIENTS);
		}
		portal(level, mouth, in, floor, random);
		furnish(level, mouth, in, floor, random);
		int count = TrollHolds.TROLLS_LEAST + random.nextInt(TrollHolds.TROLLS_MOST - TrollHolds.TROLLS_LEAST + 1);
		BlockPos home = at(mouth, in, 0, (int)CHAMBER_MIDDLE - 1, floor + 1);
		for (int i = 0; i < count; i++) {
			BlockPos spot = at(mouth, in, -2 + 2 * i, (int)CHAMBER_MIDDLE - (i % 2), floor + 1);
			Troll troll = Creatures.TROLL.create(level, EntitySpawnReason.EVENT);
			if (troll == null) {
				continue;
			}
			troll.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			troll.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.EVENT, null);
			troll.become(Troll.ROCK, false);
			troll.setHomeTo(home, TrollHolds.HOME_RADIUS);
			troll.setPersistenceRequired();
			level.addFreshEntity(troll);
		}
		List<Long> held = new ArrayList<>(level.getAttachedOrElse(TrollHolds.HOLDS, List.<Long>of()));
		held.add(mouth.asLong());
		level.setAttached(TrollHolds.HOLDS, List.copyOf(held));
		JaymosKingdoms.LOGGER.info("Troll cave ({}) at {}: {}", site.why().name().toLowerCase(java.util.Locale.ROOT), mouth, site.why().reason);
		return true;
	}

	/** How high the room is over the floor at {@code (u, v)}: 0 where there is none. The mouth, the tunnel, then the chamber's dome. */
	private static int height(int u, int v) {
		if (v == 0) {
			return Math.abs(u) <= 2 ? MOUTH_HIGH : 0;
		}
		if (v <= TUNNEL) {
			return Math.abs(u) <= 1 ? CHAMBER_LOW : 0;
		}
		if (v < CHAMBER_FROM) {
			return 0;
		}
		double a = u / HALF_WIDE, b = (v - CHAMBER_MIDDLE) / HALF_LONG, d = a * a + b * b;
		if (d > 1.0) {
			return 0;
		}
		return d < 0.35 ? CHAMBER_HIGH : CHAMBER_LOW;
	}

	/** Whether {@code p} is out in the open in front of the mouth (so it is not part of the rock to be checked). */
	private static boolean outside(BlockPos mouth, Direction in, BlockPos p, int floor) {
		int v = (p.getX() - mouth.getX()) * in.getStepX() + (p.getZ() - mouth.getZ()) * in.getStepZ();
		return v < 0;
	}

	/** The mouth's rough frame of rubble stone, so it is plainly cut and not a gap in the hill. */
	private static void portal(ServerLevel level, BlockPos mouth, Direction in, int floor, RandomSource random) {
		for (int u = -3; u <= 3; u++) {
			for (int y = 0; y <= MOUTH_HIGH + 1; y++) {
				boolean jamb = Math.abs(u) == 3 && y >= 1 || y == MOUTH_HIGH + 1 && Math.abs(u) <= 3;
				BlockPos p = at(mouth, in, u, 0, floor + y);
				if (jamb && level.getBlockState(p).isSolid() && random.nextInt(4) != 0) {
					int r = random.nextInt(10);
					level.setBlock(p, (r < 4 ? Blocks.COBBLESTONE : r < 7 ? Blocks.MOSSY_COBBLESTONE : r < 9 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** The bed, the cold fire, bones and bone blocks, the barrels, and out front the toll sign and the bone pile. */
	private static void furnish(ServerLevel level, BlockPos mouth, Direction in, int floor, RandomSource random) {
		BlockState bed = Blocks.MOSS_CARPET.defaultBlockState();
		for (int u = -3; u <= -2; u++) {
			for (int v = 9; v <= 10; v++) {
				if (height(u, v) > 0) {
					level.setBlock(at(mouth, in, u, v, floor + 1), bed, Block.UPDATE_CLIENTS);
				}
			}
		}
		level.setBlock(at(mouth, in, 1, 6, floor + 1), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Block.UPDATE_CLIENTS);
		// bones about the floor: the floor itself turned to bone blocks in places, a pile on it here and there
		for (int v = CHAMBER_FROM; v <= CHAMBER_TO; v++) {
			for (int u = -4; u <= 4; u++) {
				if (height(u, v) == 0 || !level.getBlockState(at(mouth, in, u, v, floor + 1)).isAir() || random.nextInt(14) != 0) {
					continue;
				}
				if (random.nextInt(3) == 0) {
					level.setBlock(at(mouth, in, u, v, floor + 1), Blocks.BONE_BLOCK.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
						net.minecraft.core.Direction.Axis.values()[random.nextInt(3)]), Block.UPDATE_CLIENTS);
				} else {
					level.setBlock(at(mouth, in, u, v, floor + 1), Trolls.BONE_PILE.defaultBlockState().setValue(TrollPropBlock.FACING,
						Direction.Plane.HORIZONTAL.getRandomDirection(random)), Block.UPDATE_CLIENTS);
				}
			}
		}
		int[][] corners = {{3, 9}, {2, 10}, {3, 8}, {1, 11}};
		int barrels = BARRELS_LEAST + random.nextInt(BARRELS_MOST - BARRELS_LEAST + 1);
		for (int b = 0; b < barrels; b++) {
			BlockPos spot = at(mouth, in, corners[b][0], corners[b][1], floor + 1);
			if (!level.getBlockState(spot).isAir() || !level.getBlockState(spot.below()).isSolid()) {
				continue;
			}
			level.setBlock(spot, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), Block.UPDATE_CLIENTS);
			if (level.getBlockEntity(spot) instanceof BarrelBlockEntity barrel) {
				barrel.setLootTable(BARREL_LOOT, random.nextLong());
			}
		}
		// outside: the toll sign by the mouth, where the way goes by, and a pile of the bones of those who would not pay
		dress(level, at(mouth, in, 3, -1, floor + 1), Trolls.TOLL_SIGN.defaultBlockState().setValue(TrollPropBlock.FACING, in.getOpposite()));
		dress(level, at(mouth, in, -3, -1, floor + 1), Trolls.BONE_PILE.defaultBlockState().setValue(TrollPropBlock.FACING,
			Direction.Plane.HORIZONTAL.getRandomDirection(random)));
	}

	/** {@code state} at {@code p} if it is open ground (air over something solid), else nothing. */
	private static void dress(ServerLevel level, BlockPos p, BlockState state) {
		if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isSolid()) {
			level.setBlock(p, state, Block.UPDATE_CLIENTS);
		}
	}
}
