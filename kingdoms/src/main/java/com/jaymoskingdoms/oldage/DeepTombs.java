package com.jaymoskingdoms.oldage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The deep towns' tomb (Andy's pick t6, 2026-12-16: "the town's dead, and a sleeping ruler under the centre like the old
 * tombs"). Under the middle of a deepslate deep town (The Ancient Towns, {@code deeptowns/DeepTowns}) the first delvers
 * laid their ruler, the way the Anvil folk did under their halls ({@link OldRuins}' tomb): a shaft with a ladder goes
 * down {@link OldRuins#TOMB_DEPTH} blocks from an open spot of the town's floor, a short passage runs to a row of tomb seals
 * ({@link OldAge#TOMB_SEAL}), and behind them the chamber: columns, the sarcophagus, two tomb chests, the ruler asleep at
 * its foot ({@link OldRuler}, the Anvil folk's) and their guard asleep by the columns ({@link TombGuard}). Dug once, the
 * first time a player walks into the town ({@code DeepTownDwellers}), in the Anvil folk's stone.
 */
public final class DeepTombs {
	/** The passage's length from the shaft to the seals (blocks). */
	static final int PASSAGE = 4;
	/** How much of the ground round the tomb must be made and loaded before it is dug (blocks out from the shaft). */
	static final int REACH = OldRuins.TOMB_HALF + 2;

	private DeepTombs() {
	}

	/** How far the tomb runs from its shaft along +z (blocks): passage, seals, chamber and its back wall. */
	static int length() {
		return PASSAGE + 2 + OldRuins.TOMB_LONG + 1;
	}

	/**
	 * Whether a tomb could be dug under {@code mouth} (the open spot on the town's floor the shaft starts at): the ground it
	 * runs through is made and loaded, and its floor lies above the world's bottom.
	 */
	public static boolean room(ServerLevel level, BlockPos mouth) {
		int bottom = mouth.getY() - OldRuins.TOMB_DEPTH;
		return bottom - 2 > level.getMinY() + 2
			&& com.jaymoskingdoms.Loaded.made(level, mouth.offset(-REACH, 0, -1), mouth.offset(REACH, 0, length() + 1));
	}

	/** Digs {@code people}'s tomb under {@code mouth} and lays its sleepers in it. */
	public static void lay(ServerLevel level, BlockPos mouth, People people) {
		RandomSource random = level.getRandom();
		int bottom = mouth.getY() - OldRuins.TOMB_DEPTH;
		int x = mouth.getX(), z = mouth.getZ();
		// the shaft: walled round in the people's stone, a ladder on its north face, its mouth ringed in trim
		for (int y = bottom - 1; y < mouth.getY(); y++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos at = new BlockPos(x + dx, y, z + dz);
					if (dx == 0 && dz == 0) {
						if (y >= bottom) {
							set(level, at, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
						} else {
							set(level, at, people.floor());
						}
					} else if (!(dz == 1 && dx == 0 && y >= bottom && y <= bottom + 2)) {
						set(level, at, y == mouth.getY() - 1 ? people.trim() : people.wall());
					}
				}
			}
		}
		// the passage to the seals
		int seal = z + PASSAGE + 1;
		for (int lz = z + 1; lz <= seal; lz++) {
			for (int dx = -2; dx <= 2; dx++) {
				set(level, new BlockPos(x + dx, bottom - 1, lz), people.floor());
				for (int dy = 0; dy <= 3; dy++) {
					BlockPos at = new BlockPos(x + dx, bottom + dy, lz);
					if (Math.abs(dx) == 2 || dy == 3) {
						set(level, at, people.wall());
					} else if (lz == seal) {
						set(level, at, OldAge.TOMB_SEAL.defaultBlockState());
					} else {
						set(level, at, Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		// the chamber's front wall either side of the seals, and the chamber
		int half = OldRuins.TOMB_HALF, high = OldRuins.TOMB_HIGH;
		for (int dx = -half - 1; dx <= half + 1; dx++) {
			if (Math.abs(dx) > 2) {
				for (int dy = -1; dy <= high; dy++) {
					set(level, new BlockPos(x + dx, bottom + dy, seal), people.wall());
				}
			}
		}
		int ca = seal + 1, cb = seal + OldRuins.TOMB_LONG;
		for (int dx = -half - 1; dx <= half + 1; dx++) {
			for (int lz = ca; lz <= cb + 1; lz++) {
				boolean edge = Math.abs(dx) == half + 1 || lz == cb + 1;
				set(level, new BlockPos(x + dx, bottom - 1, lz), people.floor());
				for (int dy = 0; dy <= high; dy++) {
					BlockPos at = new BlockPos(x + dx, bottom + dy, lz);
					if (dy == high) {
						set(level, at, people.wall());
					} else if (edge) {
						set(level, at, dy == 2 ? people.trim() : people.wall());
					} else {
						set(level, at, Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		for (int side = -1; side <= 1; side += 2) {
			for (int lz = ca + 2; lz <= cb - 1; lz += 4) {
				for (int dy = 0; dy < high; dy++) {
					set(level, new BlockPos(x + 3 * side, bottom + dy, lz), people.column());
				}
			}
		}
		// the sarcophagus and the tomb chests
		int mid = (ca + cb) / 2;
		for (int lz = mid; lz <= mid + 2; lz++) {
			set(level, new BlockPos(x, bottom, lz), people.trim());
			set(level, new BlockPos(x, bottom + 1, lz), people.roof());
		}
		chest(level, new BlockPos(x - half, bottom, cb), people, random);
		chest(level, new BlockPos(x + half, bottom, cb), people, random);
		// the sleepers: the ruler at the sarcophagus's foot, their guard by the columns, all facing the seals
		float yaw = Direction.NORTH.toYRot();
		OldRuler ruler = OldAge.RULER.create(level, EntitySpawnReason.STRUCTURE);
		if (ruler != null) {
			BlockPos at = new BlockPos(x, bottom, mid - 1);
			ruler.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			ruler.settle(people, at, true);
			level.addFreshEntityWithPassengers(ruler);
		}
		int guards = OldRuins.GUARDS_MIN + random.nextInt(OldRuins.GUARDS_MAX - OldRuins.GUARDS_MIN + 1);
		int[][] spots = {{-4, ca + 1}, {4, ca + 1}, {-4, cb - 2}, {4, cb - 2}};
		for (int i = 0; i < Math.min(guards, spots.length); i++) {
			TombGuard g = OldAge.GUARD.create(level, EntitySpawnReason.STRUCTURE);
			if (g != null) {
				BlockPos at = new BlockPos(x + spots[i][0], bottom, spots[i][1]);
				g.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				g.settle(people, at, true, (i + 1) % 2 == 0, false);
				level.addFreshEntityWithPassengers(g);
			}
		}
	}

	private static void chest(ServerLevel level, BlockPos at, People people, RandomSource random) {
		set(level, at, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
		if (level.getBlockEntity(at) instanceof RandomizableContainerBlockEntity chest) {
			chest.setLootTable(OldRuins.loot(people, "tomb"), random.nextLong());
		}
	}

	/** {@code state} at {@code at}, unless bedrock is there. */
	private static void set(ServerLevel level, BlockPos at, BlockState state) {
		if (!level.getBlockState(at).is(Blocks.BEDROCK)) {
			level.setBlock(at, state, 2);
		}
	}
}
