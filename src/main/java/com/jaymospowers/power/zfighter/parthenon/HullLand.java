package com.jaymospowers.power.zfighter.parthenon;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * The inside of the {@link Parthenon} ({@link Inside}): hulls welded into hulls, solid but for what's cut through them. You come in at z 0,
 * by the shaft up from the root; one winding hall goes on from there, with rooms off it (the cells, the room a pod breaks into, the room
 * you wake wired in, the room your things are in); at the end is the heart, hung in a round chamber by its {@link #CABLES} cables. There's
 * one of these every {@link #APART} blocks along x, a new one for each hold, so it's never one that somebody has been through.
 */
public final class HullLand extends ChunkGenerator {
	public static final MapCodec<HullLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(HullLand::new)));

	static final int FLOOR = 64, APART = 1024;
	/** How far it goes: each way across, back and on, and down and up from the floor. */
	private static final int ACROSS = 40, BACK = -16, ON = 162, DOWN = 16, UP = 46;
	/** The hall: where it goes from and to, its half width and height, and how far it winds. */
	static final int HALL_FROM = 6, HALL_TO = 114, HALL_HALF = 3, HALL_HIGH = 5;
	private static final double WINDS = 9.0;

	/** The heart: where, how big its chamber is, and the walks round it (blocks up from the floor). */
	static final int HEART_Z = 130, HEART_UP = 14, CHAMBER = 24, LOW_WALK = 9, HIGH_WALK = 18, WALK = 16;
	/** Its cables: how many, how far out each is clamped. */
	static final int CABLES = 6;
	private static final double CLAMPED = 19.0;

	/** Where the hall's middle is at each step along, from {@link #BACK}: asked for every block. */
	private static final int[] MIDS = new int[ON - BACK + 1];
	static {
		for (int z = BACK; z <= ON; z++) {
			double ends = Mth.clamp((z - HALL_FROM - 2) / 12.0, 0.0, 1.0) * Mth.clamp((HALL_TO - 8 - z) / 12.0, 0.0, 1.0);
			MIDS[z - BACK] = (int) Math.round(WINDS * Math.sin((z - HALL_FROM) / 13.0) * ends);
		}
	}

	/** A room off the hall: where along it, which side, half its length, how deep and how high, and where across it starts (the first open block past its doorway). */
	record Room(int z, int side, int half, int deep, int high, int from) {
		/** Clear of the hall all along it, however that winds. */
		static Room off(int z, int side, int half, int deep, int high) {
			int far = Integer.MIN_VALUE;
			for (int at = z - half - 1; at <= z + half + 1; at++) {
				far = Math.max(far, mid(at) * side);
			}
			return new Room(z, side, half, deep, high, side * (far + HALL_HALF + 3));
		}

		boolean in(int x, int up, int z) {
			int off = (x - this.from) * this.side;
			return off >= 0 && off < this.deep && Math.abs(z - this.z) <= this.half && up >= 1 && up <= this.high;
		}

		/** The block {@code off} into it, {@code along} from its middle. */
		BlockPos at(int off, int up, int along) {
			return new BlockPos(this.from + this.side * off, FLOOR + up, this.z + along);
		}
	}

	static final Room[] CELLS = {Room.off(22, 1, 4, 9, 5), Room.off(38, -1, 4, 9, 5), Room.off(54, 1, 4, 9, 5)};
	/** Where a pod breaks in; where you wake; where your things are. */
	static final Room BREACH = Room.off(62, -1, 4, 10, 6), WIRED = Room.off(78, -1, 5, 10, 7), CRATES = Room.off(92, 1, 3, 7, 4);
	private static final Room[] ROOMS = {CELLS[0], CELLS[1], CELLS[2], BREACH, WIRED, CRATES};

	private final Holder<Biome> biome;

	private HullLand(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Where the hall's middle is, {@code z} along it. */
	static int mid(int z) {
		return MIDS[Mth.clamp(z, BACK, ON) - BACK];
	}

	/** Where the {@code i}th cable is clamped: three from the low walk, three from the high. */
	static BlockPos clamp(int i) {
		return CLAMPS[i];
	}

	private static final BlockPos[] CLAMPS = new BlockPos[CABLES];
	static {
		for (int i = 0; i < CABLES; i++) {
			double a = Math.PI * (2.0 * i + 1.0) / CABLES;
			CLAMPS[i] = new BlockPos((int) Math.round(Math.cos(a) * CLAMPED), FLOOR + (i % 2 == 0 ? LOW_WALK : HIGH_WALK) + 2, HEART_Z + (int) Math.round(Math.sin(a) * CLAMPED));
		}
	}

	/** Whether (x, z) is in the shaft up from the root. */
	static boolean shaft(int x, int z) {
		return Math.abs(x) <= 1 && z >= -4 && z <= -2;
	}

	/** Whether it's cut out of the hulls there. */
	static boolean open(int x, int up, int z) {
		if (shaft(x, z) && up <= 0) {
			return true;
		}
		if (up < 1) {
			return false;
		}
		if (Math.abs(x) <= 6 && z >= -7 && z <= 8 && up <= 7) {
			return true;
		}
		int off = Math.abs(x - mid(z));
		if (z >= HALL_FROM && z <= HALL_TO && off <= HALL_HALF && up <= HALL_HIGH + (off <= 1 ? 1 : 0)) {
			// (ribs across it, every so often)
			return z % 9 != 4 || off < HALL_HALF && up <= HALL_HIGH;
		}
		for (Room room : ROOMS) {
			if (room.in(x, up, z)) {
				return true;
			}
			int in = (x - mid(room.z)) * room.side;
			if (Math.abs(z - room.z) <= 1 && up <= 3 && in >= 0 && x * room.side < room.from() * room.side) {
				return true;
			}
		}
		// where the pod came through: torn right out to the dark
		if (Math.abs(z - BREACH.z) <= 2 && up <= 4 && x < BREACH.from() && x > -ACROSS - 2) {
			return true;
		}
		int dz = z - HEART_Z, dy = up - HEART_UP;
		return x * x + dy * dy + dz * dz < CHAMBER * CHAMBER;
	}

	private static BlockState plate(int look) {
		return Hull.PLATE.defaultBlockState().setValue(Hull.Plate.LOOK, look);
	}

	/** What the hulls are at (x, up, z): one ship's plating to each few blocks, rusted or burnt or neither. */
	private static BlockState hull(int x, int up, int z) {
		int ship = Math.floorMod((x >> 3) * 31 + (up + 64 >> 2) * 17 + (z >> 3) * 53, 11), at = Math.floorMod(x * 73 + up * 179 + z * 283, 97);
		return at < 3 ? Hull.WELD.defaultBlockState() : plate(ship < 4 ? Hull.RUST : ship < 6 ? Hull.SOOT : Hull.BARE);
	}

	/** What's at (x, up from the floor, z), x from the middle of the nearest one; null for nothing. */
	static @Nullable BlockState at(int x, int up, int z) {
		if (Math.abs(x) > ACROSS || z < BACK || z > ON || up < -DOWN || up > UP) {
			return null;
		}
		int dz = z - HEART_Z, dy = up - HEART_UP, round = x * x + dz * dz;
		if (!open(x, up, z)) {
			// lights: down the hall's roof, in the middle of each room's, and in rings round the chamber
			int off = Math.abs(x - mid(z));
			if (up == HALL_HIGH + 1 && off == 2 && z % 7 == 0 && z > 0 && z < HALL_TO || up == 8 && Math.abs(x) == 3 && Math.abs(z) == 3 || up == 0 && round < CHAMBER * CHAMBER && (x == 0 || dz == 0) && round > 40) {
				return Hull.WELD.defaultBlockState();
			}
			for (Room room : ROOMS) {
				if (up == room.high + 1 && z == room.z && x == room.from() + room.side * (room.deep / 2)) {
					return Hull.WELD.defaultBlockState();
				}
			}
			if (up > 0 && round + dy * dy < (CHAMBER + 2) * (CHAMBER + 2) && Math.floorMod(up, 8) == 5) {
				return Hull.WELD.defaultBlockState();
			}
			return hull(x, up, z);
		}
		for (Room cell : CELLS) {
			if (x == cell.from() - cell.side && Math.abs(z - cell.z) <= 1 && up >= 1 && up <= 3) {
				return Blocks.IRON_BARS.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true);
			}
		}
		return round < CHAMBER * CHAMBER && up >= 1 && z > HEART_Z - CHAMBER ? chamber(x, up, dz, round) : null;
	}

	/** The chamber: the poles the heart hangs between, its cables, and the walks to get at their clamps by. */
	private static @Nullable BlockState chamber(int x, int up, int dz, int round) {
		int dy = Math.abs(up - HEART_UP);
		if (dy >= 6 && (round <= 2 || dy <= 7 && round <= 12)) {
			return dy == 6 && round > 2 ? Hull.WELD.defaultBlockState() : plate(Hull.SOOT);
		}
		if (up == LOW_WALK || up == HIGH_WALK) {
			if (round >= WALK * WALK) {
				return round < (WALK + 1) * (WALK + 1) && Math.floorMod(x + dz, 6) == 0 ? Hull.WELD.defaultBlockState() : plate(Hull.BARE);
			}
		}
		if (dz == 0 && up <= HIGH_WALK) {
			if (Math.abs(x) == WALK - 1) {
				return Hull.RUNGS.defaultBlockState().setValue(LadderBlock.FACING, x > 0 ? Direction.WEST : Direction.EAST);
			}
			if (Math.abs(x) == WALK && up != LOW_WALK + 1 && up != LOW_WALK + 2) {
				return plate(Hull.BARE);
			}
		}
		for (int i = 0; i < CABLES; i++) {
			BlockPos clamp = clamp(i);
			int cx = clamp.getX(), cy = clamp.getY() - FLOOR, cz = clamp.getZ() - HEART_Z;
			if (x == cx && up == cy && dz == cz) {
				return Hull.CLAMP.defaultBlockState();
			}
			if (x == cx && up == cy - 1 && dz == cz) {
				return plate(Hull.BARE);
			}
			// how far off the line from the heart to its clamp
			double vx = cx, vy = cy - HEART_UP, vz = cz, t = (x * vx + (up - HEART_UP) * vy + dz * vz) / (vx * vx + vy * vy + vz * vz);
			if (t > 0.16 && t < 1.0) {
				double ox = x - vx * t, oy = up - HEART_UP - vy * t, oz = dz - vz * t;
				if (ox * ox + oy * oy + oz * oz < 0.62) {
					return Hull.CABLE.defaultBlockState();
				}
			}
		}
		return null;
	}

	/** The middle of the one nearest {@code x}. */
	static int middle(int x) {
		return Math.floorDiv(x + APART / 2, APART) * APART;
	}

	// ---------------------------------------------------------------- laying it

	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structures, ChunkAccess chunk) {
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		LevelChunkSection[] sections = chunk.getSections();
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			int low = chunk.getMinY(), cx = chunk.getPos().getMinBlockX(), cz = chunk.getPos().getMinBlockZ(), middle = middle(cx + 8);
			if (Math.abs(cx + 8 - middle) <= ACROSS + 8 && cz <= ON && cz + 15 >= BACK) {
				for (int i = 0; i < 256; i++) {
					int x = cx + (i & 15), z = cz + (i >> 4);
					for (int up = -DOWN; up <= UP; up++) {
						BlockState state = at(x - middle, up, z);
						if (state != null) {
							int y = FLOOR + up;
							sections[y - low >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
						}
					}
				}
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise((qx, qy, qz) -> this.biome, cx >> 2, chunk.getMinSectionY() + s << 2, cz >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return this.getMinY();
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public int getGenDepth() {
		return 256;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		return at(x - middle(x), 0, z) == null ? heights.getMinY() : FLOOR + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		Arrays.fill(column, Blocks.AIR.defaultBlockState());
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}
}
