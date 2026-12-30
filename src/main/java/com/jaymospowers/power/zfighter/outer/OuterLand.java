package com.jaymospowers.power.zfighter.outer;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The ground of the {@link OuterWorld}s, worked out from the seed and a place alone, as the Far Shore's is ({@code farshore.ShoreLand}): any
 * column can be asked for without a chunk being made, and a chunk is made whole without asking another.
 * <ul>
 * <li><b>Ice</b>: snowfields under glacier shelves, split by deep blue cracks; frozen lakes and spikes of ice.</li>
 * <li><b>Desert</b>: dunes between long wind-cut backs of rock, and here and there a pool with palms round it.</li>
 * <li><b>Mesa</b>: land in great banded steps, cut by canyons with a river at the bottom.</li>
 * <li><b>Jungle</b>: steep wet hills under trees too big to see the tops of.</li>
 * <li><b>Prairie</b>: grass to the edge of the sky, stripes of flowers, standing fins of stone and a lone tree now and then.</li>
 * <li><b>Marsh</b>: as much water as land, trees on stilts, black mud.</li>
 * <li><b>Fungal</b>: round hills under mushrooms as big as houses, lit from inside.</li>
 * <li><b>Volcanic</b>: black rock in columns, fire running in the low places, and cones with a lake of it in the top.</li>
 * </ul>
 * The stranger ones are {@link OddLand}'s. Each world has ores of its own ({@link #VEINS}), caves of its own, and what's left of whoever was there before ({@link OuterRuins}).
 */
class OuterLand extends OuterNoise {
	/** The level of the water, the ice or the fire there. */
	static final int SEA = 60;

	private static final OuterLand[] LAST = new OuterLand[OuterWorld.values().length];

	final OuterWorld world;
	final OuterKind kind;
	final int look;
	private final long from;
	private final OuterRuins ruins;
	private final @org.jspecify.annotations.Nullable OuterTowns towns;

	OuterLand(OuterWorld world, long seed) {
		super(seed ^ (world.ordinal() + 101) * 0x9E3779B97F4A7C15L);
		this.world = world;
		this.kind = world.kind;
		this.look = world.look;
		this.from = seed;
		this.ruins = new OuterRuins(this);
		this.towns = OuterTowns.of(this);
	}

	/** {@code world}'s land for the world seed {@code seed}. */
	static OuterLand of(OuterWorld world, long seed) {
		OuterLand last = LAST[world.ordinal()];
		if (last == null || last.from != seed) {
			last = world.kind.ordinal() >= OuterKind.GIANT.ordinal() ? new OddLand(world, seed) : new OuterLand(world, seed);
			LAST[world.ordinal()] = last;
		}
		return last;
	}

	/** {@code world}'s land for whatever seed was last asked for. */
	static OuterLand any(OuterWorld world) {
		OuterLand last = LAST[world.ordinal()];
		return last == null ? of(world, 0L) : last;
	}

	OuterRuins ruins() {
		return this.ruins;
	}

	// ---------------------------------------------------------------- how high

	/** Its settlements, or null where nobody lives. */
	@org.jspecify.annotations.Nullable OuterTowns towns() {
		return this.towns;
	}

	/** The top block of the ground at a place. */
	final int ground(int x, int z) {
		int raw = this.raw(x, z);
		return this.towns == null ? raw : this.towns.level(x, z, raw);
	}

	/** Whether a town could stand round there: no fire, no pool and no river under it. */
	boolean settles(int x, int z) {
		return switch (this.kind) {
			case VOLCANIC -> this.cone(x, z) == null && this.raw(x, z) > SEA + 2;
			case DESERT -> this.pool(x, z) == null || this.pool(x, z)[0] > 5.0;
			case MESA -> this.canyon(x, z) > 0.99;
			default -> true;
		};
	}

	/** The same as the land has it by itself, with nobody living there. */
	int raw(int x, int z) {
		return switch (this.kind) {
			case ICE -> this.ice(x, z);
			case DESERT -> this.desert(x, z);
			case MESA -> this.mesa(x, z);
			case JUNGLE -> this.jungle(x, z);
			case PRAIRIE -> this.prairie(x, z);
			case MARSH -> (int) Math.round(SEA - 0.4 + (this.broad(1, x / 58.0, z / 58.0) - 0.5) * 11.0 + (this.broad(4, x / 260.0, z / 260.0) - 0.45) * 13.0);
			case FUNGAL -> this.fungal(x, z);
			case VOLCANIC -> this.volcanic(x, z);
			default -> throw new IllegalStateException(this.kind + " is OddLand's");
		};
	}

	/** The top of whatever somebody'd stand on, or swim in, there. */
	int top(int x, int z) {
		int ground = this.ground(x, z);
		return this.kind == OuterKind.MESA ? Math.max(ground, this.river(x, z) ? 49 : ground) : Math.max(ground, this.wet() ? SEA : ground);
	}

	/** Whether its low places are full of something. */
	boolean wet() {
		return this.kind != OuterKind.DESERT && this.kind != OuterKind.MESA;
	}

	/** How much of a glacier's shelf is there: 0 none, 1 all of it. */
	private double shelf(int x, int z) {
		return ease((this.broad(5, x / 230.0, z / 230.0) - 0.52) / 0.025);
	}

	private int ice(int x, int z) {
		double h = 67.0 + (this.broad(1, x / 170.0, z / 170.0) - 0.45) * 46.0, shelf = this.shelf(x, z);
		h += shelf * (13.0 + 6.0 * this.soft(8, x / 40.0, z / 40.0));
		double crack = 1.0 - ease(this.line(9, x / 130.0, z / 130.0, 0.022));
		return (int) Math.round(h - crack * shelf * 34.0);
	}

	/** How far off the nearest pool's middle that is, in its own widths (over 1: out of it), and which it is; null with none near. */
	private double[] pool(int x, int z) {
		int cx = Math.floorDiv(x, 430), cz = Math.floorDiv(z, 430);
		if (this.at(31, cx, cz) < 0.45) {
			return null;
		}
		double px = cx * 430 + 70 + 290 * this.at(32, cx, cz), pz = cz * 430 + 70 + 290 * this.at(33, cx, cz);
		return new double[] {(Math.hypot(x - px, z - pz) + 3.0 * this.soft(34, x / 9.0, z / 9.0)) / (13.0 + 9.0 * this.at(35, cx, cz)), px, pz};
	}

	private double dune(int x, int z) {
		double along = (x * 0.75 + z * 0.66) / 54.0 + this.broad(4, x / 150.0, z / 150.0) * 2.4, wave = along - Math.floor(along);
		// slow up one side, quick down the other
		return (wave < 0.74 ? smooth(wave / 0.74) : smooth((1.0 - wave) / 0.26)) * (6.0 + 10.0 * this.soft(7, x / 170.0, z / 170.0));
	}

	/** How much of a back of rock is there. */
	private double back(int x, int z) {
		return ease((this.broad(11, (x + z * 0.4) / 62.0, z / 240.0) - 0.585) / 0.03);
	}

	private int desert(int x, int z) {
		double h = 62.0 + this.broad(1, x / 280.0, z / 280.0) * 24.0, back = this.back(x, z);
		h += this.dune(x, z) * (1.0 - back) + back * (17.0 + 9.0 * this.soft(14, x / 50.0, z / 50.0));
		double[] pool = this.pool(x, z);
		if (pool != null && pool[0] < 3.0) {
			double flat = 1.0 - ease((pool[0] - 1.3) / 1.7);
			h += (66.0 - h) * flat;
			h -= pool[0] < 1.0 ? 1.0 + 3.0 * (1.0 - pool[0]) : 0.0;
		}
		return (int) Math.round(h);
	}

	private double canyon(int x, int z) {
		return this.line(4, x / 280.0, z / 280.0, 0.075);
	}

	private boolean river(int x, int z) {
		return this.canyon(x, z) < 0.22;
	}

	private int mesa(int x, int z) {
		double h = 62.0 + this.broad(1, x / 230.0, z / 230.0) * 92.0, step = 13.0, up = h / step - Math.floor(h / step);
		h = (Math.floor(h / step) + ease((up - 0.72) / 0.28)) * step + 2.0 * this.soft(7, x / 23.0, z / 23.0);
		double canyon = this.canyon(x, z);
		// (down to the river in two steps)
		double wall = canyon < 0.55 ? 0.55 * ease((canyon - 0.24) / 0.1) : 0.55 + 0.45 * ease((canyon - 0.72) / 0.14);
		return (int) Math.round(canyon < 0.22 ? 45.0 : lerp(wall, 50.0, h));
	}

	private int jungle(int x, int z) {
		double h = 62.0 + (this.broad(1, x / 120.0, z / 120.0) - 0.36) * (60.0 + 26.0 * this.look), river = this.line(6, x / 210.0, z / 210.0, 0.06);
		return (int) Math.round(h > 55.0 ? 55.0 + (h - 55.0) * ease(river) : h);
	}

	private int prairie(int x, int z) {
		double h = 65.0 + this.broad(1, x / 310.0, z / 310.0) * 20.0 + (this.soft(4, x / 60.0, z / 60.0) - 0.5) * 3.0, river = this.line(6, x / 340.0, z / 340.0, 0.028);
		return (int) Math.round(56.0 + (h - 56.0) * ease(river));
	}

	private int fungal(int x, int z) {
		// (round-topped, with narrow places between)
		double a = this.soft(1, x / 74.0, z / 74.0), b = this.soft(2, x / 31.0, z / 31.0);
		return (int) Math.round(55.0 + 34.0 * Math.sqrt(a) * (0.6 + 0.4 * Math.sqrt(b)));
	}

	/** The nearest cone: how far off its middle, how wide and how tall it is, its middle (x, z); null with none there. */
	private double[] cone(int x, int z) {
		double[] best = null;
		int cx = Math.floorDiv(x, 390), cz = Math.floorDiv(z, 390);
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				if (this.at(21, cx + i, cz + j) < 0.42) {
					continue;
				}
				double px = (cx + i) * 390 + 90 + 210 * this.at(22, cx + i, cz + j), pz = (cz + j) * 390 + 90 + 210 * this.at(23, cx + i, cz + j), off = Math.hypot(x - px, z - pz);
				double wide = 80.0 + 70.0 * this.at(24, cx + i, cz + j);
				if (off < wide && (best == null || off / wide < best[0] / best[1])) {
					best = new double[] {off, wide, wide * (0.62 + 0.25 * this.at(25, cx + i, cz + j)), px, pz};
				}
			}
		}
		return best;
	}

	/** How big round a cone's mouth is. */
	private static double mouth(double[] cone) {
		return 9.0 + cone[1] * 0.07;
	}

	/** How high the fire in a cone's mouth stands. */
	private int fire(double[] cone) {
		return (int) Math.round(66.0 + cone[2] * 0.72);
	}

	private int volcanic(int x, int z) {
		double h = 58.0 + this.broad(1, x / 160.0, z / 160.0) * 26.0, run = this.line(6, x / 200.0, z / 200.0, 0.05);
		// columns, each its own height
		int cx = Math.floorDiv(x + 2 * (Math.floorDiv(z, 4) & 1), 4), cz = Math.floorDiv(z, 4);
		h += (this.at(12, cx, cz) - 0.5) * 9.0 * ease((this.broad(13, x / 90.0, z / 90.0) - 0.45) / 0.1);
		h = 54.0 + (h - 54.0) * ease(run);
		double[] cone = this.cone(x, z);
		if (cone != null) {
			double t = 1.0 - cone[0] / cone[1], up = 62.0 + cone[2] * Math.pow(t, 1.45) + (this.soft(26, x / 8.0, z / 8.0) - 0.5) * 5.0;
			h = Math.max(h, up);
			double mouth = mouth(cone);
			if (cone[0] < mouth) {
				h = this.fire(cone) - 9.0 * ease((mouth - cone[0]) / mouth);
			}
		}
		return (int) Math.round(h);
	}

	// ---------------------------------------------------------------- blocks

	static final BlockState STONE = Pen.block("stone"), DEEPSLATE = Pen.block("deepslate"), BEDROCK = Pen.block("bedrock"), WATER = Pen.block("water"), LAVA = Pen.block("lava"),
		MAGMA = Pen.block("magma_block"), DIRT = Pen.block("dirt"), GRASS = Pen.block("grass_block"), COARSE = Pen.block("coarse_dirt"), PODZOL = Pen.block("podzol"), GRAVEL = Pen.block("gravel"),
		SNOW = Pen.block("snow_block"), PACKED = Pen.block("packed_ice"), ICE = Pen.block("ice"), BLUE = Pen.block("blue_ice"), CALCITE = Pen.block("calcite"), SAND = Pen.block("sand"),
		SANDSTONE = Pen.block("sandstone"), CUT = Pen.block("smooth_sandstone"), RED_SAND = Pen.block("red_sand"), RED_SANDSTONE = Pen.block("red_sandstone"), RED_CUT = Pen.block("smooth_red_sandstone"),
		TERRACOTTA = Pen.block("terracotta"), ORANGE = Pen.block("orange_terracotta"), RED = Pen.block("red_terracotta"), WHITE = Pen.block("white_terracotta"), YELLOW = Pen.block("yellow_terracotta"),
		BROWN = Pen.block("brown_terracotta"), GRAY = Pen.block("light_gray_terracotta"), PURPLE = Pen.block("purple_terracotta"), PINK = Pen.block("pink_terracotta"), MOSS = Pen.block("moss_block"),
		PALE_MOSS = Pen.block("pale_moss_block"), MUD = Pen.block("mud"), PACKED_MUD = Pen.block("packed_mud"), CLAY = Pen.block("clay"), MYCELIUM = Pen.block("mycelium"), TUFF = Pen.block("tuff"),
		DRIPSTONE = Pen.block("dripstone_block"), BLACKSTONE = Pen.block("blackstone"), BASALT = Pen.block("basalt"), SMOOTH_BASALT = Pen.block("smooth_basalt"), GRANITE = Pen.block("granite"),
		ANDESITE = Pen.block("andesite"), DIORITE = Pen.block("diorite"), OBSIDIAN = Pen.block("obsidian"), SHROOM = Pen.block("shroomlight"), STEM = Pen.block("mushroom_stem"),
		RED_CAP = Pen.block("red_mushroom_block"), BROWN_CAP = Pen.block("brown_mushroom_block"), WARPED_CAP = Pen.block("warped_wart_block"), CRIMSON_CAP = Pen.block("nether_wart_block"),
		SHORT = Pen.block("short_grass"), FERN = Pen.block("fern"), DEAD = Pen.block("dead_bush"), DRY = Pen.block("short_dry_grass"), TALL_DRY = Pen.block("tall_dry_grass"), CACTUS = Pen.block("cactus"),
		RED_SHROOM = Pen.block("red_mushroom"), BROWN_SHROOM = Pen.block("brown_mushroom"), LILY = Pen.block("lily_pad"), CARPET = Pen.block("moss_carpet"), FIREFLIES = Pen.block("firefly_bush"),
		GLOW = Pen.block("ochre_froglight"), AMETHYST = Pen.block("amethyst_block"), TINTED = Pen.block("light_blue_stained_glass");
	static final BlockState[] FLOWERS = {Pen.block("poppy"), Pen.block("cornflower"), Pen.block("orange_tulip"), Pen.block("allium"), Pen.block("oxeye_daisy"), Pen.block("azure_bluet")};
	private static final BlockState[][] BANDS = {{ORANGE, TERRACOTTA, RED, TERRACOTTA, YELLOW, BROWN, ORANGE, WHITE}, {PURPLE, GRAY, PINK, TERRACOTTA, WHITE, PURPLE, RED, GRAY}};
	private static final BlockState[][] WOODS = {{Pen.block("jungle_log"), Pen.block("jungle_leaves")}, {Pen.block("dark_oak_log"), Pen.block("azalea_leaves")}};
	static final BlockState ACACIA = Pen.block("acacia_log"), ACACIA_LEAF = Pen.block("acacia_leaves"), CHERRY = Pen.block("cherry_log"), MANGROVE = Pen.block("mangrove_log"),
		MANGROVE_LEAF = Pen.block("mangrove_leaves"), ROOTS = Pen.block("mangrove_roots"), PALE = Pen.block("pale_oak_log"), PALE_LEAF = Pen.block("pale_oak_leaves"), SPRUCE = Pen.block("spruce_log"),
		SPRUCE_LEAF = Pen.block("spruce_leaves"), PALM = Pen.block("jungle_log"), PALM_LEAF = Pen.block("jungle_leaves");

	private BlockState band(int x, int y, int z) {
		BlockState[] bands = BANDS[this.look % BANDS.length];
		return bands[Math.floorMod(y + (int) (this.soft(15, x / 80.0, z / 80.0) * 6.0), bands.length)];
	}

	/** The block of the ground {@code deep} under its top at {@code y}. */
	BlockState skin(int x, int y, int z, int deep, double patch) {
		BlockState rock = y < 0 ? DEEPSLATE : STONE;
		return switch (this.kind) {
			case ICE -> {
				double shelf = this.shelf(x, z);
				if (shelf > 0.05 && deep < 26) {
					yield deep < 2 ? SNOW : (y + (int) (this.soft(16, x / 30.0, z / 30.0) * 7.0)) % 7 == 0 ? BLUE : PACKED;
				}
				yield deep < 3 ? SNOW : deep < 5 ? this.look == 2 ? CALCITE : GRAVEL : rock;
			}
			case DESERT -> {
				boolean red = this.look == 1;
				if (this.back(x, z) > 0.4) {
					yield deep < 22 ? (y & 3) == 0 ? red ? RED_CUT : CUT : red ? RED_SANDSTONE : SANDSTONE : rock;
				}
				double[] pool = deep < 4 ? this.pool(x, z) : null;
				if (pool != null && pool[0] < 1.55) {
					yield deep == 0 && pool[0] > 1.0 ? GRASS : pool[0] > 1.0 ? DIRT : CLAY;
				}
				yield deep < 5 ? red ? RED_SAND : SAND : deep < 13 ? red ? RED_SANDSTONE : SANDSTONE : rock;
			}
			case MESA -> deep == 0 && patch > 0.6 && this.canyon(x, z) > 0.9 ? COARSE : this.river(x, z) && deep < 3 ? GRAVEL : y > 30 ? this.band(x, y, z) : rock;
			case JUNGLE -> deep == 0 ? y < SEA ? CLAY : patch < 0.36 ? MOSS : patch < 0.5 ? PODZOL : GRASS : deep < 4 ? DIRT : patch > 0.66 && deep < 9 ? Pen.block("mossy_cobblestone") : rock;
			case PRAIRIE -> deep == 0 ? y < SEA ? GRAVEL : GRASS : deep < 5 ? DIRT : deep < 30 && patch > 0.5 ? ANDESITE : rock;
			case MARSH -> deep == 0 ? y < SEA ? patch < 0.5 ? MUD : CLAY : patch < 0.38 ? MUD : this.look == 1 ? PALE_MOSS : GRASS : deep < 5 ? MUD : deep < 9 ? PACKED_MUD : rock;
			case FUNGAL -> deep == 0 ? y < SEA ? CLAY : MYCELIUM : deep < 4 ? DIRT : deep < 18 ? patch < 0.5 ? DRIPSTONE : TUFF : rock;
			case VOLCANIC -> y < 0 ? DEEPSLATE : deep < 2 ? patch < 0.4 ? BLACKSTONE : patch < 0.62 ? SMOOTH_BASALT : TUFF : patch < 0.5 ? BASALT : BLACKSTONE;
			default -> throw new IllegalStateException(this.kind + " is OddLand's");
		};
	}

	// ---------------------------------------------------------------- making a chunk

	/** Makes the whole of {@code chunk}, and says what biomes it has. */
	void fill(ChunkAccess chunk, BiomeResolver biomes) {
		Pen pen = new Pen(chunk);
		LevelChunkSection[] sections = chunk.getSections();
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			for (int i = 0; i < 256; i++) {
				this.column(pen, pen.x0 + (i & 15), pen.z0 + (i >> 4));
			}
			this.ores(pen);
			this.stands(pen);
			this.ruins.lay(pen);
			if (this.towns != null) {
				this.towns.lay(pen);
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise(biomes, chunk.getPos().getMinBlockX() >> 2, chunk.getMinSectionY() + s << 2, chunk.getPos().getMinBlockZ() >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
	}

	/** How wide its caves are: a share of the usual. */
	double wide() {
		return switch (this.kind) {
			case FUNGAL -> 2.6;
			case ICE, JUNGLE -> 1.5;
			case MARSH -> 0.6;
			default -> 1.0;
		};
	}

	/** Caves: winding ways, wider the lower {@code y} is; the top few blocks of ground are left whole but where one comes up. */
	boolean cave(int x, int y, int z, int top, double wide) {
		if (y < -58 || y > top) {
			return false;
		}
		double a = this.solid(41, x / 34.0, y / 22.0, z / 34.0) - 0.5;
		if (a * a > 0.012) {
			return false;
		}
		double b = this.solid(42, x / 34.0, y / 22.0, z / 34.0) - 0.5, tight = y > top - 7 ? 0.35 : 1.0;
		return a * a + b * b < 0.0036 * wide * tight * (0.6 + 0.4 * ease((top - y) / 60.0));
	}

	/** What a cave's floor is there, or null for bare rock. */
	BlockState floor(int x, int y, int z) {
		double roll = this.at(43, x, y, z);
		return switch (this.kind) {
			case ICE -> roll < 0.5 ? PACKED : roll < 0.6 ? BLUE : null;
			case JUNGLE -> roll < 0.6 ? MOSS : null;
			case FUNGAL -> roll < 0.7 ? MYCELIUM : roll < 0.76 ? SHROOM : null;
			case MARSH -> roll < 0.5 ? CLAY : null;
			case MESA -> roll < 0.03 ? AMETHYST : null;
			case PRAIRIE -> roll < 0.3 ? DRIPSTONE : null;
			case VOLCANIC -> roll < 0.18 ? MAGMA : roll < 0.21 ? OBSIDIAN : null;
			case DESERT -> roll < 0.4 ? this.look == 1 ? RED_SANDSTONE : SANDSTONE : null;
			default -> null;
		};
	}

	/** What grows on a cave's floor there, or null. */
	BlockState under(int x, int y, int z) {
		double roll = this.at(44, x, y, z);
		return switch (this.kind) {
			case FUNGAL -> roll < 0.05 ? RED_SHROOM : roll < 0.12 ? BROWN_SHROOM : null;
			case JUNGLE -> roll < 0.12 ? CARPET : null;
			default -> null;
		};
	}

	void column(Pen pen, int x, int z) {
		int top = this.ground(x, z);
		double patch = this.broad(17, x / 26.0, z / 26.0), wide = this.wide();
		boolean below = false, drowned = this.wet() && top < SEA + 1 || this.kind == OuterKind.MESA && this.river(x, z) || this.ruins.on(x, z);
		for (int y = -64; y <= top; y++) {
			if (y < -60 && (y == -64 || this.at(40, x, y, z) < 0.55)) {
				pen.set(x, y, z, BEDROCK);
				below = true;
				continue;
			}
			int deep = top - y;
			if (deep > (drowned ? 12 : 1) && this.cave(x, y, z, top, wide)) {
				boolean fire = y < (this.kind == OuterKind.VOLCANIC ? 6 : -50), water = this.kind == OuterKind.MARSH && y < 30;
				if (below && !fire && !water) {
					BlockState floor = this.floor(x, y - 1, z), up = this.under(x, y, z);
					if (floor != null) {
						pen.set(x, y - 1, z, floor);
					}
					if (up != null) {
						pen.set(x, y, z, up);
						below = false;
						continue;
					}
				}
				pen.set(x, y, z, fire ? LAVA : water ? WATER : Pen.AIR);
				below = false;
				continue;
			}
			pen.set(x, y, z, this.skin(x, y, z, deep, patch));
			below = true;
		}
		this.over(pen, x, z, top, patch);
	}

	/** What's on top of the ground there: water, ice or fire in the low places, and what grows by the block. */
	void over(Pen pen, int x, int z, int top, double patch) {
		double roll = this.at(18, x, z);
		boolean bare = this.ruins.on(x, z);
		switch (this.kind) {
			case ICE -> {
				for (int y = top + 1; y <= SEA; y++) {
					pen.set(x, y, z, y > SEA - 2 ? ICE : WATER);
				}
			}
			case DESERT -> {
				double[] pool = this.pool(x, z);
				if (pool != null && pool[0] < 1.0) {
					for (int y = top + 1; y <= 65; y++) {
						pen.set(x, y, z, WATER);
					}
				} else if (pool != null && pool[0] < 1.55) {
					if (roll < 0.35 && !bare) {
						pen.set(x, top + 1, z, roll < 0.05 ? FERN : SHORT);
					}
				} else if (roll < 0.012 && !bare && this.back(x, z) < 0.05) {
					boolean cactus = roll < 0.004;
					for (int y = 1; y <= (cactus ? 1 + (int) (3 * this.at(19, x, z)) : 1); y++) {
						pen.set(x, top + y, z, cactus ? CACTUS : roll < 0.008 ? DEAD : DRY);
					}
				}
			}
			case MESA -> {
				if (this.river(x, z)) {
					for (int y = top + 1; y <= 49; y++) {
						pen.set(x, y, z, WATER);
					}
				} else if (roll < 0.02 && !bare) {
					pen.set(x, top + 1, z, roll < 0.012 ? TALL_DRY : DEAD);
				}
			}
			case JUNGLE -> {
				for (int y = top + 1; y <= SEA; y++) {
					pen.set(x, y, z, WATER);
				}
				if (top > SEA && roll < 0.42 && !bare) {
					pen.set(x, top + 1, z, roll < 0.16 ? FERN : roll < 0.2 ? CARPET : SHORT);
				}
			}
			case PRAIRIE -> {
				for (int y = top + 1; y <= SEA; y++) {
					pen.set(x, y, z, WATER);
				}
				if (top > SEA && !bare) {
					// (flowers in long stripes, one kind to each)
					double stripe = this.broad(27, (x + z) / 90.0, (x - z) / 26.0);
					if (stripe > 0.6 && roll < 0.5) {
						pen.set(x, top + 1, z, FLOWERS[(int) (FLOWERS.length * this.soft(28, x / 300.0, z / 300.0) * 0.999)]);
					} else if (roll < 0.62) {
						pen.set(x, top + 1, z, this.look == 1 ? roll < 0.3 ? TALL_DRY : DRY : SHORT);
					}
				}
			}
			case MARSH -> {
				for (int y = top + 1; y <= SEA; y++) {
					pen.set(x, y, z, WATER);
				}
				if (top < SEA && roll < 0.05) {
					pen.set(x, SEA + 1, z, LILY);
				} else if (top >= SEA && patch >= 0.38 && roll < 0.22 && !bare) {
					pen.set(x, top + 1, z, roll < 0.015 ? FIREFLIES : roll < 0.03 ? BROWN_SHROOM : roll < 0.09 ? FERN : SHORT);
				}
			}
			case FUNGAL -> {
				for (int y = top + 1; y <= SEA; y++) {
					pen.set(x, y, z, WATER);
				}
				if (top > SEA && !bare) {
					if (roll < 0.05) {
						pen.set(x, top + 1, z, roll < 0.02 ? RED_SHROOM : BROWN_SHROOM);
					} else if (roll > 0.996) {
						pen.set(x, top, z, SHROOM);
					}
				}
			}
			case VOLCANIC -> {
				double[] cone = this.cone(x, z);
				if (cone != null && cone[0] < mouth(cone) && !bare) {
					for (int y = top + 1; y <= this.fire(cone); y++) {
						pen.set(x, y, z, LAVA);
					}
				} else {
					for (int y = top + 1; y <= SEA; y++) {
						pen.set(x, y, z, LAVA);
					}
					if (top > SEA && top < SEA + 3 || roll < 0.004) {
						pen.set(x, top, z, MAGMA);
					}
				}
			}			default -> {
			}

		}
	}

	// ---------------------------------------------------------------- what stands on it

	interface Stand {
		/** Something at ({@code x}, {@code z}) on ground {@code top} high, {@code cx} and {@code cz} its square. */
		void at(int x, int top, int z, int cx, int cz);
	}

	/** One place to each square {@code apart} wide, for {@code chance} of them, that could reach {@code reach} blocks into the chunk. */
	void each(Pen pen, int salt, int apart, int reach, double chance, Stand stand) {
		for (int cx = Math.floorDiv(pen.x0 - reach, apart); cx <= Math.floorDiv(pen.x0 + 15 + reach, apart); cx++) {
			for (int cz = Math.floorDiv(pen.z0 - reach, apart); cz <= Math.floorDiv(pen.z0 + 15 + reach, apart); cz++) {
				if (this.at(salt, cx, cz) >= chance) {
					continue;
				}
				int x = cx * apart + (int) (apart * this.at(salt + 1, cx, cz)), z = cz * apart + (int) (apart * this.at(salt + 2, cx, cz));
				if (pen.near(x, z, reach) && !this.ruins.on(x, z)) {
					stand.at(x, this.ground(x, z), z, cx, cz);
				}
			}
		}
	}

	void stands(Pen pen) {
		switch (this.kind) {
			case ICE -> {
				this.each(pen, 60, 34, 6, 0.42, (x, top, z, cx, cz) -> this.spike(pen, x, top, z, 5.0 + 22.0 * Math.pow(this.at(63, cx, cz), 2.0), BLUE, PACKED));
				if (this.look != 2) {
					this.each(pen, 70, 13, 4, 0.5, (x, top, z, cx, cz) -> {
						if (this.shelf(x, z) < 0.01 && top > SEA && this.broad(73, x / 90.0, z / 90.0) > 0.52) {
							this.fir(pen, x, top, z, 6 + (int) (8 * this.at(76, cx, cz)));
						}
					});
				}
			}
			case DESERT -> {
				this.each(pen, 60, 7, 6, 0.4, (x, top, z, cx, cz) -> {
					double[] pool = this.pool(x, z);
					if (pool != null && pool[0] > 1.05 && pool[0] < 1.5) {
						this.palm(pen, x, top, z, 5 + (int) (4 * this.at(63, cx, cz)), this.at(64, cx, cz) * 6.28);
					}
				});
				// arches where the wind has been through a back of rock
				this.each(pen, 70, 210, 22, 0.6, (x, top, z, cx, cz) -> this.arch(pen, x, z, 12.0 + 7.0 * this.at(73, cx, cz), this.at(74, cx, cz) * 3.14));
			}
			case MESA -> {
				this.each(pen, 60, 60, 7, 0.4, (x, top, z, cx, cz) -> {
					if (this.canyon(x, z) > 0.8) {
						this.hoodoo(pen, x, top, z, 8 + (int) (14 * this.at(63, cx, cz)));
					}
				});
				this.each(pen, 70, 26, 5, 0.18, (x, top, z, cx, cz) -> {
					if (this.canyon(x, z) > 0.8) {
						this.tree(pen, x, top, z, SPRUCE, SPRUCE_LEAF, 3 + (int) (3 * this.at(73, cx, cz)), 2.0, 0.6);
					}
				});
			}
			case JUNGLE -> {
				BlockState[] wood = WOODS[this.look % WOODS.length];
				this.each(pen, 60, 10, 5, 0.55, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.tree(pen, x, top, z, wood[0], wood[1], 4 + (int) (5 * this.at(63, cx, cz)), 2.4 + 1.4 * this.at(64, cx, cz), 0.6);
					}
				});
				this.each(pen, 70, 27, 13, 0.75, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.giant(pen, x, top, z, 19 + (int) (17 * this.at(73, cx, cz)), wood, cx, cz);
					}
				});
			}
			case PRAIRIE -> {
				this.each(pen, 60, 140, 9, 0.55, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.fin(pen, x, top, z, 9.0 + 16.0 * this.at(63, cx, cz), this.at(64, cx, cz) * 3.14);
					}
				});
				this.each(pen, 70, 64, 7, 0.35, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.tree(pen, x, top, z, ACACIA, ACACIA_LEAF, 6 + (int) (3 * this.at(73, cx, cz)), 4.6, 0.34);
					}
				});
			}
			case MARSH -> this.each(pen, 60, 11, 6, 0.42, (x, top, z, cx, cz) -> {
				if (top > SEA - 4) {
					this.stilts(pen, x, top, z, 5 + (int) (5 * this.at(63, cx, cz)), cx, cz);
				}
			});
			case FUNGAL -> {
				this.each(pen, 60, 24, 11, 0.62, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.mushroom(pen, x, top, z, 9 + (int) (17 * this.at(63, cx, cz)), cx, cz);
					}
				});
				this.each(pen, 70, 9, 3, 0.2, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.cap(pen, x, top + 2 + (int) (2 * this.at(73, cx, cz)), z, 2.2, 0, RED_CAP, top);
					}
				});
			}
			case VOLCANIC -> this.each(pen, 60, 46, 5, 0.4, (x, top, z, cx, cz) -> {
				if (top > SEA && this.cone(x, z) == null) {
					this.spike(pen, x, top, z, 6.0 + 16.0 * Math.pow(this.at(63, cx, cz), 1.6), this.look == 1 ? AMETHYST : OBSIDIAN, BASALT);
				}
			});
			default -> {
			}
		}
	}

	/** A spike of {@code skin} with {@code heart} in it, leaning a little. */
	void spike(Pen pen, int px, int top, int pz, double tall, BlockState heart, BlockState skin) {
		double lx = (this.at(81, px, pz) - 0.5) * tall * 0.4, lz = (this.at(82, px, pz) - 0.5) * tall * 0.4, foot = 1.2 + tall * 0.12;
		for (int y = -3; y <= tall; y++) {
			double t = Math.max(0.0, y / tall), wide = foot * (1.0 - t) + 0.4;
			int mx = (int) Math.round(px + lx * t), mz = (int) Math.round(pz + lz * t), reach = (int) Math.ceil(wide);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					double r = Math.hypot(dx, dz);
					if (r <= wide) {
						pen.set(mx + dx, top + y, mz + dz, r < wide * 0.5 ? heart : skin);
					}
				}
			}
		}
	}

	/** A round-headed tree. */
	void tree(Pen pen, int x, int top, int z, BlockState log, BlockState leaf, int tall, double round, double flat) {
		int reach = (int) Math.ceil(round) + 1;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dy = -reach; dy <= reach; dy++) {
					double off = Math.sqrt(dx * dx + dz * dz + dy * dy / (flat * flat)) + (this.at(83, x + dx, dy, z + dz) - 0.5) * 0.9;
					if (off <= round) {
						pen.grow(x + dx, top + tall + dy, z + dz, leaf);
					}
				}
			}
		}
		for (int y = 1; y <= tall; y++) {
			pen.set(x, top + y, z, log);
		}
		pen.set(x, top, z, DIRT);
	}

	void fir(Pen pen, int x, int top, int z, int tall) {
		for (int y = 3; y <= tall + 1; y++) {
			double wide = (tall + 1.5 - y) * 0.36 * (y % 2 == 0 ? 1.0 : 0.65);
			int reach = (int) Math.ceil(wide);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					if (Math.hypot(dx, dz) <= wide + 0.2) {
						pen.grow(x + dx, top + y, z + dz, SPRUCE_LEAF);
					}
				}
			}
		}
		for (int y = 1; y <= tall; y++) {
			pen.set(x, top + y, z, SPRUCE);
		}
	}

	/** A palm: a leaning trunk, and leaves in a star. */
	void palm(Pen pen, int x, int top, int z, int tall, double lean) {
		int hx = x, hz = z;
		for (int y = 1; y <= tall; y++) {
			double t = y / (double) tall;
			hx = (int) Math.round(x + Math.cos(lean) * t * t * 2.4);
			hz = (int) Math.round(z + Math.sin(lean) * t * t * 2.4);
			pen.set(hx, top + y, hz, PALM);
		}
		pen.grow(hx, top + tall + 1, hz, PALM_LEAF);
		for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
			int far = way[0] != 0 && way[1] != 0 ? 2 : 3;
			for (int i = 1; i <= far; i++) {
				pen.grow(hx + way[0] * i, top + tall + (i == far ? 0 : 1), hz + way[1] * i, PALM_LEAF);
			}
		}
	}

	/** A trunk four blocks round with roots standing out of it, crowns up its length and leaves hanging off them. */
	void giant(Pen pen, int x, int top, int z, int tall, BlockState[] wood, int cx, int cz) {
		for (int y = -2; y <= tall; y++) {
			double wide = y < 5 ? 3.1 - y * 0.28 : 1.6;
			int reach = (int) Math.ceil(wide);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					double r = Math.hypot(dx, dz);
					if (r <= wide && (r <= 1.7 || dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz))) {
						pen.set(x + dx, top + y, z + dz, wood[0]);
					}
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			double turn = 6.28 * this.at(84 + i, cx, cz), out = i == 0 ? 0.0 : 5.0 + 3.0 * this.at(88 + i, cx, cz), up = i == 0 ? tall : tall * (0.55 + 0.13 * i), round = i == 0 ? 5.6 : 3.6;
			int hx = (int) Math.round(x + Math.cos(turn) * out), hz = (int) Math.round(z + Math.sin(turn) * out), hy = top + (int) up, reach = (int) Math.ceil(round) + 1;
			for (int s = 0; s <= out; s++) {
				pen.set((int) Math.round(x + Math.cos(turn) * s), hy - (int) ((out - s) * 0.5), (int) Math.round(z + Math.sin(turn) * s), wood[0]);
			}
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					for (int dy = -3; dy <= 3; dy++) {
						double off = Math.sqrt(dx * dx + dz * dz + dy * dy * 3.4) + (this.at(83, hx + dx, dy + i * 9, hz + dz) - 0.5) * 1.2;
						if (off <= round) {
							pen.grow(hx + dx, hy + dy, hz + dz, wood[1]);
						}
					}
					if (Math.hypot(dx, dz) <= round - 0.6 && this.at(92, hx + dx, hz + dz) < 0.07) {
						for (int hang = 2; hang < 5 + 6 * this.at(93, hx + dx, hz + dz); hang++) {
							pen.grow(hx + dx, hy - hang, hz + dz, wood[1]);
						}
					}
				}
			}
		}
	}

	/** A tree on stilts, standing in the wet. */
	private void stilts(Pen pen, int x, int top, int z, int tall, int cx, int cz) {
		int foot = Math.max(top, SEA) + 2;
		BlockState log = this.look == 1 ? PALE : MANGROVE, leaf = this.look == 1 ? PALE_LEAF : MANGROVE_LEAF;
		this.tree(pen, x, foot, z, log, leaf, tall, 2.6 + 1.3 * this.at(64, cx, cz), 0.55);
		pen.set(x, foot, z, log);
		for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			int rx = x + way[0], rz = z + way[1], ground = this.ground(rx, rz), fx = x + way[0] * 2, fz = z + way[1] * 2, far = this.ground(fx, fz);
			for (int y = foot; y > Math.max(ground, foot - 2); y--) {
				this.root(pen, rx, y, rz);
			}
			for (int y = foot - 2; y > far; y--) {
				this.root(pen, fx, y, fz);
			}
		}
		for (int y = foot - 1; y > top; y--) {
			this.root(pen, x, y, z);
		}
	}

	private void root(Pen pen, int x, int y, int z) {
		pen.set(x, y, z, y <= SEA ? ROOTS.setValue(BlockStateProperties.WATERLOGGED, true) : ROOTS);
	}

	/** A fin of stone stood on its edge. */
	private void fin(Pen pen, int px, int top, int pz, double tall, double turn) {
		double c = Math.cos(turn), s = Math.sin(turn), wide = tall * 0.33;
		for (int dx = -8; dx <= 8; dx++) {
			for (int dz = -8; dz <= 8; dz++) {
				double a = dx * c + dz * s, b = -dx * s + dz * c;
				if (Math.abs(b) > 1.3 || Math.abs(a) > wide) {
					continue;
				}
				double high = tall * (1.0 - Math.pow(Math.abs(a - wide * 0.3) / (wide * 1.35), 2.0)) - Math.abs(b) * 1.5 + this.at(94, px + dx, pz + dz);
				for (int y = -4; y <= high; y++) {
					pen.set(px + dx, top + y, pz + dz, y > high - 2 && this.look == 0 ? MOSS : this.at(95, px + dx, y, pz + dz) < 0.4 ? ANDESITE : DIORITE);
				}
			}
		}
	}

	/** An arch of rock over the sand. */
	void arch(Pen pen, int px, int pz, double round, double turn) {
		int base = this.ground(px, pz) - 2;
		double c = Math.cos(turn), s = Math.sin(turn);
		for (int dx = -21; dx <= 21; dx++) {
			for (int dz = -21; dz <= 21; dz++) {
				double a = dx * c + dz * s, b = -dx * s + dz * c;
				if (Math.abs(b) > 3.2 || Math.abs(a) > round + 3.5) {
					continue;
				}
				for (int y = -6; y <= round + 3; y++) {
					double off = Math.hypot(a, y) - round, thick = 2.6 + 1.1 * this.solid(96, (px + dx) / 5.0, y / 5.0, (pz + dz) / 5.0) - (y > 0 ? 0.05 * y : -0.4);
					if (off * off + b * b < thick * thick) {
						pen.set(px + dx, base + y, pz + dz, (base + y & 3) == 0 ? this.look == 1 ? RED_CUT : CUT : this.look == 1 ? RED_SANDSTONE : SANDSTONE);
					}
				}
			}
		}
	}

	/** A pillar of banded clay with a harder cap on it. */
	private void hoodoo(Pen pen, int px, int top, int pz, int tall) {
		for (int y = -3; y <= tall; y++) {
			double wide = y > tall - 3 ? 2.9 : 1.3 + 0.9 * this.soft(97, y / 3.0, px) + Math.max(0.0, 2 - y) * 0.4;
			for (int dx = -4; dx <= 4; dx++) {
				for (int dz = -4; dz <= 4; dz++) {
					if (Math.hypot(dx, dz) <= wide) {
						pen.set(px + dx, top + y, pz + dz, y > tall - 3 ? GRANITE : this.band(px, top + y, pz));
					}
				}
			}
		}
	}

	private void mushroom(Pen pen, int x, int top, int z, int tall, int cx, int cz) {
		double kind = this.at(64, cx, cz), lean = this.at(65, cx, cz) * 6.28, round = 4.0 + tall * 0.23;
		BlockState cap = this.look == 1 ? kind < 0.45 ? WARPED_CAP : kind < 0.75 ? CRIMSON_CAP : BROWN_CAP : kind < 0.4 ? RED_CAP : kind < 0.75 ? BROWN_CAP : WARPED_CAP;
		int hx = x, hz = z;
		for (int y = -1; y <= tall; y++) {
			double t = Math.max(0.0, y / (double) tall), bend = Math.sin(t * 1.57) * tall * 0.14;
			hx = (int) Math.round(x + Math.cos(lean) * bend);
			hz = (int) Math.round(z + Math.sin(lean) * bend);
			int thick = tall > 15 ? 1 : 0;
			for (int dx = 0; dx <= thick; dx++) {
				for (int dz = 0; dz <= thick; dz++) {
					pen.set(hx + dx, top + y, hz + dz, STEM);
				}
			}
		}
		this.cap(pen, hx, top + tall, hz, Math.min(round, 9.5), kind < 0.4 ? 0 : kind < 0.75 ? 1 : 2, cap, top + tall);
	}

	/** A mushroom's cap over ({@code x}, {@code y}, {@code z}): a dome, a plate or a bell; with a stem down to {@code foot} under it when that's lower. */
	void cap(Pen pen, int x, int y, int z, double round, int shape, BlockState cap, int foot) {
		for (int s = foot; s < y; s++) {
			pen.set(x, s, z, STEM);
		}
		int reach = (int) Math.ceil(round);
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				double r = Math.hypot(dx, dz) / round;
				if (r > 1.0) {
					continue;
				}
				double over = switch (shape) {
					case 0 -> Math.sqrt(1.0 - r * r) * round * 0.62;
					case 1 -> (1.0 - r * r) * round * 0.22 + (r > 0.8 ? 0.8 : 0.0);
					default -> Math.sqrt(1.0 - r * r) * round * 0.95 - round * 0.35;
				};
				int high = (int) Math.round(over), low = shape == 1 ? high - 1 : r > 0.82 ? high - 2 : high - 1;
				for (int dy = low; dy <= high; dy++) {
					pen.grow(x + dx, y + dy, z + dz, cap);
				}
				// (gills under it, some of them lit)
				if (shape != 0 && r < 0.7 && this.at(98, x + dx, z + dz) < 0.09) {
					pen.grow(x + dx, y + low - 1, z + dz, SHROOM);
				}
			}
		}
		if (round > 4.0) {
			pen.set(x, y + (shape == 2 ? 1 : 0), z, SHROOM);
		}
	}

	// ---------------------------------------------------------------- ore

	/** One ore ({@code id}): how many veins to a chunk, how many blocks at the most, and between what heights. */
	record Vein(String id, double count, int size, int least, int most) {
	}

	static Vein vein(String id, double count, int size, int least, int most) {
		return new Vein(id, count, size, least, most);
	}

	/** Each kind of world is rich in ores of its own, and poor in the rest. */
	Vein[] veins() {
		return switch (this.kind) {
			case ICE -> new Vein[] {vein("diamond", 7.0, 7, -58, 34), vein("lapis", 8.0, 8, -40, 60), vein("iron", 6.0, 8, -30, 70), vein("coal", 4.0, 9, 0, 80)};
			case DESERT -> new Vein[] {vein("gold", 11.0, 9, -50, 64), vein("copper", 10.0, 12, -10, 80), vein("iron", 6.0, 8, -30, 60), vein("redstone", 4.0, 7, -58, 10)};
			case MESA -> new Vein[] {vein("gold", 9.0, 9, -40, 110), vein("redstone", 13.0, 9, -58, 40), vein("iron", 13.0, 10, -30, 120), vein("diamond", 2.0, 5, -58, 0)};
			case JUNGLE -> new Vein[] {vein("emerald", 9.0, 5, -40, 90), vein("copper", 12.0, 13, -10, 90), vein("coal", 9.0, 11, 0, 90), vein("iron", 5.0, 8, -30, 60)};
			case PRAIRIE -> new Vein[] {vein("iron", 17.0, 12, -40, 80), vein("coal", 14.0, 14, 0, 90), vein("copper", 6.0, 10, -10, 70), vein("lapis", 2.0, 6, -40, 30)};
			case MARSH -> new Vein[] {vein("lapis", 10.0, 9, -50, 40), vein("coal", 15.0, 13, -10, 60), vein("gold", 4.0, 7, -50, 30), vein("redstone", 6.0, 8, -58, 20)};
			case FUNGAL -> new Vein[] {vein("redstone", 15.0, 10, -58, 50), vein("emerald", 6.0, 4, -40, 60), vein("copper", 7.0, 10, -10, 70), vein("diamond", 3.0, 6, -58, 10)};
			case VOLCANIC -> new Vein[] {vein("diamond", 6.0, 6, -58, 30), vein("iron", 14.0, 11, -40, 90), vein("gold", 7.0, 8, -50, 60), vein("debris", 0.9, 2, -50, 14)};
			default -> throw new IllegalStateException(this.kind + " is OddLand's");
		};
	}

	/** Whether an ore can take the place of {@code was} at {@code y}. */
	boolean bears(BlockState was, int y) {
		return was == STONE || was == TUFF || was == BLACKSTONE || was == BASALT || was == GRANITE || was == ANDESITE || was == DRIPSTONE || was == PACKED_MUD
			|| this.kind == OuterKind.MESA && was != Pen.AIR && was != WATER && y < 60 && was != BEDROCK;
	}

	private void ores(Pen pen) {
		int x0 = pen.x0, z0 = pen.z0;
		Vein[] all = this.veins();
		for (int v = 0; v < all.length; v++) {
			Vein vein = all[v];
			boolean debris = vein.id.equals("debris");
			BlockState plain = Pen.block(debris ? "ancient_debris" : vein.id + "_ore"), deep = debris ? plain : Pen.block("deepslate_" + vein.id + "_ore");
			int veins = (int) (vein.count + this.at(100 + v, x0, z0));
			for (int i = 0; i < veins; i++) {
				double x = x0 + 16 * this.at(110 + v, x0 + i, z0), z = z0 + 16 * this.at(120 + v, x0, z0 + i), y = lerp(this.at(130 + v, x0 + i, z0 + i), vein.least, vein.most);
				int size = 2 + (int) ((vein.size - 1) * this.at(140 + v, x0 + i, z0 - i));
				for (int n = 0; n < size; n++) {
					int bx = (int) Math.floor(x + 2.4 * (this.at(150, n, i, x0 + v) - 0.5)), by = (int) Math.floor(y + 2.0 * (this.at(151, n, i, z0 + v) - 0.5)),
						bz = (int) Math.floor(z + 2.4 * (this.at(152, n, i, x0 - z0 + v) - 0.5));
					BlockState was = pen.get(bx, by, bz);
					if (was == DEEPSLATE) {
						pen.set(bx, by, bz, deep);
					} else if (this.bears(was, by)) {
						pen.set(bx, by, bz, plain);
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- somewhere to come down

	/** A place to come down near ({@code x}, {@code z}), looked for outward: dry, about level, with room to stand. The block to stand in. */
	BlockPos landing(int x, int z) {
		for (int ring = 0; ring < 90; ring++) {
			int far = ring * 9, tries = ring == 0 ? 1 : Math.min(28, 6 + ring * 2);
			for (int i = 0; i < tries; i++) {
				double turn = Math.PI * 2.0 * (i + this.at(160, x + ring, z)) / tries;
				int px = x + (int) Math.round(Math.cos(turn) * far), pz = z + (int) Math.round(Math.sin(turn) * far), here = this.ground(px, pz);
				if (this.stands(px, pz, here)) {
					return new BlockPos(px, here + 1, pz);
				}
			}
		}
		return new BlockPos(x, this.top(x, z) + 1, z);
	}

	boolean stands(int x, int z, int here) {
		if (this.top(x, z) > here || here <= SEA && this.wet() || this.kind == OuterKind.MESA && this.river(x, z) || this.ruins.on(x, z)) {
			return false;
		}
		double[] cone = this.kind == OuterKind.VOLCANIC ? this.cone(x, z) : null, pool = this.kind == OuterKind.DESERT ? this.pool(x, z) : null;
		if (cone != null || pool != null && pool[0] < 1.6) {
			return false;
		}
		for (int[] by : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
			if (Math.abs(this.ground(x + by[0], z + by[1]) - here) > 1) {
				return false;
			}
		}
		return true;
	}
}
