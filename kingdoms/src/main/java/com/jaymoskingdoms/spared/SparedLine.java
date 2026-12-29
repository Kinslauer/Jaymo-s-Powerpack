package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.spared.SparedPlan.Country;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The Fall Line, where the other world came down on the {@link Spared}: craters one into the next from north to south, the ground
 * between them that world's own rock, nothing growing, and here and there a piece of its country lying where it fell, wrong way up,
 * with its grass underneath. The two roads are laid here too. All of it is done as the land is made, off the server's own thread, a
 * column at a time, and nothing after.
 */
public final class SparedLine {
	// ---- tuning ----
	/** How far either side of the line its ground is spoilt, and nothing's left standing (blocks). */
	static final int WIDE = 44, BARE = 34;
	/** One crater to so many blocks of the line; how wide they are, how deep for how wide, how far off the line, and how high a rim. */
	private static final int EVERY = 30, LEAST = 11, MOST = 24, OFF = 15;
	private static final double DEEP = 0.42, RIM = 2.4;
	/** One fallen piece to so many blocks of it: how wide and how thick. */
	private static final int PIECES = 104;
	private static final double PIECE_WIDE = 11.0, PIECE_THICK = 5.5;
	/** How high over the ground trees are cleared, and how many layers of the ground are the other world's. */
	private static final int CLEAR = 34, LAYERS = 4;
	/** A post with a lantern stands by the road this often. */
	private static final int LAMPS = 26;

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	/** The height of the ground where each fallen piece lies, by its number along the line. */
	private static final Map<Integer, Integer> LIES = new ConcurrentHashMap<>();

	private SparedLine() {
	}

	static void clear() {
		LIES.clear();
	}

	/** Whether {@code level}, being made, is the Spared. */
	public static boolean its(WorldGenLevel level) {
		return level.getLevel().dimension() == Spared.LEVEL;
	}

	/** One chunk, once all that would have been there is. */
	public static void lay(WorldGenLevel level, ChunkGenerator generator, ChunkAccess chunk) {
		Country land = SparedPlan.now();
		ChunkPos pos = chunk.getPos();
		if (land == null) {
			return;
		}
		int mx = pos.getMiddleBlockX(), mz = pos.getMiddleBlockZ();
		boolean near = Math.abs(mx - land.line(mz)) < WIDE + 24, road = land.road(mx, mz, 20.0);
		if (!near && !road) {
			return;
		}
		int sea = generator.getSeaLevel();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
			for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
				double wild = land.wild(x, z);
				boolean way = land.road(x, z, 0.0);
				if (near) {
					double off = Math.abs(x - land.line(z));
					double share = wild * (way ? 0.0 : land.road(x, z, 5.0) ? 0.35 : 1.0);
					if (off < WIDE && share > 0.0) {
						spoil(level, land, at, x, z, off, share, sea);
					}
				}
				if (way && wild > 0.0) {
					pave(level, land, at, x, z, sea);
				}
			}
		}
		if (near) {
			pieces(level, generator, land, pos, at);
		}
	}

	// ---------------------------------------------------------------- the ground

	private static double roll(long seed, int a, int b, int salt) {
		long h = seed ^ a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** How far the ground is down (or, on a rim, up: less than 0) at (x, z), from every crater near. */
	static double down(Country land, long seed, double x, double z) {
		int cell = Math.floorDiv(Mth.floor(z), EVERY);
		double deepest = 0.0, rim = 0.0;
		for (int i = cell - 2; i <= cell + 2; i++) {
			double cz = (i + roll(seed, i, 0, 1)) * EVERY, cx = land.line(cz) + (roll(seed, i, 0, 2) * 2.0 - 1.0) * OFF;
			double r = Mth.lerp(roll(seed, i, 0, 3) * roll(seed, i, 0, 4), LEAST, MOST);
			double d = Math.hypot(x - cx, z - cz) / r;
			if (d < 1.0) {
				deepest = Math.max(deepest, r * DEEP * (1.0 - d * d));
			} else if (d < 1.35) {
				rim = Math.max(rim, RIM * Math.sin((d - 1.0) / 0.35 * Math.PI));
			}
		}
		return deepest > 0.0 ? deepest : -rim;
	}

	private static void spoil(WorldGenLevel level, Country land, BlockPos.MutableBlockPos at, int x, int z, double off, double share, int sea) {
		long seed = level.getSeed();
		int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
		boolean wet = ground < sea - 1;
		double edge = Mth.clamp((WIDE - off) / 12.0, 0.0, 1.0);
		double down = down(land, seed, x + 0.5, z + 0.5) * share * edge;
		int floor = Math.max(ground - (int) Math.round(down), level.getMinY() + 8);
		if (off < BARE) {
			for (int y = Math.max(floor, ground) + 1; y <= ground + CLEAR; y++) {
				BlockState state = level.getBlockState(at.set(x, y, z));
				if (!state.isAir() && state.getFluidState().isEmpty() && !state.is(Blocks.BEDROCK)) {
					level.setBlock(at, AIR, Block.UPDATE_CLIENTS);
				}
			}
		}
		for (int y = ground; y > floor; y--) {
			level.setBlock(at.set(x, y, z), wet ? Blocks.WATER.defaultBlockState() : AIR, Block.UPDATE_CLIENTS);
		}
		if (roll(seed, x, z, 5) > edge * share * 1.6) {
			return;
		}
		for (int y = floor; y > Math.min(floor, ground) - LAYERS; y--) {
			level.setBlock(at.set(x, y, z), rock(seed, x, y, z, down > 5.0 && y == floor), Block.UPDATE_CLIENTS);
		}
	}

	/** What the other world was made of. */
	private static BlockState rock(long seed, int x, int y, int z, boolean deep) {
		double patch = roll(seed, x >> 2, z >> 2, 6) * 0.6 + roll(seed, x, z, 7 + (y & 3)) * 0.4;
		if (deep && patch > 0.86) {
			return Blocks.MAGMA_BLOCK.defaultBlockState();
		}
		Block block = patch < 0.24 ? Blocks.TUFF : patch < 0.42 ? Blocks.GRAVEL : patch < 0.58 ? Blocks.COBBLED_DEEPSLATE : patch < 0.72 ? Blocks.COARSE_DIRT
			: patch < 0.86 ? Blocks.DEEPSLATE : Blocks.BLACKSTONE;
		return block.defaultBlockState();
	}

	// ---------------------------------------------------------------- the roads

	private static void pave(WorldGenLevel level, Country land, BlockPos.MutableBlockPos at, int x, int z, int sea) {
		long seed = level.getSeed();
		int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
		boolean bridge = ground < sea - 1;
		int top = bridge ? sea : ground;
		for (int y = top + 1; y <= top + 5; y++) {
			BlockState state = level.getBlockState(at.set(x, y, z));
			if (!state.isAir()) {
				level.setBlock(at, AIR, Block.UPDATE_CLIENTS);
			}
		}
		double wear = roll(seed, x, z, 8);
		BlockState way = bridge ? Blocks.SPRUCE_PLANKS.defaultBlockState()
			: (wear < 0.45 ? Blocks.GRAVEL : wear < 0.8 ? Blocks.COARSE_DIRT : Blocks.COBBLESTONE).defaultBlockState();
		level.setBlock(at.set(x, top, z), way, Block.UPDATE_CLIENTS);
		if (!bridge && level.getBlockState(at.set(x, top - 1, z)).isAir()) {
			level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		// (a post at the edge now and then)
		boolean edge = !land.road(x + 1, z, 0.0) || !land.road(x, z + 1, 0.0);
		if (edge && Math.floorMod(x + z * 3, LAMPS) == 0 && roll(seed, x, z, 9) < 0.75) {
			level.setBlock(at.set(x, top + 1, z), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(at.set(x, top + 2, z), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(at.set(x, top + 3, z), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	// ---------------------------------------------------------------- what fell whole

	/** Those of the fallen pieces that reach into this chunk. */
	private static void pieces(WorldGenLevel level, ChunkGenerator generator, Country land, ChunkPos pos, BlockPos.MutableBlockPos at) {
		long seed = level.getSeed();
		int cell = Math.floorDiv(pos.getMiddleBlockZ(), PIECES);
		for (int i = cell - 1; i <= cell + 1; i++) {
			double cz = (i + 0.15 + roll(seed, i, 1, 10) * 0.7) * PIECES, cx = land.line(cz) + (roll(seed, i, 1, 11) * 2.0 - 1.0) * 20.0;
			if (land.wild(cx, cz) < 1.0 || land.road(cx, cz, PIECE_WIDE + 4.0) || Math.abs(cx - pos.getMiddleBlockX()) > PIECE_WIDE + 12.0
				|| Math.abs(cz - pos.getMiddleBlockZ()) > PIECE_WIDE + 12.0) {
				continue;
			}
			RandomState noise = level.getLevel().getChunkSource().randomState();
			int lies = LIES.computeIfAbsent(i, n -> generator.getBaseHeight(Mth.floor(cx), Mth.floor(cz), Heightmap.Types.OCEAN_FLOOR_WG, level, noise));
			piece(level, pos, at, cx, lies + 1.0 - down(land, seed, cx, cz) * 0.6, cz, roll(seed, i, 1, 12) * Math.PI * 2.0, 0.25 + roll(seed, i, 1, 13) * 0.45, seed);
		}
	}

	/** One, tipped over by {@code tilt} toward {@code turn}: its earth and grass are on what's now its underside. */
	private static void piece(WorldGenLevel level, ChunkPos pos, BlockPos.MutableBlockPos at, double cx, double cy, double cz, double turn, double tilt, long seed) {
		double ux = Math.sin(tilt) * Math.cos(turn), uy = Math.cos(tilt), uz = Math.sin(tilt) * Math.sin(turn);
		int r = Mth.ceil(PIECE_WIDE) + 1;
		for (int x = Math.max(pos.getMinBlockX(), Mth.floor(cx) - r); x <= Math.min(pos.getMaxBlockX(), Mth.floor(cx) + r); x++) {
			for (int z = Math.max(pos.getMinBlockZ(), Mth.floor(cz) - r); z <= Math.min(pos.getMaxBlockZ(), Mth.floor(cz) + r); z++) {
				for (int y = Mth.floor(cy) - r; y <= Mth.floor(cy) + r; y++) {
					double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz;
					double up = dx * ux + dy * uy + dz * uz, across = Math.sqrt(Math.max(0.0, dx * dx + dy * dy + dz * dz - up * up));
					double ragged = (roll(seed, x >> 1, z >> 1, 14 + (y >> 1 & 7)) - 0.5) * 0.22;
					double thick = PIECE_THICK * (1.0 - 0.55 * across / PIECE_WIDE);
					if (across > PIECE_WIDE * (1.0 + ragged) || up > thick || up < -PIECE_THICK * 0.55) {
						continue;
					}
					BlockState there = level.getBlockState(at.set(x, y, z));
					if (there.is(BlockTags.FEATURES_CANNOT_REPLACE) || there.is(Blocks.BEDROCK)) {
						continue;
					}
					double under = up + PIECE_THICK * 0.55;
					Block block = under < 1.0 ? Blocks.MOSS_BLOCK : under < 3.0 ? Blocks.DIRT : roll(seed, x, z, 22 + (y & 7)) < 0.06 ? Blocks.IRON_ORE : Blocks.STONE;
					level.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}
}
