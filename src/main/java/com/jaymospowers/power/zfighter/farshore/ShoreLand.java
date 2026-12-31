package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The ground of the Far Shore's six worlds, worked out from the seed and a place alone: any column can be asked for without a
 * chunk being made, and a chunk is made whole without asking another.
 * <ul>
 * <li><b>Halfday</b>: east is noon (cracked red ground over fire), west is midnight (snow and blue ice), and between them the strip of
 * evening, with grass, trees and slow rivers ({@link #band}).</li>
 * <li><b>Fathom</b>: a sea with no floor in sight, weed mats floating on it, some with trees, and drowned peaks under it.</li>
 * <li><b>Twain</b>: two round lands facing each other across {@code 2 * (}{@link ShoreWorld#MIDDLE}{@code  - ground)} blocks. The one over
 * your head is laid upside down; its own right-way-up self is {@link ShoreWorld#OTHER} blocks south, with this one over it. Pillars
 * run from one to the other.</li>
 * <li><b>Cullet</b>: dunes crusted with glass, spires where lightning struck, and glass-walled pipes going down where it went in.</li>
 * <li><b>Longbone</b>: plains of hide and hair, ribs like bridges along its spine, and red caves.</li>
 * <li><b>The Works</b>: blocks of halls, gears, stacks and furnaces with streets between, and lower halls under them.</li>
 * </ul>
 */
public final class ShoreLand {
	/** Fathom's sea, and Halfday's rivers. */
	public static final int SEA = 110, RIVER = 62;
	/** Twain: how far out its lands go, and where the edge begins to fall away. */
	public static final int LAND = 1500;
	private static final int EDGE = 220;
	/** The Works: its streets' level, how wide a block of it is, and its streets. */
	public static final int STREET = 64;
	static final int CELL = 80, ROAD = 12;
	/** The Works: which block of it the {@link ShoreCradle} has. */
	static final int CRADLE_X = 3, CRADLE_Z = 1;
	/** Longbone: how far apart its spines and its ribs are, and how big round the ribs go. */
	static final int SPINE = 640, RIB = 96, RIBS = 88;
	/** How far apart the wells of Twain are: where the air goes up. */
	static final int WELL = 150;
	/** How wide Twain's Eye is: the hole in the land overhead, right over its middle (a radius). */
	static final double EYE = 24.0;

	private static final ShoreLand[] LAST = new ShoreLand[ShoreWorld.values().length];

	private final ShoreWorld world;
	/** The survivors' camp on it, whose ground is kept flat and empty (null on Halfday, which has the town). */
	private final @Nullable ShoreCamp camp;
	private final long seed;

	private ShoreLand(ShoreWorld world, long seed) {
		this.world = world;
		this.camp = ShoreCamp.of(world);
		this.seed = seed ^ (world.ordinal() + 1) * 0x9E3779B97F4A7C15L;
	}

	/** {@code world}'s land for the world seed {@code seed}. */
	public static ShoreLand of(ShoreWorld world, long seed) {
		ShoreLand last = LAST[world.ordinal()];
		if (last == null || last.seed != (seed ^ (world.ordinal() + 1) * 0x9E3779B97F4A7C15L)) {
			last = new ShoreLand(world, seed);
			LAST[world.ordinal()] = last;
		}
		return last;
	}

	/** {@code world}'s land for whatever seed was last asked for. */
	static ShoreLand any(ShoreWorld world) {
		ShoreLand last = LAST[world.ordinal()];
		return last == null ? of(world, 0L) : last;
	}

	// ---------------------------------------------------------------- noise

	private static double unit(long h) {
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** 0 to 1, the same always at a place, for each {@code salt}. */
	double at(int salt, int x, int z) {
		return unit(this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL);
	}

	double at(int salt, int x, int y, int z) {
		return unit(this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L);
	}

	private static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	/** Smooth noise, 0 to 1, one bump to a block of {@code x} and {@code z}. */
	double soft(int salt, double x, double z) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), v = smooth(z - z0);
		double a = this.at(salt, x0, z0), b = this.at(salt, x0 + 1, z0), c = this.at(salt, x0, z0 + 1), d = this.at(salt, x0 + 1, z0 + 1);
		return a + (b - a) * u + (c - a + (a - b - c + d) * u) * v;
	}

	/** The same in three octaves. */
	double broad(int salt, double x, double z) {
		return this.soft(salt, x, z) * 0.58 + this.soft(salt + 1, x * 2.13 + 31.7, z * 2.13 - 11.3) * 0.28 + this.soft(salt + 2, x * 4.4 - 5.1, z * 4.4 + 17.9) * 0.14;
	}

	double solid(int salt, double x, double y, double z) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), w = smooth(y - y0), v = smooth(z - z0), out = 0.0;
		for (int i = 0; i < 8; i++) {
			int a = i & 1, b = i >> 1 & 1, c = i >> 2;
			out += this.at(salt, x0 + a, y0 + b, z0 + c) * (a == 1 ? u : 1.0 - u) * (b == 1 ? w : 1.0 - w) * (c == 1 ? v : 1.0 - v);
		}
		return out;
	}

	private static double ease(double t) {
		return smooth(Math.clamp(t, 0.0, 1.0));
	}

	/** How near the middle of a winding line {@code x}, {@code z} is, 0 on it, 1 well off it. */
	private double line(int salt, double x, double z, double wide) {
		return Math.min(1.0, Math.abs(this.soft(salt, x, z) * 0.7 + this.soft(salt + 1, x * 2.0, z * 2.0) * 0.3 - 0.5) / wide);
	}

	/** Ground {@code h} high there, brought down (or up) to the camp's as it nears it. */
	private double level(double h, int x, int z) {
		return h + (this.camp.y - h) * ease((ShoreCamp.REACH + 26.0 - this.camp.off(x, z)) / 24.0);
	}

	/** Whether that's in the camp, or within {@code more} blocks of it. */
	private boolean camp(int x, int z, double more) {
		return this.camp != null && this.camp.off(x, z) < ShoreCamp.REACH + more || this.world == ShoreWorld.LONGBONE && LongboneDig.off(x, z) < LongboneDig.REACH + more;
	}

	// ---------------------------------------------------------------- how high

	/** The top block of the ground at a place (Fathom: of the sea's bed; Twain: of the land under it, or far down where there's none). */
	public int ground(int x, int z) {
		return switch (this.world) {
			case HALFDAY -> this.halfday(x, z);
			case FATHOM -> this.bed(x, z);
			case TWAIN -> z > ShoreWorld.OTHER / 2 ? this.twain(1, x, z - ShoreWorld.OTHER) : this.twain(0, x, z);
			case CULLET -> this.dunes(x, z);
			case LONGBONE -> this.hide(x, z);
			case WORKS -> STREET;
		};
	}

	/** Halfday, from night to noon: 0 snow, 1 frost, 2 evening, 3 dry, 4 burning. */
	static int band(int x, int z) {
		double d = ShoreWorld.day(x + 26.0 * Math.sin(z / 61.0) + 17.0 * Math.sin(z / 23.0 + 1.3));
		return d < 0.2 ? 0 : d < 0.36 ? 1 : d < 0.66 ? 2 : d < 0.84 ? 3 : 4;
	}

	private int halfday(int x, int z) {
		double day = ShoreWorld.day(x);
		double hills = (this.broad(1, x / 150.0, z / 150.0) - 0.42) * 46.0;
		double wild = Math.max(0.0, Math.abs(day - 0.5) - 0.22) * 2.6;
		double h = 68.0 + hills * (0.45 + wild);
		// flat stony tables on the burning side
		if (day > 0.7) {
			double table = Math.floor(h / 9.0) * 9.0 + 4.0;
			h += (table - h) * 0.75 * ease((day - 0.7) / 0.2);
			// and cracks with fire in them
			double crack = this.line(4, x / 120.0, z / 120.0, 0.035);
			h -= (1.0 - ease(crack)) * 34.0 * ease((day - 0.78) / 0.12);
		} else if (day > 0.26) {
			double river = this.line(6, x / 190.0, z / 190.0, 0.075);
			double deep = ease((0.7 - day) / 0.05) * ease((day - 0.26) / 0.06);
			h += (Math.min(h, 58.0 + 12.0 * river) - h) * (1.0 - ease(river)) * deep;
		}
		// the town's own ground, flat, with the land coming down to it all round
		double off = Math.hypot(x - ShoreTown.X, z - ShoreTown.Z);
		h += (ShoreTown.Y - h) * ease((ShoreTown.REACH + 44.0 - off) / 40.0);
		return (int) Math.round(h);
	}

	private int bed(int x, int z) {
		double h = -46.0 + this.broad(1, x / 90.0, z / 90.0) * 26.0;
		// one peak to a square, some of them
		int cx = Math.floorDiv(x, 210), cz = Math.floorDiv(z, 210);
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				double roll = this.at(4, cx + i, cz + j);
				if (roll < 0.35) {
					continue;
				}
				double px = (cx + i + 0.25 + 0.5 * this.at(5, cx + i, cz + j)) * 210.0, pz = (cz + j + 0.25 + 0.5 * this.at(6, cx + i, cz + j)) * 210.0;
				double off = Math.hypot(x - px, z - pz) / (75.0 + 45.0 * roll), top = 5.0 + 58.0 * this.at(7, cx + i, cz + j);
				if (off < 1.0) {
					double rough = 0.75 + 0.5 * this.broad(8, x / 17.0, z / 17.0);
					h = Math.max(h, -46.0 + (top + 46.0) * Math.pow(1.0 - off, 1.35) * rough);
				}
			}
		}
		return Math.min(SEA - 34, (int) Math.round(h));
	}

	/** How thick the weed is there over the water: under 0 there's none. */
	double weed(int x, int z) {
		double weed = (this.broad(11, x / 74.0, z / 74.0) - 0.585) * 40.0;
		// (thick, and level, under the camp)
		return weed + (3.0 - weed) * ease((ShoreCamp.REACH + 10.0 - this.camp.off(x, z)) / 8.0);
	}

	/** One of Twain's lands ({@code which}: 0 the green, 1 the red) as it stands right way up. */
	int twain(int which, int x, int z) {
		double off = Math.hypot(x, z);
		if (off > LAND) {
			return -200;
		}
		double h = 56.0 + this.broad(1 + which * 10, x / 130.0, z / 130.0) * 30.0 + (this.broad(4 + which * 10, x / 38.0, z / 38.0) - 0.5) * 7.0;
		// down in the middle: a flat to come in on
		h += (62.0 - h) * ease((90.0 - off) / 60.0);
		if (which == 0) {
			h = this.level(h, x, z);
		}
		return (int) Math.round(h - ease((off - LAND + EDGE) / EDGE) * 26.0);
	}

	/** How deep one of Twain's lands goes under its ground: thin at the edge. */
	private int thick(int x, int z) {
		double off = Math.hypot(x, z), rough = this.broad(31, x / 30.0, z / 30.0);
		return off > LAND ? 0 : (int) Math.round(6.0 + 70.0 * ease((LAND - off) / 420.0) + rough * 16.0);
	}

	private int dunes(int x, int z) {
		double wide = this.broad(1, x / 260.0, z / 260.0) * 26.0;
		double along = (x * 0.8 + z * 0.6) / 58.0 + this.broad(4, x / 140.0, z / 140.0) * 2.4;
		double wave = along - Math.floor(along);
		// slow up one side, quick down the other
		double dune = wave < 0.74 ? smooth(wave / 0.74) : smooth((1.0 - wave) / 0.26);
		return (int) Math.round(this.level(56.0 + wide + dune * (7.0 + 9.0 * this.soft(7, x / 170.0, z / 170.0)), x, z));
	}

	private int hide(int x, int z) {
		return (int) Math.round(LongboneDig.ground(this.wild(x, z), x, z));
	}

	/** The top block of Longbone's ground as it was before anybody came to dig there. */
	public int before(int x, int z) {
		return (int) Math.round(this.wild(x, z));
	}

	private double wild(int x, int z) {
		double h = 64.0 + this.broad(1, x / 190.0, z / 190.0) * 34.0;
		// folds in it
		h -= (1.0 - ease(this.line(4, x / 46.0, z / 46.0, 0.09))) * 4.0;
		// it rises along the spine
		double from = Math.abs(x - Math.rint((double) x / SPINE) * SPINE);
		return this.level(h + 13.0 * ease((60.0 - from) / 60.0), x, z);
	}

	// ---------------------------------------------------------------- a piece of it, on the joined land ({@code pangaea.PangaeaSource})

	/** What level of {@code world}'s comes to the joined land's sea. */
	public static int seaOf(ShoreWorld world) {
		return world == ShoreWorld.FATHOM ? SEA : RIVER + 1;
	}

	/** Which part of {@code world} a piece is taken from (its middle, x and z), by two rolls: well away from anything built there, and where it's most itself. */
	public static int[] part(ShoreWorld world, double a, double b) {
		int z = (int) ((b < 0.5 ? -1 : 1) * (2600 + 9000 * Math.abs(b - 0.5) * 2.0));
		return switch (world) {
			// (across the strip, with night down one side of it or noon down the other)
			case HALFDAY -> new int[] {(int) (a * 300.0 - 150.0), z};
			// (one of its two lands, clear of the hole in the middle and of the edge)
			case TWAIN -> new int[] {(int) (Math.cos(a * Math.PI * 2.0) * 640.0), (int) (Math.sin(a * Math.PI * 2.0) * 640.0) + (b < 0.5 ? 0 : ShoreWorld.OTHER)};
			// (its spine down the middle)
			case LONGBONE -> new int[] {(int) Math.round(a * 8.0 - 4.0) * SPINE, z};
			default -> new int[] {(int) ((a - 0.5) * 16000.0), z};
		};
	}

	/** How high to look for what stands on ground at {@code ground}: Twain's other land isn't on it. */
	public int over(int ground) {
		return this.world == ShoreWorld.TWAIN ? ground + 14 : 300;
	}

	// ---------------------------------------------------------------- blocks

	static BlockState block(String id) {
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
		if (block == Blocks.AIR && !id.equals("air")) {
			throw new IllegalStateException("no such block: " + id);
		}
		BlockState state = block.defaultBlockState();
		return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
	}

	/** Every block the land is made of. */
	static final class Of {
		static final BlockState AIR = block("air"), STONE = block("stone"), DEEPSLATE = block("deepslate"), BEDROCK = block("bedrock"), WATER = block("water"),
			LAVA = block("lava"), MAGMA = block("magma_block"), DIRT = block("dirt"), GRASS = block("grass_block"), COARSE = block("coarse_dirt"), PODZOL = block("podzol"),
			GRAVEL = block("gravel"), SNOW = block("snow_block"), PACKED = block("packed_ice"), ICE = block("ice"), BLUE = block("blue_ice"), RED_SAND = block("red_sand"), TERRACOTTA = block("terracotta"),
			ORANGE = block("orange_terracotta"), RED = block("red_terracotta"), BROWN = block("brown_terracotta"), YELLOW = block("yellow_terracotta"), BLACK = block("black_terracotta"),
			SHORT = block("short_grass"), FERN = block("fern"), DEAD = block("dead_bush"), DRY = block("short_dry_grass"), TALL_DRY = block("tall_dry_grass"),
			POPPY = block("orange_tulip"), CORNFLOWER = block("cornflower"), OAK = block("dark_oak_log"), OAK_LEAF = block("dark_oak_leaves"), SPRUCE = block("spruce_log"),
			SPRUCE_LEAF = block("spruce_leaves"), ACACIA = block("acacia_log"), ACACIA_LEAF = block("acacia_leaves"), TUFF = block("tuff"), PRISMARINE = block("prismarine"),
			DARK_PRISMARINE = block("dark_prismarine"), LAMP = block("sea_lantern"), MOSS = block("moss_block"), MOSS_CARPET = block("moss_carpet"), ROOTS = block("mangrove_roots"),
			MUD_ROOTS = block("muddy_mangrove_roots"), MANGROVE = block("mangrove_log"), MANGROVE_LEAF = block("mangrove_leaves"), AZALEA = block("azalea_leaves"),
			FLOWERING = block("flowering_azalea_leaves"), RUST = block("orange_wool"), GRANITE = block("granite"), CHERRY = block("cherry_log"), CALCITE = block("calcite"),
			SAND = block("sand"), SANDSTONE = block("sandstone"), GLASS = block("glass"), PALE_GLASS = block("light_blue_stained_glass"),
			CYAN_GLASS = block("cyan_stained_glass"), WHITE_GLASS = block("white_stained_glass"), TINTED = block("tinted_glass"), BONE = block("bone_block"), PACKED_MUD = block("packed_mud"),
			WART = block("nether_wart_block"), NETHERRACK = block("netherrack"), MANGROVE_PLANKS = block("stripped_mangrove_wood"), SHROOM = block("shroomlight"),
			BLACKSTONE = block("blackstone"), TILES = block("deepslate_tiles"), CRACKED = block("cracked_deepslate_tiles"), POLISHED = block("polished_deepslate"),
			BRICKS = block("polished_blackstone_bricks"), BASALT = block("polished_basalt"), TUFF_BRICKS = block("tuff_bricks"), GRAY = block("gray_concrete"), COPPER = block("waxed_cut_copper"),
			WEATHERED = block("waxed_weathered_cut_copper"), CHISELED = block("waxed_chiseled_copper"), ORANGE_GLASS = block("orange_stained_glass"), FROG = block("ochre_froglight");
		static final BlockState[] BANDS = {ORANGE, TERRACOTTA, RED, TERRACOTTA, YELLOW, BROWN, ORANGE, RED};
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
				int x = pen.x0 + (i & 15), z = pen.z0 + (i >> 4);
				switch (this.world) {
					case HALFDAY -> this.halfdayColumn(pen, x, z);
					case FATHOM -> this.fathomColumn(pen, x, z);
					case TWAIN -> this.twainColumn(pen, x, z);
					case CULLET -> this.culletColumn(pen, x, z);
					case LONGBONE -> this.longboneColumn(pen, x, z);
					case WORKS -> this.worksColumn(pen, x, z);
				}
			}
			this.ores(pen);
			switch (this.world) {
				case HALFDAY -> this.halfdayTrees(pen);
				case FATHOM -> this.fathomTrees(pen);
				case TWAIN -> this.twainTrees(pen);
				case CULLET -> this.spires(pen);
				default -> {
				}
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

	/** Caves: winding ways, wider the lower {@code y} is; the top few blocks of ground are left whole but where one comes up. */
	private boolean cave(int x, int y, int z, int top, double wide) {
		if (y < -58 || y > top) {
			return false;
		}
		double a = this.solid(41, x / 34.0, y / 22.0, z / 34.0) - 0.5, b = this.solid(42, x / 34.0, y / 22.0, z / 34.0) - 0.5;
		double tight = y > top - 7 ? 0.35 : 1.0;
		return a * a + b * b < wide * tight * (0.6 + 0.4 * ease((top - y) / 60.0));
	}

	private void bottom(Pen pen, int x, int z) {
		for (int y = -64; y < -60; y++) {
			if (y == -64 || this.at(40, x, y, z) < 0.55) {
				pen.set(x, y, z, Of.BEDROCK);
			}
		}
	}

	private void halfdayColumn(Pen pen, int x, int z) {
		int top = this.halfday(x, z), band = band(x, z);
		double roll = this.at(12, x, z), patch = this.broad(13, x / 24.0, z / 24.0);
		boolean wet = (band == 1 || band == 2) && top < RIVER, town = ShoreTown.in(x, z, 4);
		for (int y = -63; y <= top; y++) {
			int deep = top - y;
			BlockState state = y < 0 ? Of.DEEPSLATE : Of.STONE;
			if (deep < 5) {
				state = switch (band) {
					case 0 -> deep < 3 ? Of.SNOW : Of.PACKED;
					case 1 -> deep > 3 ? Of.STONE : deep == 0 ? patch < 0.45 ? Of.SNOW : patch < 0.6 ? Of.PODZOL : Of.COARSE : Of.DIRT;
					case 2 -> deep > 3 ? Of.STONE : wet ? Of.GRAVEL : deep == 0 ? Of.GRASS : Of.DIRT;
					case 3 -> deep == 0 ? patch < 0.42 ? Of.COARSE : Of.RED_SAND : Of.TERRACOTTA;
					default -> Of.BANDS[Math.floorMod(y + (int) (this.soft(14, x / 70.0, z / 70.0) * 5.0), Of.BANDS.length)];
				};
			} else if (band == 4 && deep < 24) {
				state = Of.BANDS[Math.floorMod(y + (int) (this.soft(14, x / 70.0, z / 70.0) * 5.0), Of.BANDS.length)];
			} else if (band == 0 && deep < 9) {
				state = patch > 0.6 ? Of.BLUE : Of.PACKED;
			}
			if (!wet && deep > (town ? 14 : 1) && this.cave(x, y, z, top, 0.0036)) {
				state = band == 4 && y < 12 || y < -50 ? Of.LAVA : Of.AIR;
			}
			pen.set(x, y, z, state);
		}
		this.bottom(pen, x, z);
		if (town) {
			return;
		}
		if (wet) {
			for (int y = top + 1; y <= RIVER; y++) {
				pen.set(x, y, z, band == 1 && y == RIVER ? Of.ICE : Of.WATER);
			}
			return;
		}
		switch (band) {
			case 0 -> {
				// blue ice standing up out of the snow
				int cx = Math.floorDiv(x, 37), cz = Math.floorDiv(z, 37);
				double px = cx * 37 + 8 + 21 * this.at(15, cx, cz), pz = cz * 37 + 8 + 21 * this.at(16, cx, cz), tall = 5.0 + 19.0 * this.at(17, cx, cz);
				double off = Math.hypot(x - px - 0.5, z - pz - 0.5), wide = 1.4 + tall * 0.13;
				if (this.at(18, cx, cz) < 0.5 && off < wide) {
					for (int y = 1; y <= tall * (1.0 - off / wide); y++) {
						pen.set(x, top + y, z, off < wide * 0.5 ? Of.BLUE : Of.PACKED);
					}
				}
			}
			case 1 -> {
				if (roll < 0.05 && patch > 0.48) {
					pen.set(x, top + 1, z, roll < 0.02 ? Of.FERN : Of.DEAD);
				}
			}
			case 2 -> {
				if (roll < 0.2) {
					pen.set(x, top + 1, z, roll < 0.012 ? Of.POPPY : roll < 0.02 ? Of.CORNFLOWER : roll < 0.06 ? Of.FERN : Of.SHORT);
				}
			}
			case 3 -> {
				if (roll < 0.05) {
					pen.set(x, top + 1, z, roll < 0.03 ? Of.DRY : Of.DEAD);
				}
			}
			default -> {
				// down in the cracks it's still running
				if (top < 40) {
					pen.set(x, top, z, Of.MAGMA);
					for (int y = top + 1; y <= 34; y++) {
						pen.set(x, y, z, Of.LAVA);
					}
				} else if (roll < 0.012) {
					pen.set(x, top, z, Of.MAGMA);
				}
			}
		}
	}

	private void fathomColumn(Pen pen, int x, int z) {
		int bed = this.bed(x, z);
		double patch = this.broad(13, x / 12.0, z / 12.0);
		for (int y = -63; y <= bed; y++) {
			int deep = bed - y;
			BlockState state = y < 0 ? Of.DEEPSLATE : Of.STONE;
			if (deep < 3) {
				state = bed < -24 ? Of.GRAVEL : patch < 0.4 ? Of.PRISMARINE : patch < 0.52 ? Of.DARK_PRISMARINE : Of.TUFF;
			}
			pen.set(x, y, z, state);
		}
		if (bed > -20 && this.at(14, x, z) < 0.006) {
			pen.set(x, bed, z, Of.LAMP);
		}
		this.bottom(pen, x, z);
		double weed = this.weed(x, z);
		int hangs = weed > 0.4 && this.at(15, x, z) < 0.22 ? (int) (2 + 11 * this.at(16, x, z)) : 0;
		int thick = weed <= 0.0 ? 0 : (int) Math.min(4.0, 1.0 + weed * 0.7), over = weed > 1.6 ? (int) Math.min(3.0, (weed - 1.6) * 0.6 + 0.6) : 0;
		for (int y = bed + 1; y <= SEA + over; y++) {
			BlockState state = y <= SEA ? Of.WATER : Of.AIR;
			if (weed > 0.0 && y > SEA - thick) {
				state = y == SEA + over ? Of.MOSS : y > SEA - 1 ? Of.DIRT : Of.MUD_ROOTS;
			} else if (hangs > 0 && y > SEA - thick - hangs) {
				state = Of.ROOTS.setValue(BlockStateProperties.WATERLOGGED, true);
			}
			pen.set(x, y, z, state);
		}
		// bladders of it, full of air: at the ends of what hangs, and here and there on the peaks
		int tip = SEA - thick - hangs;
		if (hangs > 0 ? tip > bed && this.at(18, x, z) < 0.12 : bed > -26 && bed < SEA - 6 && this.at(18, x, z) < 0.01) {
			pen.set(x, hangs > 0 ? tip : bed + 1, z, ShoreBladder.CLUSTER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
		}
		double roll = this.at(17, x, z);
		if (weed > 0.0 && roll < 0.3 && !this.camp(x, z, 1.0)) {
			pen.set(x, SEA + over + 1, z, roll < 0.1 ? Of.SHORT : roll < 0.16 ? Of.FERN : Of.MOSS_CARPET);
		}
	}

	/** Where weed stands out of the water: the level somebody'd stand on, or the sea's top where there's none. */
	int mat(int x, int z) {
		double weed = this.weed(x, z);
		return SEA + (weed > 1.6 ? (int) Math.min(3.0, (weed - 1.6) * 0.6 + 0.6) : 0);
	}

	private void twainColumn(Pen pen, int x, int z) {
		boolean other = z > ShoreWorld.OTHER / 2;
		int lz = other ? z - ShoreWorld.OTHER : z;
		if (Math.hypot(x, lz) > LAND + 2) {
			return;
		}
		int below = other ? 1 : 0;
		this.twainLand(pen, x, z, lz, below, false);
		this.twainLand(pen, x, z, lz, 1 - below, true);
		// a pillar from one land to the other, thin in the middle
		int cx = Math.floorDiv(x, 230), cz = Math.floorDiv(lz, 230);
		if (this.at(51, cx, cz) < 0.7) {
			double px = cx * 230 + 40 + 150 * this.at(52, cx, cz), pz = cz * 230 + 40 + 150 * this.at(53, cx, cz), off = Math.hypot(x - px, lz - pz);
			if (off < 15.0 && Math.hypot(px, pz) < LAND - EDGE && Math.hypot(px, pz) > 120.0 && !this.camp((int) px, (int) pz, 18.0)) {
				for (int y = this.twain(below, x, lz) + 1; y < ShoreWorld.MIDDLE * 2 - this.twain(1 - below, x, lz); y++) {
					double from = Math.abs(y - ShoreWorld.MIDDLE) / 60.0, wide = 2.6 + 10.0 * from * from + this.solid(54, x / 5.0, y / 7.0, lz / 5.0) * 2.2;
					if (off < wide) {
						boolean mine = y < ShoreWorld.MIDDLE;
						pen.set(x, y, z, (mine ? below : 1 - below) == 0 ? this.at(55, x, y, lz) < 0.25 ? Of.MOSS : Of.STONE : this.at(55, x, y, lz) < 0.25 ? Of.ORANGE : Of.GRANITE);
					}
				}
			}
		}
	}

	private void twainLand(Pen pen, int x, int z, int lz, int which, boolean hung) {
		int top = this.twain(which, x, lz), thick = this.thick(x, lz);
		if (top < -100) {
			return;
		}
		double eye = Math.hypot(x, lz) + this.soft(64, x / 6.0, lz / 6.0) * 3.0;
		if (eye < EYE) {
			// (from under it a hole in the sky, from over it a pool: how anyone gets out)
			if (!hung) {
				for (int deep = 0; deep <= thick; deep++) {
					pen.set(x, top - deep, z, deep < 5 && eye < EYE - 1.5 ? Of.WATER : deep < 8 ? Of.CALCITE : Of.STONE);
				}
			}
			return;
		}
		BlockState skin = which == 0 ? hung ? Of.MOSS : Of.GRASS : hung ? Of.RUST : Of.GRASS;
		double[] well = this.well(which, x, lz);
		for (int deep = 0; deep <= thick; deep++) {
			int y = hung ? ShoreWorld.MIDDLE * 2 - top + deep : top - deep;
			BlockState state = deep == 0 ? well != null && well[2] < 4.5 ? Of.CALCITE : skin : deep < 4 ? Of.DIRT : which == 0 ? Of.STONE : deep % 9 < 3 ? Of.GRANITE : Of.STONE;
			if (deep > (which == 0 && this.camp(x, lz, 2.0) ? 9 : 1) && !hung && this.cave(x, y + which * 900, lz, top + which * 900, 0.003)) {
				state = Of.AIR;
			}
			pen.set(x, y, z, state);
		}
		double roll = this.at(56 + which, x, lz);
		if (!hung && roll < 0.22 && (well == null || well[2] > 4.5) && !(which == 0 && this.camp(x, lz, 1.0))) {
			pen.set(x, top + 1, z, roll < 0.015 ? Of.POPPY : roll < 0.05 ? Of.FERN : Of.SHORT);
		}
	}

	/** The nearest well of one of Twain's lands (x, z, how far off it is), or null with none in this square. */
	double[] well(int which, int x, int lz) {
		int cx = Math.floorDiv(x, WELL), cz = Math.floorDiv(lz, WELL);
		if (this.at(61, cx, cz) < 0.35) {
			return null;
		}
		// (the same place on both lands: up one and down onto the other's)
		double px = cx * WELL + 20 + (WELL - 40) * this.at(62, cx, cz), pz = cz * WELL + 20 + (WELL - 40) * this.at(63, cx, cz);
		return Math.hypot(px, pz) > LAND - EDGE || this.camp((int) px, (int) pz, 10.0) ? null : new double[] {px, pz, Math.hypot(x + 0.5 - px, lz + 0.5 - pz)};
	}

	/** The same, for whoever's looking for one. */
	public double[] wellAt(int which, int x, int lz) {
		return this.well(which, x, lz);
	}

	/** Twain: the lowest block of the land that hangs over {@code x}, {@code z} (its ground, seen from under it), or a height far down where none does. */
	public int overhead(int x, int z) {
		boolean other = z > ShoreWorld.OTHER / 2;
		int lz = other ? z - ShoreWorld.OTHER : z, top = this.twain(other ? 0 : 1, x, lz);
		return top < -100 || Math.hypot(x, lz) < EYE + 4.0 ? -200 : ShoreWorld.MIDDLE * 2 - top;
	}

	/** Fathom: whether there's open water there, and all round it for {@code room} blocks. */
	public boolean open(int x, int z, int room) {
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				if (this.weed(x + i * room, z + j * room) > -1.5) {
					return false;
				}
			}
		}
		return true;
	}

	private void culletColumn(Pen pen, int x, int z) {
		int top = this.dunes(x, z);
		double crust = this.broad(13, x / 21.0, z / 21.0), roll = this.at(12, x, z);
		for (int y = -63; y <= top; y++) {
			int deep = top - y;
			BlockState state = y < 0 ? Of.DEEPSLATE : Of.STONE;
			if (deep < 1 && crust > 0.47) {
				state = crust > 0.62 ? Of.PALE_GLASS : roll < 0.3 ? Of.WHITE_GLASS : Of.GLASS;
			} else if (deep < 5) {
				state = Of.SAND;
			} else if (deep < 12) {
				state = Of.SANDSTONE;
			}
			// where it went into the ground: pipes with glass walls
			double a = this.solid(43, x / 27.0, y / 60.0, z / 27.0) - 0.5, b = this.solid(44, x / 27.0, y / 60.0, z / 27.0) - 0.5, pipe = a * a + b * b;
			if (y > -58 && deep > (this.camp(x, z, 2.0) ? 9 : 3) && pipe < 0.0052) {
				state = pipe < 0.0032 ? y < -48 ? Of.WATER : Of.AIR : roll < 0.08 ? Of.FROG : this.at(45, x, y, z) < 0.5 ? Of.CYAN_GLASS : Of.PALE_GLASS;
			}
			pen.set(x, y, z, state);
		}
		this.bottom(pen, x, z);
	}

	/** Longbone's ground at a place laid again in a world made before the dig was: what's under the first few blocks is left as it is. */
	public void again(ServerLevel level, int x, int z) {
		int was = this.before(x, z), now = this.hide(x, z), from = Math.min(was, now) - 12;
		Pen pen = new Pen(level.getChunk(x >> 4, z >> 4)) {
			@Override
			void set(int px, int py, int pz, BlockState state) {
				BlockPos at = new BlockPos(px, py, pz);
				if (py >= from && level.getBlockState(at) != state) {
					level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		};
		for (int y = now + 1; y <= Math.max(was, now) + 3; y++) {
			pen.set(x, y, z, Of.AIR);
		}
		this.longboneColumn(pen, x, z);
	}

	/** Whether a rib {@code size} across to its middle, leaning {@code lean}, is there: {@code dx} from the spine, {@code dz} from its own middle. */
	private static boolean rib(int dx, int y, double dz, double size, double lean) {
		double round = Math.hypot(dx, y - 62.0), up = (y - 62.0) / size;
		double thick = 5.4 - 2.4 * Math.max(0.0, up), off = dz - lean * up * up;
		return off * off + (round - size) * (round - size) < thick * thick;
	}

	/** Whether Longbone's rib {@code rib} (counted along its first spine) is at a place. */
	public boolean bone(int rib, int x, int y, int z) {
		return rib(x, y, z - (rib * RIB + RIB / 2.0), RIBS - 14.0 * this.at(48, 0, rib), 10.0 * (this.at(47, 0, rib) - 0.5));
	}

	/** Where the east leg of Longbone's rib {@code rib} goes into the ground: the middle of it, at the ground's top block. */
	public BlockPos foot(int rib) {
		double size = RIBS - 14.0 * this.at(48, 0, rib), lean = 10.0 * (this.at(47, 0, rib) - 0.5), up = 0.0;
		int x = (int) Math.rint(size), z = rib * RIB + RIB / 2;
		// (the ground's height moves it, and it moves the ground's height: it settles in a few goes)
		for (int i = 0; i < 4; i++) {
			up = (this.hide(x, z) - 62.0) / size;
			x = (int) Math.rint(size * Math.sqrt(Math.max(0.0, 1.0 - up * up)));
			z = (int) Math.rint(rib * RIB + RIB / 2.0 + lean * up * up);
		}
		return new BlockPos(x, this.hide(x, z), z);
	}

	private void longboneColumn(Pen pen, int x, int z) {
		int top = this.hide(x, z);
		double patch = this.broad(13, x / 19.0, z / 19.0), roll = this.at(12, x, z);
		for (int y = -63; y <= top; y++) {
			int deep = top - y;
			BlockState state = Of.NETHERRACK;
			if (deep == 0) {
				state = patch < 0.4 ? Of.PACKED_MUD : patch < 0.56 ? Of.COARSE : Of.BROWN;
			} else if (deep < 4) {
				state = Of.BROWN;
			} else if (deep < 9) {
				state = Of.WART;
			} else if (this.solid(45, x / 13.0, y / 9.0, z / 13.0) > 0.66) {
				state = Of.WART;
			}
			if (deep > (this.camp(x, z, 2.0) ? 9 : 2) && this.cave(x, y, z, top, 0.0066)) {
				state = Of.AIR;
			} else if (deep > 14 && this.at(46, x, y, z) < 0.0035) {
				state = Of.SHROOM;
			}
			pen.set(x, y, z, state);
		}
		this.bottom(pen, x, z);
		if (roll < 0.34 && !this.camp(x, z, 1.0)) {
			pen.set(x, top + 1, z, roll < 0.16 ? Of.TALL_DRY : Of.DRY);
		}
		// the ribs: hoops across the spine, sunk to their middles
		int spine = (int) Math.rint((double) x / SPINE) * SPINE, rib = Math.floorDiv(z, RIB);
		double lean = 10.0 * (this.at(47, spine, rib) - 0.5), mid = rib * RIB + RIB / 2.0;
		int dx = x - spine;
		double size = RIBS - 14.0 * this.at(48, spine, rib);
		if (Math.abs(dx) <= size + 5 && Math.abs(z - mid) < 14.0) {
			for (int y = top - 6; y < 64 + size + 5 && y < 300; y++) {
				if (rib(dx, y, z - mid, size, lean) && !(this.at(49, spine, rib) < 0.18 && (y - 62.0) / size > 0.72)) {
					pen.set(x, y, z, Of.BONE.setValue(RotatedPillarBlock.AXIS, Math.abs(dx) > y - 62.0 ? net.minecraft.core.Direction.Axis.Y : net.minecraft.core.Direction.Axis.X));
				}
			}
		}
		// and the spine itself, knuckle after knuckle
		if (Math.abs(dx) < 9) {
			double knuckle = 4.0 + 3.6 * Math.abs(Math.sin(z * Math.PI / 32.0));
			for (int y = top - 4; y <= top + 5; y++) {
				if (dx * dx + (y - top) * (y - top) * 2.2 < knuckle * knuckle) {
					pen.set(x, y, z, Of.BONE);
				}
			}
		}
	}

	// ---------------------------------------------------------------- the Works

	/**
	 * What the Works are for: four legs as high as a tower, leaning in to a ring, and hung from it, over a floor with one brake standing on
	 * it, a world the size of a house. There's nobody left to say when to let go.
	 */
	private void cradle(Pen pen, int x, int z, double mx, double mz) {
		double r = Math.hypot(mx, mz);
		pen.set(x, STREET, z, r < 7.0 ? Of.CHISELED : r < 31.0 && Math.floorMod((int) r, 6) == 0 ? Of.WEATHERED : Of.TILES);
		if (r < 4.0) {
			pen.set(x, STREET + 1, z, r < 3.0 ? Of.COPPER : Of.TUFF_BRICKS);
		}
		if (Math.abs(mx - 0.5) < 0.1 && Math.abs(mz - 0.5) < 0.1) {
			pen.set(x, STREET + 2, z, ShoreCradle.BRAKE.defaultBlockState());
		}
		int top = 92, hung = 46;
		for (int y = 1; y <= top + 6; y++) {
			double t = Math.min(1.0, y / (double) top), lean = 29.0 - 20.0 * t * t, wide = 3.6 - 1.4 * t;
			double leg = Math.hypot(Math.abs(mx) - lean, Math.abs(mz) - lean);
			BlockState state = null;
			if (y <= top && leg < wide) {
				state = y % 14 == 13 ? Of.WEATHERED : leg < 1.0 && y % 14 < 3 ? Of.FROG : Of.BRICKS;
			}
			// the ring they lean in to, and the one that holds it
			double high = Math.hypot(r - 12.7, (y - top) * 0.9), low = Math.hypot(r - 18.6, y - hung);
			if (high < 3.4) {
				state = high < 1.4 ? Of.FROG : Of.COPPER;
			} else if (low < 2.3) {
				state = low < 1.0 ? Of.CHISELED : Of.WEATHERED;
			}
			// four chains between them
			if (y > hung && y < top && Math.min(Math.abs(mx), Math.abs(mz)) < 0.6 && Math.abs(r - (18.6 - 5.9 * (y - hung) / (top - hung))) < 0.8) {
				state = Of.BASALT;
			}
			// and what's in it
			double ball = Math.sqrt(r * r + (y - hung) * (y - hung));
			if (ball < 14.5 && ball > 11.5) {
				double land = this.solid(65, x / 6.0, y / 6.0, z / 6.0);
				state = land < 0.42 ? Of.PRISMARINE : land < 0.5 ? Of.SANDSTONE : land < 0.68 ? Of.MOSS : Of.TUFF;
			}
			if (state != null) {
				pen.set(x, STREET + y, z, state);
			}
		}
	}

	/** What stands on each block of the Works. */
	enum Hall {
		HALL, GEARS, STACKS, FURNACE, YARD, SQUARE, CRADLE, CAMP
	}

	/** What stands on block ({@code cx}, {@code cz}) of the Works. Round the middle there's a square to land on. */
	Hall hall(int cx, int cz) {
		if (cx == CRADLE_X && cz == CRADLE_Z) {
			return Hall.CRADLE;
		}
		if (cx == 1 && cz == 0) {
			return Hall.CAMP;
		}
		if (Math.floorMod(cx, 4) == 0 && Math.floorMod(cz, 4) == 0) {
			return Hall.SQUARE;
		}
		double roll = this.at(71, cx, cz);
		return roll < 0.38 ? Hall.HALL : roll < 0.55 ? Hall.GEARS : roll < 0.7 ? Hall.STACKS : roll < 0.84 ? Hall.FURNACE : Hall.YARD;
	}

	private void worksColumn(Pen pen, int x, int z) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL), ix = Math.floorMod(x, CELL), iz = Math.floorMod(z, CELL);
		boolean road = ix < ROAD || iz < ROAD;
		double roll = this.at(12, x, z);
		// rock, with the lower halls cut in it: rooms on a grid of their own, and ways between them
		int rx = Math.floorMod(x + 13, 32), rz = Math.floorMod(z + 13, 32), kx = Math.floorDiv(x + 13, 32), kz = Math.floorDiv(z + 13, 32);
		for (int y = -63; y < STREET; y++) {
			BlockState state = y < 0 ? Of.DEEPSLATE : Of.BLACKSTONE;
			int storey = Math.floorDiv(y + 48, 22), up = Math.floorMod(y + 48, 22);
			if (y >= -48 && storey < 4 && y < STREET - 6) {
				boolean room = this.at(72, kx, storey, kz) < 0.62 && rx > 4 && rx < 28 && rz > 4 && rz < 28 && up > 0 && up < 12;
				boolean way = up > 0 && up < 5 && (Math.abs(rx - 16) < 2 && this.at(73, kx, storey, kz + (rz > 16 ? 1 : 0)) < 0.8 || Math.abs(rz - 16) < 2 && this.at(74, kx + (rx > 16 ? 1 : 0), storey, kz) < 0.8);
				boolean floor = up == 0 && rx > 3 && rx < 29 && rz > 3 && rz < 29;
				// a shaft down, here and there
				boolean shaft = this.at(75, kx, kz) < 0.3 && Math.abs(rx - 16) < 3 && Math.abs(rz - 16) < 3;
				if (shaft || room || way) {
					state = Of.AIR;
					if (room && !shaft && up == 11 && Math.floorMod(rx, 8) == 0 && Math.floorMod(rz, 8) == 0) {
						state = Of.FROG;
					}
				} else if (floor) {
					state = roll < 0.12 ? Of.CRACKED : Of.TILES;
				}
			}
			if (y >= STREET - 5) {
				state = Of.TUFF_BRICKS;
			}
			pen.set(x, y, z, state);
		}
		this.bottom(pen, x, z);
		boolean kerb = road && (ix == 0 || ix == ROAD - 1 || iz == 0 || iz == ROAD - 1) && !(ix < ROAD && iz < ROAD);
		pen.set(x, STREET, z, road ? kerb ? Of.POLISHED : roll < 0.15 ? Of.CRACKED : Of.TILES : Of.GRAY);
		if (road) {
			// a pipe over every street, on posts, and lamps
			if (ix == 5 && iz >= ROAD || iz == 5 && ix >= ROAD) {
				pen.set(x, STREET + 15, z, Of.WEATHERED);
				if ((ix == 5 ? iz : ix) % 17 == 15) {
					pen.set(x, STREET + 14, z, Of.FROG);
				}
			}
			return;
		}
		int bx = ix - ROAD, bz = iz - ROAD, wide = CELL - ROAD, last = wide - 1;
		double mx = bx - last / 2.0, mz = bz - last / 2.0;
		boolean wall = bx == 0 || bz == 0 || bx == last || bz == last;
		switch (this.hall(cx, cz)) {
			case HALL -> {
				int high = 22 + (int) (16 * this.at(76, cx, cz));
				boolean door = (Math.abs(mx) < 5 || Math.abs(mz) < 5) && wall;
				if (wall) {
					for (int y = door ? 9 : 1; y <= high; y++) {
						boolean window = y > 10 && y < high - 3 && Math.floorMod(bx == 0 || bx == last ? bz : bx, 9) > 5;
						pen.set(x, STREET + y, z, window ? Of.ORANGE_GLASS : y % 11 == 10 ? Of.WEATHERED : Of.BRICKS);
					}
				} else {
					// a saw-toothed roof, holed
					int roof = STREET + high + Math.floorMod(bx, 12) / 3;
					if (this.broad(77, x / 9.0, z / 9.0) > 0.36) {
						pen.set(x, roof, z, Math.floorMod(bx, 12) == 11 ? Of.ORANGE_GLASS : Of.GRAY);
					}
					// belts running the length of it, crates on them
					int lane = Math.floorMod(bz - 6, 14);
					if (bz > 4 && bz < last - 4 && lane < 3 && bx > 3 && bx < last - 3) {
						pen.set(x, STREET + 1, z, lane == 1 ? Of.BASALT.setValue(RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X) : Of.COPPER);
						if (lane == 1 && Math.floorMod(bx, 7) == (int) (7 * this.at(78, cx, bz))) {
							pen.set(x, STREET + 2, z, Of.MANGROVE_PLANKS);
						}
					}
					if (Math.floorMod(bx, 16) == 8 && lane == 8) {
						for (int y = 1; y < high; y++) {
							pen.set(x, STREET + y, z, Of.BASALT);
						}
						pen.set(x, STREET + 7, z, Of.FROG);
					}
				}
			}
			case GEARS -> {
				// three great wheels standing side by side, meshed
				for (int g = 0; g < 3; g++) {
					double size = 13.0 + 7.0 * this.at(79 + g, cx, cz), gx = mx + (g - 1) * 21.0, gy = 2.0 + size;
					if (Math.abs(mz - (g == 1 ? 1.5 : -1.5)) > 2.0) {
						continue;
					}
					for (int y = 1; y < gy + size + 4.0; y++) {
						double r = Math.hypot(gx, y - gy), turn = Math.atan2(y - gy, gx) * 10.0 / Math.PI;
						boolean tooth = r < size + 2.6 && Math.floorMod((long) Math.floor(turn), 2L) == 0L;
						boolean spoke = r < size && (r > size - 4.5 || r < 3.5 || Math.abs(Math.sin(turn * Math.PI / 10.0 * 2.0)) < 3.0 / Math.max(3.0, r));
						if (spoke || r >= size && tooth) {
							pen.set(x, STREET + y, z, r < 1.5 ? Of.CHISELED : r > size - 1.0 ? Of.WEATHERED : Of.COPPER);
						}
					}
				}
				if (Math.abs(mz) < 7.0 && Math.abs(mz) > 4.0 && Math.floorMod((int) (mx + 200), 21) < 3 && Math.abs(mx) < 30.0) {
					for (int y = 1; y < 16; y++) {
						pen.set(x, STREET + y, z, Of.BRICKS);
					}
				}
			}
			case STACKS -> {
				for (int i = 0; i < 4; i++) {
					double sx = mx - (i % 2 == 0 ? -16.0 : 16.0), sz = mz - (i < 2 ? -16.0 : 16.0), r = Math.hypot(sx, sz);
					int high = 40 + (int) (46 * this.at(82 + i, cx, cz));
					double base = 9.5;
					if (r > base) {
						continue;
					}
					for (int y = 1; y <= high; y++) {
						double shell = base - 4.5 * Math.min(1.0, y / 30.0);
						if (r < shell && r > shell - 2.2) {
							pen.set(x, STREET + y, z, y % 13 == 12 ? Of.WEATHERED : y > high - 3 ? Of.BRICKS : Of.BASALT);
						} else if (r <= shell - 2.2 && y < 4) {
							pen.set(x, STREET + y, z, Of.MAGMA);
						}
					}
				}
			}
			case FURNACE -> {
				double r = Math.hypot(mx, mz);
				if (r < 27.0) {
					int dome = (int) Math.round(Math.sqrt(Math.max(0.0, 27.0 * 27.0 - r * r)));
					boolean mouth = Math.abs(mx) < 6.0 || Math.abs(mz) < 6.0;
					if (r < 11.0) {
						pen.set(x, STREET, z, r > 9.6 ? Of.BRICKS : Of.LAVA);
						pen.set(x, STREET - 1, z, Of.BRICKS);
						if (r > 9.6) {
							pen.set(x, STREET + 1, z, Of.BRICKS);
						}
					}
					for (int y = 1; y <= dome; y++) {
						double shell = Math.sqrt(r * r + y * y);
						if (shell > 24.0 && !(mouth && y < 11) && r > 5.0) {
							pen.set(x, STREET + y, z, y % 8 == 7 ? Of.WEATHERED : this.at(86, x, y, z) < 0.1 ? Of.CRACKED : Of.TILES);
						}
					}
				}
			}
			case YARD -> {
				// crates and spare parts in heaps
				int hx = Math.floorDiv(bx, 9), hz = Math.floorDiv(bz, 9);
				int high = (int) (6.5 * this.at(87, cx * 9 + hx, cz * 9 + hz) - 2.2);
				if (Math.floorMod(bx, 9) < 6 && Math.floorMod(bz, 9) < 6) {
					for (int y = 1; y <= high; y++) {
						pen.set(x, STREET + y, z, this.at(88, x / 2, y / 2, z / 2) < 0.25 ? Of.WEATHERED : Of.MANGROVE_PLANKS);
					}
				}
			}
			case CRADLE -> this.cradle(pen, x, z, mx, mz);
			case CAMP -> pen.set(x, STREET, z, roll < 0.2 ? Of.CRACKED : roll < 0.6 ? Of.TILES : Of.TUFF_BRICKS);
			case SQUARE -> {
				double r = Math.hypot(mx, mz);
				pen.set(x, STREET, z, r < 6.0 ? Of.CHISELED : r < 24.0 && Math.abs(r - 20.0) < 1.2 ? Of.WEATHERED : Of.TUFF_BRICKS);
				if (r > 28.0 && Math.abs(Math.abs(mx) - 28.0) < 1.0 && Math.abs(Math.abs(mz) - 28.0) < 1.0) {
					for (int y = 1; y < 7; y++) {
						pen.set(x, STREET + y, z, y == 6 ? Of.FROG : Of.BASALT);
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- what stands on it

	private void halfdayTrees(Pen pen) {
		for (int cx = Math.floorDiv(pen.x0 - 6, 11); cx <= Math.floorDiv(pen.x0 + 21, 11); cx++) {
			for (int cz = Math.floorDiv(pen.z0 - 6, 11); cz <= Math.floorDiv(pen.z0 + 21, 11); cz++) {
				int x = cx * 11 + (int) (11 * this.at(21, cx, cz)), z = cz * 11 + (int) (11 * this.at(22, cx, cz)), band = band(x, z), top = this.halfday(x, z);
				double wood = this.broad(23, x / 80.0, z / 80.0), roll = this.at(24, cx, cz);
				if (band == 0 || band == 4 || top < RIVER || ShoreTown.in(x, z, 9)) {
					continue;
				}
				if (band == 2 && roll < (wood - 0.4) * 2.6) {
					this.tree(pen, x, top, z, 1, roll < 0.25 ? Of.ACACIA : Of.OAK, roll < 0.25 ? Of.ACACIA_LEAF : Of.OAK_LEAF, 5 + (int) (5 * this.at(25, cx, cz)), 2.6 + this.at(26, cx, cz) * 1.4, 0.6);
				} else if (band == 1 && roll < (wood - 0.45) * 1.8) {
					this.fir(pen, x, top, z, 7 + (int) (7 * this.at(25, cx, cz)));
				} else if (band == 3 && roll < 0.07) {
					this.tree(pen, x, top, z, 1, Of.ACACIA, Of.ACACIA_LEAF, 5, 2.4, 0.4);
				}
			}
		}
	}

	private void fathomTrees(Pen pen) {
		for (int cx = Math.floorDiv(pen.x0 - 6, 13); cx <= Math.floorDiv(pen.x0 + 21, 13); cx++) {
			for (int cz = Math.floorDiv(pen.z0 - 6, 13); cz <= Math.floorDiv(pen.z0 + 21, 13); cz++) {
				int x = cx * 13 + (int) (13 * this.at(21, cx, cz)), z = cz * 13 + (int) (13 * this.at(22, cx, cz));
				double weed = this.weed(x, z), roll = this.at(24, cx, cz);
				if (weed > 2.2 && roll < 0.6 && !this.camp(x, z, 6.0)) {
					this.tree(pen, x, this.mat(x, z), z, 1, Of.MANGROVE, roll < 0.12 ? Of.FLOWERING : roll < 0.3 ? Of.AZALEA : Of.MANGROVE_LEAF, 4 + (int) (5 * this.at(25, cx, cz)), 2.5 + this.at(26, cx, cz) * 1.3, 0.6);
				}
			}
		}
	}

	private void twainTrees(Pen pen) {
		boolean other = pen.z0 > ShoreWorld.OTHER / 2;
		int shift = other ? ShoreWorld.OTHER : 0, z0 = pen.z0 - shift;
		for (int cx = Math.floorDiv(pen.x0 - 6, 12); cx <= Math.floorDiv(pen.x0 + 21, 12); cx++) {
			for (int cz = Math.floorDiv(z0 - 6, 12); cz <= Math.floorDiv(z0 + 21, 12); cz++) {
				for (int which = 0; which < 2; which++) {
					int x = cx * 12 + (int) (12 * this.at(21 + which, cx, cz)), z = cz * 12 + (int) (12 * this.at(23 + which, cx, cz));
					double wood = this.broad(25 + which * 3, x / 70.0, z / 70.0), roll = this.at(32 + which, cx, cz), off = Math.hypot(x, z);
					double[] well = this.well(which, x, z);
					if (off > LAND - 60 || off < 50 || roll > (wood - 0.4) * 2.2 || well != null && well[2] < 9.0 || which == 0 && this.camp(x, z, 6.0)) {
						continue;
					}
					int top = this.twain(which, x, z), way = which == (other ? 1 : 0) ? 1 : -1;
					this.tree(pen, x, way > 0 ? top : ShoreWorld.MIDDLE * 2 - top, z + shift, way, which == 0 ? Of.OAK : Of.CHERRY, which == 0 ? Of.OAK_LEAF : Of.ACACIA_LEAF,
						5 + (int) (4 * this.at(34, cx, cz)), 2.6 + this.at(35, cx, cz), 0.65);
				}
			}
		}
	}

	/** A round-headed tree, growing up ({@code way} 1) or hanging from the ground over it (-1). */
	private void tree(Pen pen, int x, int top, int z, int way, BlockState log, BlockState leaf, int tall, double round, double flat) {
		int reach = (int) Math.ceil(round) + 1;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dy = -reach; dy <= reach; dy++) {
					double off = Math.sqrt(dx * dx + dz * dz + dy * dy / (flat * flat)) + (this.at(27, x + dx, dy, z + dz) - 0.5) * 0.9;
					if (off <= round) {
						pen.grow(x + dx, top + way * (tall + dy), z + dz, leaf);
					}
				}
			}
		}
		for (int y = 1; y <= tall; y++) {
			pen.set(x, top + way * y, z, log);
		}
		pen.set(x, top, z, Of.DIRT);
	}

	private void fir(Pen pen, int x, int top, int z, int tall) {
		for (int y = 3; y <= tall + 1; y++) {
			double wide = (tall + 1.5 - y) * 0.36 * (y % 2 == 0 ? 1.0 : 0.65);
			int reach = (int) Math.ceil(wide);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					if (Math.hypot(dx, dz) <= wide + 0.2) {
						pen.grow(x + dx, top + y, z + dz, Of.SPRUCE_LEAF);
					}
				}
			}
		}
		for (int y = 1; y <= tall; y++) {
			pen.set(x, top + y, z, Of.SPRUCE);
		}
	}

	/** A spire of glass where lightning struck: leaning a little, clear outside, bluer in. */
	private void spires(Pen pen) {
		int apart = 58;
		for (int cx = Math.floorDiv(pen.x0 - 12, apart); cx <= Math.floorDiv(pen.x0 + 27, apart); cx++) {
			for (int cz = Math.floorDiv(pen.z0 - 12, apart); cz <= Math.floorDiv(pen.z0 + 27, apart); cz++) {
				if (this.at(21, cx, cz) < 0.3) {
					continue;
				}
				double px = cx * apart + 8 + (apart - 16) * this.at(22, cx, cz), pz = cz * apart + 8 + (apart - 16) * this.at(23, cx, cz), tall = 9.0 + 30.0 * Math.pow(this.at(24, cx, cz), 1.6);
				double lx = (this.at(25, cx, cz) - 0.5) * 6.0, lz = (this.at(26, cx, cz) - 0.5) * 6.0, foot = 1.5 + tall * 0.1;
				if (this.camp((int) px, (int) pz, 10.0)) {
					continue;
				}
				int base = this.dunes((int) px, (int) pz) - 3;
				for (int y = 0; y <= tall + 3; y++) {
					double t = y / (tall + 3.0), wide = foot * (1.0 - t) + 0.45;
					int mx = (int) Math.round(px + lx * t), mz = (int) Math.round(pz + lz * t), reach = (int) Math.ceil(wide);
					for (int dx = -reach; dx <= reach; dx++) {
						for (int dz = -reach; dz <= reach; dz++) {
							double r = Math.hypot(dx, dz);
							if (r <= wide) {
								pen.set(mx + dx, base + y, mz + dz, r < wide * 0.45 && wide > 1.4 ? Of.CYAN_GLASS : r < wide * 0.75 ? Of.PALE_GLASS : Of.WHITE_GLASS);
							}
						}
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- ore

	/** The ores ({@code id}, how many veins to a chunk, how many blocks at the most, the highest they lie). Richer than home. */
	private record Vein(String id, double count, int size, int most) {
	}

	private static final Vein[] VEINS = {new Vein("coal", 9.0, 11, 90), new Vein("iron", 13.0, 9, 70), new Vein("copper", 9.0, 10, 70), new Vein("gold", 5.0, 9, 40),
		new Vein("redstone", 5.0, 8, 20), new Vein("lapis", 3.0, 7, 30), new Vein("diamond", 4.5, 7, 10), new Vein("emerald", 1.6, 3, 40)};

	private void ores(Pen pen) {
		int x0 = pen.x0, z0 = pen.z0;
		for (int v = 0; v < VEINS.length; v++) {
			Vein vein = VEINS[v];
			BlockState plain = block(vein.id + "_ore"), deep = block("deepslate_" + vein.id + "_ore");
			// (Fathom's lies on its peaks, where the sea is shallowest: more of it, higher)
			int low = -58, high = this.world == ShoreWorld.FATHOM ? vein.most + 10 : vein.most;
			double count = vein.count * (this.world == ShoreWorld.FATHOM ? 1.6 : 1.0);
			int veins = (int) (count + this.at(90 + v, x0, z0));
			for (int i = 0; i < veins; i++) {
				double x = x0 + 16 * this.at(100 + v, x0 + i, z0), z = z0 + 16 * this.at(110 + v, x0, z0 + i), y = low + (high - low) * this.at(120 + v, x0 + i, z0 + i);
				int size = 2 + (int) ((vein.size - 1) * this.at(130 + v, x0 + i, z0 - i));
				for (int n = 0; n < size; n++) {
					int bx = (int) Math.floor(x + 2.2 * (this.at(140, n, i, x0 + v) - 0.5)), by = (int) Math.floor(y + 2.0 * (this.at(141, n, i, z0 + v) - 0.5)), bz = (int) Math.floor(z + 2.2 * (this.at(142, n, i, x0 - z0 + v) - 0.5));
					BlockState was = pen.get(bx, by, bz);
					if (was == Of.STONE || was == Of.NETHERRACK || was == Of.BLACKSTONE || was == Of.GRANITE || was == Of.TUFF) {
						pen.set(bx, by, bz, plain);
					} else if (was == Of.DEEPSLATE) {
						pen.set(bx, by, bz, deep);
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- somewhere to come down

	/** A place to come down near ({@code x}, {@code z}), looked for outward: dry, about level, with room to stand. The block to stand in. */
	public BlockPos landing(int x, int z) {
		for (int ring = 0; ring < 90; ring++) {
			int far = ring * 9, tries = ring == 0 ? 1 : Math.min(28, 6 + ring * 2);
			for (int i = 0; i < tries; i++) {
				double turn = Math.PI * 2.0 * (i + this.at(150, x + ring, z)) / tries;
				int px = x + (int) Math.round(Math.cos(turn) * far), pz = z + (int) Math.round(Math.sin(turn) * far);
				Integer stand = this.stand(px, pz);
				if (stand != null) {
					return new BlockPos(px, stand, pz);
				}
			}
		}
		return new BlockPos(x, this.ground(x, z) + 1, z);
	}

	/** The level to stand at there, or null where nobody could. */
	private Integer stand(int x, int z) {
		int here = this.top(x, z), low = here, high = here;
		for (int[] by : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
			int at = this.top(x + by[0], z + by[1]);
			low = Math.min(low, at);
			high = Math.max(high, at);
		}
		if (high - low > 2 || (this.world == ShoreWorld.HALFDAY ? ShoreTown.in(x, z, 3) : this.camp(x, z, 3.0))) {
			return null;
		}
		boolean good = switch (this.world) {
			case HALFDAY -> band(x, z) == 2 && here > RIVER;
			case FATHOM -> this.weed(x, z) > 1.8 && this.weed(x + 5, z) > 0.8 && this.weed(x - 5, z) > 0.8 && this.weed(x, z + 5) > 0.8 && this.weed(x, z - 5) > 0.8;
			case TWAIN -> Math.hypot(x, z > ShoreWorld.OTHER / 2 ? z - ShoreWorld.OTHER : z) < LAND - EDGE;
			case CULLET -> true;
			case LONGBONE -> Math.abs(x - Math.rint((double) x / SPINE) * SPINE) > 12.0;
			case WORKS -> this.hall(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL)) == Hall.SQUARE && Math.floorMod(x, CELL) > ROAD + 14 && Math.floorMod(z, CELL) > ROAD + 14
				&& Math.floorMod(x, CELL) < CELL - 14 && Math.floorMod(z, CELL) < CELL - 14;
		};
		return good ? here + 1 : null;
	}

	private int top(int x, int z) {
		return this.world == ShoreWorld.FATHOM ? this.mat(x, z) : this.ground(x, z);
	}

	/** One chunk's blocks, written straight in; anything outside it is left alone. */
	private static class Pen {
		final int x0, z0;
		private final int first, last;
		private final LevelChunkSection[] sections;

		Pen(ChunkAccess chunk) {
			this.x0 = chunk.getPos().getMinBlockX();
			this.z0 = chunk.getPos().getMinBlockZ();
			this.first = chunk.getMinY();
			this.last = chunk.getMaxY();
			this.sections = chunk.getSections();
		}

		private boolean in(int x, int y, int z) {
			return x >= this.x0 && x < this.x0 + 16 && z >= this.z0 && z < this.z0 + 16 && y >= this.first && y <= this.last;
		}

		BlockState get(int x, int y, int z) {
			return this.in(x, y, z) ? this.sections[y - this.first >> 4].getBlockState(x & 15, y & 15, z & 15) : Of.AIR;
		}

		void set(int x, int y, int z, BlockState state) {
			if (this.in(x, y, z)) {
				this.sections[y - this.first >> 4].setBlockState(x & 15, y & 15, z & 15, state, false);
			}
		}

		/** Only where there's nothing yet. */
		void grow(int x, int y, int z, BlockState state) {
			if (this.in(x, y, z) && this.get(x, y, z).isAir()) {
				this.set(x, y, z, state);
			}
		}
	}
}
