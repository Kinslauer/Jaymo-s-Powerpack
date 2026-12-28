package com.jaymospowers.power.zfighter.perrito;

import java.util.Map;
import java.util.Set;

/**
 * What the Maw did to Los Perrito, block by block: plain sums over a chunk's cells, with nothing of the game's in them, so the
 * same city always falls the same way and the whole of it can be worked through off the server's thread ({@link PerritoRegions}).
 * <ul>
 * <li><b>What's gone everywhere</b> ({@link #turned}): the water, everything green, every light and flame, the writing on the walls,
 * and whatever would be worth carrying off. Its grass is bare dirt.</li>
 * <li><b>Broken towers.</b> Most of the city is broken off at a height that wanders from block to block ({@link #limit}); here and
 * there a quarter still stands whole ({@link #WHOLE}).</li>
 * <li><b>Craters</b> in the streets, most of the windows out, and rubble lying where it fell.</li>
 * </ul>
 * All places are the map's own (before it is moved to its place in the Maw).
 */
final class PerritoRuin {
	// ---- tuning ----
	/** How far apart (blocks) the city's heights wander, coarse and fine, and how wide a quarter that stands whole is. */
	private static final double WANDER = 36.0, FINE = 11.0, QUARTER = 96.0;
	/** Where the quarters' noise passes this, the towers stand whole (0 to 1). */
	static final double WHOLE = 0.70;
	/** A broken tower ends at least this high over the street, and at most {@code LOWEST + TALLEST} (blocks), jagged by up to {@code JAG}. */
	static final int LOWEST = 7, TALLEST = 84, JAG = 5;
	/** One square this wide (blocks) in {@code 1 / CRATERS} has a crater, this wide across its half (min, max). */
	static final int CRATER_CELL = 56;
	static final double CRATERS = 0.35, CRATER_MIN = 4.0, CRATER_MAX = 8.0;
	/** The share of the glass that is out, and how much of the open ground has rubble on it, one deep and two. */
	static final double GLASS_OUT = 0.7, RUBBLE = 0.66, RUBBLE_DEEP = 0.8;

	/** What a cell's block is to the ruin: nothing, any block, glass, or ground firm enough for rubble to lie on. */
	static final byte AIR = 0, PLAIN = 1, GLASS = 2, FIRM = 3;

	private static final Set<String> GONE = Set.of("water", "lava", "bubble_column", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "sea_pickle",
		"vine", "glow_lichen", "grass", "short_grass", "tall_grass", "fern", "large_fern", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet",
		"oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose", "torchflower", "sunflower", "lilac", "rose_bush", "peony", "pitcher_plant",
		"red_mushroom", "brown_mushroom", "lily_pad", "sugar_cane", "bamboo", "bamboo_sapling", "cactus", "wheat", "carrots", "potatoes", "beetroots",
		"melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem", "sweet_berry_bush", "cocoa", "moss_carpet", "azalea",
		"flowering_azalea", "big_dripleaf", "big_dripleaf_stem", "small_dripleaf", "spore_blossom", "hanging_roots", "cave_vines", "cave_vines_plant",
		"weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant", "warped_fungus", "crimson_fungus", "warped_roots",
		"crimson_roots", "nether_sprouts", "nether_wart", "chorus_plant", "chorus_flower", "end_rod", "lantern", "soul_lantern", "fire", "soul_fire",
		"light", "command_block", "chain_command_block", "repeating_command_block", "structure_block", "structure_void", "jigsaw", "barrier", "spawner",
		"nether_portal", "end_portal", "end_gateway", "tnt", "dragon_egg", "conduit", "snow", "ice", "frosted_ice", "cake", "redstone_wire",
		"melon", "pumpkin", "hay_block", "beehive", "bee_nest", "honey_block", "slime_block", "turtle_egg");
	private static final Map<String, String> INTO = Map.ofEntries(
		// the ground
		Map.entry("grass_block", "coarse_dirt"), Map.entry("podzol", "coarse_dirt"), Map.entry("mycelium", "coarse_dirt"), Map.entry("farmland", "dirt"),
		Map.entry("dirt_path", "dirt"), Map.entry("moss_block", "gravel"), Map.entry("snow_block", "white_concrete"),
		// lamps, dead
		Map.entry("glowstone", "light_gray_concrete"), Map.entry("sea_lantern", "light_gray_concrete"), Map.entry("shroomlight", "brown_concrete"),
		Map.entry("ochre_froglight", "white_concrete"), Map.entry("verdant_froglight", "white_concrete"), Map.entry("pearlescent_froglight", "white_concrete"),
		Map.entry("jack_o_lantern", "carved_pumpkin"), Map.entry("magma_block", "blackstone"), Map.entry("respawn_anchor", "obsidian"),
		Map.entry("crying_obsidian", "obsidian"), Map.entry("beacon", "glass"), Map.entry("ender_chest", "obsidian"),
		// walls that would be worth more than the city
		Map.entry("iron_block", "light_gray_concrete"), Map.entry("gold_block", "yellow_concrete"), Map.entry("diamond_block", "light_blue_concrete"),
		Map.entry("emerald_block", "lime_concrete"), Map.entry("lapis_block", "blue_concrete"), Map.entry("netherite_block", "black_concrete"),
		Map.entry("redstone_block", "red_concrete"), Map.entry("coal_block", "black_concrete"), Map.entry("raw_iron_block", "brown_terracotta"),
		Map.entry("raw_gold_block", "yellow_terracotta"), Map.entry("raw_copper_block", "orange_terracotta"), Map.entry("ancient_debris", "blackstone"));

	private PerritoRuin() {
	}

	/** What the block {@code id} is in the ruin: {@code id} itself, another block, or {@code minecraft:air}. */
	static String turned(String id) {
		if (!id.startsWith("minecraft:")) {
			return "minecraft:air";
		}
		String name = id.substring("minecraft:".length());
		String into = INTO.get(name);
		if (into != null) {
			return "minecraft:" + into;
		}
		boolean gone = GONE.contains(name) || name.endsWith("_leaves") || name.endsWith("_sapling") || name.endsWith("_tulip") || name.endsWith("torch")
			|| name.endsWith("_sign") || name.endsWith("_banner") || name.endsWith("shulker_box") || name.endsWith("_skull")
			|| name.endsWith("_head") && !name.equals("piston_head") || name.contains("coral") && !name.endsWith("_block")
			|| name.startsWith("potted_") || name.equals("air") || name.equals("cave_air") || name.equals("void_air");
		return gone ? "minecraft:air" : id;
	}

	/** {@link #AIR}, {@link #PLAIN}, {@link #GLASS} or {@link #FIRM}, for a block as it is in the ruin. */
	static byte kind(String id) {
		if (id.endsWith(":air")) {
			return AIR;
		}
		if (id.contains("glass")) {
			return GLASS;
		}
		if (id.endsWith("_slab") || id.endsWith("_stairs") || id.endsWith("_wall") || id.endsWith("_button") || id.endsWith("_plate") || id.contains("fence")
			|| id.endsWith("door") || id.endsWith("dripstone") || id.contains("cutter")) {
			return PLAIN;
		}
		return id.contains("concrete") || id.contains("stone") || id.contains("dirt") || id.endsWith("sand") || id.contains("gravel") || id.contains("terracotta")
			|| id.contains("brick") || id.endsWith("_planks") || id.contains("andesite") || id.contains("diorite") || id.contains("granite")
			|| id.contains("deepslate") || id.contains("basalt") ? FIRM : PLAIN;
	}

	/** Street heights, by chunk (the map's own). */
	interface Streets {
		int at(int chunkX, int chunkZ);
	}

	/**
	 * Ruins one chunk in place. {@code cells} are its blocks from {@code minY} up, 256 to a layer ({@code z * 16 + x}), as numbers
	 * into {@code kinds}; 0 is air. {@code rubble} are the numbers of the blocks rubble is made of.
	 */
	static void work(short[] cells, byte[] kinds, int chunkX, int chunkZ, int minY, Streets streets, short[] rubble) {
		int street = streets.at(chunkX, chunkZ), layers = cells.length / 256;
		for (int i = 0; i < 256; i++) {
			int x = chunkX * 16 + (i & 15), z = chunkZ * 16 + (i >> 4);
			double limit = limit(x, z, street);
			double[] crater = crater(x, z, streets);
			for (int layer = 0; layer < layers; layer++) {
				int at = layer * 256 + i, y = minY + layer;
				byte kind = kinds[cells[at]];
				if (kind == AIR) {
					cells[at] = 0;
				} else if (y > limit || crater != null && inside(crater, x, y, z) || kind == GLASS && chance(x, y, z, 7) < GLASS_OUT) {
					cells[at] = 0;
				}
			}
			int depth = rubble(x, z);
			if (depth == 0 || rubble.length == 0) {
				continue;
			}
			for (int layer = Math.min(layers - 3, street + 2 - minY); layer > Math.max(0, street - 8 - minY); layer--) {
				int at = layer * 256 + i;
				if (cells[at] == 0) {
					continue;
				}
				if (kinds[cells[at]] == FIRM) {
					for (int up = 1; up <= depth && cells[at + up * 256] == 0; up++) {
						cells[at + up * 256] = rubble[(int)(chance(x, up, z, 11) * rubble.length)];
					}
				}
				break;
			}
		}
	}

	/** The height the city is broken off at over the column (x, z), its street at {@code street}: nothing stands above it. */
	static double limit(int x, int z, int street) {
		if (noise(x / QUARTER, z / QUARTER, 1) > WHOLE) {
			return Double.POSITIVE_INFINITY;
		}
		double n = noise(x / WANDER, z / WANDER, 2) * 0.75 + noise(x / FINE, z / FINE, 3) * 0.25;
		double s = Math.clamp((n - 0.2) / 0.6, 0.0, 1.0);
		return street + LOWEST + s * s * TALLEST + chance(x >> 1, 0, z >> 1, 4) * JAG;
	}

	/** The crater whose reach the column is in: its middle (x, y, z) and half-width; or null. */
	private static double[] crater(int x, int z, Streets streets) {
		int cx = Math.floorDiv(x, CRATER_CELL), cz = Math.floorDiv(z, CRATER_CELL);
		if (chance(cx, 0, cz, 5) >= CRATERS) {
			return null;
		}
		// (kept clear of its square's sides, so a column has only its own square's to ask after)
		double r = CRATER_MIN + chance(cx, 1, cz, 5) * (CRATER_MAX - CRATER_MIN), room = CRATER_CELL - 2.0 * (CRATER_MAX + 1.0);
		double mx = cx * CRATER_CELL + CRATER_MAX + 1.0 + chance(cx, 2, cz, 5) * room, mz = cz * CRATER_CELL + CRATER_MAX + 1.0 + chance(cx, 3, cz, 5) * room;
		if ((x - mx) * (x - mx) + (z - mz) * (z - mz) > (r + 1.0) * (r + 1.0)) {
			return null;
		}
		return new double[] {mx, streets.at((int)Math.floor(mx) >> 4, (int)Math.floor(mz) >> 4) + 1.0, mz, r};
	}

	private static boolean inside(double[] c, int x, int y, int z) {
		double dx = x - c[0], dy = (y - c[1]) * 1.4, dz = z - c[2], r = c[3] + chance(x, y, z, 6) - 0.5;
		return dx * dx + dy * dy + dz * dz < r * r;
	}

	private static int rubble(int x, int z) {
		double n = noise(x / 7.0, z / 7.0, 8) * 0.8 + chance(x, 0, z, 9) * 0.2;
		return n > RUBBLE_DEEP ? 2 : n > RUBBLE ? 1 : 0;
	}

	/** Smooth noise, 0 to 1. */
	static double noise(double x, double z, int salt) {
		int ix = (int)Math.floor(x), iz = (int)Math.floor(z);
		double fx = x - ix, fz = z - iz;
		fx = fx * fx * (3.0 - 2.0 * fx);
		fz = fz * fz * (3.0 - 2.0 * fz);
		double a = chance(ix, 0, iz, salt), b = chance(ix + 1, 0, iz, salt), c = chance(ix, 0, iz + 1, salt), d = chance(ix + 1, 0, iz + 1, salt);
		return (a + (b - a) * fx) * (1.0 - fz) + (c + (d - c) * fx) * fz;
	}

	/** A place's own chance, 0 (with it) to 1 (without). */
	static double chance(int x, int y, int z, int salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ y * 0x165667B19E3779F9L ^ salt * 0x27D4EB2F165667C5L;
		h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
		h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
		return ((h ^ h >>> 32) >>> 11) * 0x1.0p-53;
	}
}
