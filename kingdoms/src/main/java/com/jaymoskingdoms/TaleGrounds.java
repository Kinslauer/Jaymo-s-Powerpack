package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * What stands at a tale's place out in the wild ({@code "built"} on the place): put there once, the first time anyone of the tale comes
 * near it, on the ground as it lies. A place called a hollow in a wood has the wood, and a man's house is a house.
 * <ul>
 * <li>{@code hollow}: an old oak on its roots, others round it, fern and moss between them, and where somebody has been sleeping.</li>
 * <li>{@code fold}: a sheep fold of hurdles, one of them down, the ground inside trodden to mud.</li>
 * <li>{@code cottage}: one room and a loft ({@link Steading}), with small beds enough up the ladder. It wants level open ground near
 * by, and the place is moved to its yard; with none, there's no house.</li>
 * </ul>
 * Only air, plants and leaves are built over, and only wild ground is built on.
 */
final class TaleGrounds {
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private TaleGrounds() {
	}

	/** {@code kind} put up at {@code at}; where one stands at it now (null: just where they would have). */
	static @Nullable BlockPos lay(ServerLevel level, BlockPos at, String kind) {
		// (always the same at the same spot)
		RandomSource random = RandomSource.create(at.asLong());
		switch (kind) {
			case "hollow" -> hollow(level, at, random);
			case "fold" -> fold(level, at, random);
			case "cottage" -> {
				BlockPos middle = DobsWall.choose(level, at);
				if (middle != null) {
					Steading.cottage(level, middle);
					return middle.offset(-1, 0, 1);
				}
			}
			default -> JaymosKingdoms.LOGGER.warn("Nothing is called {} to build at a tale's place", kind);
		}
		return null;
	}

	/** The ground {@code dx}, {@code dz} from {@code at} (the first free block over it), if it's wild and dry and not far up or down; or null. */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos at, int dx, int dz) {
		BlockPos p = at.offset(dx, 0, dz);
		if (!Loaded.made(level, p.getX() - 4, p.getZ() - 4, p.getX() + 4, p.getZ() + 4)) {
			return null;
		}
		for (int dy : new int[] {0, -1, 1, -2, 2, -3, 3}) {
			BlockPos on = p.above(dy);
			BlockState under = level.getBlockState(on.below());
			if (free(level, on) && level.getFluidState(on).isEmpty() && (under.is(BlockTags.DIRT) || under.is(Blocks.GRASS_BLOCK) || under.is(BlockTags.SAND)
				|| under.is(Blocks.GRAVEL) || under.is(Blocks.SNOW_BLOCK) || under.is(BlockTags.BASE_STONE_OVERWORLD))) {
				return on;
			}
		}
		return null;
	}

	private static boolean free(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		return s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS);
	}

	private static void put(ServerLevel level, @Nullable BlockPos p, BlockState state) {
		if (p != null && free(level, p)) {
			level.setBlock(p, state, FLAGS);
		}
	}

	private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);

	/** A rounded crown about {@code mid}, {@code wide} across and {@code deep} high at the most (half of each), ragged at its edge. */
	private static void crown(ServerLevel level, BlockPos mid, double wide, double deep, RandomSource random) {
		int w = (int)Math.ceil(wide), d = (int)Math.ceil(deep);
		for (BlockPos p : BlockPos.betweenClosed(mid.offset(-w, -d, -w), mid.offset(w, d, w))) {
			double x = (p.getX() - mid.getX()) / wide, y = (p.getY() - mid.getY()) / deep, z = (p.getZ() - mid.getZ()) / wide;
			double off = x * x + y * y + z * z;
			if (off < 0.72 || off < 1.0 && random.nextInt(3) != 0) {
				put(level, p.immutable(), LEAVES);
			}
		}
	}

	private static void hollow(ServerLevel level, BlockPos at, RandomSource random) {
		BlockState wood = Blocks.OAK_WOOD.defaultBlockState();
		// (the old one: two across, right behind where she sits, so her back is to it)
		int up = 0;
		for (int[] c : new int[][] {{0, -2}, {1, -2}, {0, -3}, {1, -3}}) {
			BlockPos foot = ground(level, at, c[0], c[1]);
			if (foot == null) {
				continue;
			}
			up = Math.max(up, foot.getY() + 7);
			for (int y = foot.getY() - 1; y <= foot.getY() + 7; y++) {
				BlockPos p = new BlockPos(foot.getX(), y, foot.getZ());
				if (y < foot.getY() || free(level, p)) {
					level.setBlock(p, wood, FLAGS);
				}
			}
		}
		if (up != 0) {
			crown(level, new BlockPos(at.getX(), up + 1, at.getZ() - 2), 6.4, 3.4, random);
			crown(level, new BlockPos(at.getX() + 3, up - 1, at.getZ() - 5), 3.4, 2.2, random);
		}
		for (int[] root : new int[][] {{-1, -2}, {-2, -1}, {2, -2}, {3, -1}, {2, -4}, {-1, -4}, {0, -4}}) {
			put(level, ground(level, at, root[0], root[1]), wood);
		}
		// (the wood it stands in)
		for (int i = 0; i < 9; i++) {
			double turn = Math.PI * 2.0 * i / 9.0 + random.nextDouble() * 0.4, far = 7.5 + random.nextDouble() * 5.0;
			int dx = (int)Math.round(Math.cos(turn) * far), dz = (int)Math.round(Math.sin(turn) * far);
			BlockPos foot = i == 2 ? null : ground(level, at, dx, dz);
			if (foot == null) {
				// (and one way in)
				continue;
			}
			int high = 4 + random.nextInt(3);
			for (int y = 0; y < high; y++) {
				put(level, foot.above(y), Blocks.OAK_LOG.defaultBlockState());
			}
			crown(level, foot.above(high), 2.6 + random.nextDouble(), 2.0, random);
		}
		for (int i = 0; i < 60; i++) {
			int dx = random.nextInt(19) - 9, dz = random.nextInt(19) - 9;
			if (dx * dx + dz * dz > 4) {
				put(level, ground(level, at, dx, dz), (random.nextInt(4) == 0 ? Blocks.MOSS_CARPET : Blocks.FERN).defaultBlockState());
			}
		}
		// (where she sleeps, dry under the lean of it, and what's left of her suppers)
		put(level, ground(level, at, -1, -1), Blocks.MOSS_CARPET.defaultBlockState());
		put(level, ground(level, at, -3, 0), Blocks.BONE_BLOCK.defaultBlockState());
	}

	private static void fold(ServerLevel level, BlockPos at, RandomSource random) {
		for (int x = -4; x <= 4; x++) {
			for (int z = -3; z <= 3; z++) {
				BlockPos on = ground(level, at, x, z);
				if (on == null) {
					continue;
				}
				boolean edge = Math.abs(x) == 4 || Math.abs(z) == 3;
				// (one hurdle is down, on the side away from the gate)
				if (edge && !(z == 3 && (x == 0 || x == 1)) && !(z == -3 && (x == -2 || x == -1))) {
					put(level, on, Blocks.SPRUCE_FENCE.defaultBlockState());
				} else if (!edge && level.getBlockState(on.below()).is(Blocks.GRASS_BLOCK)) {
					level.setBlock(on.below(), (random.nextInt(3) == 0 ? Blocks.MUD : Blocks.COARSE_DIRT).defaultBlockState(), FLAGS);
					put(level, on, Blocks.AIR.defaultBlockState());
				}
			}
		}
		put(level, ground(level, at, -3, 2), Blocks.HAY_BLOCK.defaultBlockState());
		put(level, ground(level, at, 3, -2), Blocks.CAULDRON.defaultBlockState());
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-4, -3, -3), at.offset(4, 3, 3))) {
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.SPRUCE_FENCE)) {
				level.setBlock(p, Block.updateFromNeighbourShapes(s, level, p), FLAGS);
			}
		}
	}
}
