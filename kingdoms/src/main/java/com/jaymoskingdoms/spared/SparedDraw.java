package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Rotation;

/**
 * What stands at each of the {@link SparedPlan.Place places} of the {@link Spared}: which ready-made buildings, and what's drawn round
 * them ({@link SparedSketch}). The ready-made ones are Kingdoms' own library's: the walled city is the grey town, which stands in our
 * world too, held by bandits. Theirs has a wall round it.
 */
final class SparedDraw {
	/** The city's wall: how far east and west of its middle, and how far north and south; and where its one gate is, in the west side. */
	static final int WALL_X = 84, WALL_N = -100, WALL_S = 86, GATE_Z = -40, WALL_HIGH = 9;
	/** The free town's green ground, how far out. */
	static final int TOWN_ROUND = 54;
	/** How far down the hall under the line is, and how far out it goes. */
	static final int HALL_DOWN = 34, HALL_WIDE = 15, HALL_HIGH = 13;

	/** A ready-made building: its template, which of its rows is level with the ground, where its middle is from the place's, and how it's turned. */
	record Stands(String template, int ground, int dx, int dz, Rotation turn) {
	}

	private static final Map<Place, SparedSketch> DRAWN = new EnumMap<>(Place.class);

	private SparedDraw() {
	}

	/** The ready-made buildings of {@code place}. */
	static List<Stands> buildings(Place place) {
		return switch (place) {
			case CITY -> {
				List<Stands> out = new java.util.ArrayList<>();
				int[] xs = {-47, 1, 48}, zs = {-71, -23, 25, 72};
				for (int i = 0; i < xs.length; i++) {
					for (int j = 0; j < zs.length; j++) {
						out.add(new Stands("download/grey_town/grey_town_" + i + "_" + j, 17, xs[i], zs[j], Rotation.NONE));
					}
				}
				// (the corner its streets don't reach)
				out.add(new Stands("library/towny/towny_longer_1", 1, 56, -78, Rotation.NONE));
				out.add(new Stands("library/towny/towny_square_2", 1, 74, -56, Rotation.CLOCKWISE_180));
				yield out;
			}
			case TOWN -> List.of(
				new Stands("library/towny/towny_market_well", 0, 0, 0, Rotation.NONE),
				new Stands("library/towny/towny_longer_medium_1", 1, -31, -28, Rotation.NONE),
				new Stands("library/towny/towny_square_1", 1, -31, -12, Rotation.NONE),
				new Stands("library/towny/towny_three_2", 1, -31, 2, Rotation.NONE),
				new Stands("library/towny/towny_longer_medium_2", 1, -31, 18, Rotation.NONE),
				new Stands("library/towny/towny_longer_medium_3", 1, 31, -30, Rotation.CLOCKWISE_180),
				new Stands("library/towny/towny_square_3", 1, 31, -14, Rotation.CLOCKWISE_180),
				new Stands("library/towny/towny_square_smallerth_1", 1, 31, 14, Rotation.CLOCKWISE_180),
				new Stands("library/towny/towny_longer_medium_2", 1, 31, 30, Rotation.CLOCKWISE_180),
				new Stands("smalls/wayside_inn", 0, -4, 36, Rotation.CLOCKWISE_180));
			case FOUNDRY -> List.of(new Stands("steel_works/steel_works", 0, 16, 4, Rotation.NONE));
			default -> List.of();
		};
	}

	/** The ground {@code place} levels: whether the column that far from its middle is in it. */
	static boolean levels(Place place, int x, int z) {
		return switch (place) {
			case CITY -> Math.abs(x) <= WALL_X + 5 && z >= WALL_N - 5 && z <= WALL_S + 5;
			case TOWN -> x * x + z * z <= TOWN_ROUND * TOWN_ROUND;
			case FOUNDRY -> Math.abs(x) <= 47 && Math.abs(z) <= 41;
			case FIELD -> x * x + z * z <= 28 * 28;
			case PRISON -> x * x + z * z <= 26 * 26;
			case UNDER -> x >= -HALL_WIDE - HALL_DOWN - 5 && x <= -HALL_WIDE - HALL_DOWN + 5 && Math.abs(z) <= 5;
			case RIDGE -> false;
		};
	}

	/** What's drawn at {@code place}. */
	static synchronized SparedSketch of(Place place) {
		return DRAWN.computeIfAbsent(place, p -> {
			SparedSketch to = new SparedSketch();
			switch (p) {
				case CITY -> city(to);
				case TOWN -> town(to);
				case FOUNDRY -> foundry(to);
				case FIELD -> field(to);
				case RIDGE -> ridge(to);
				case PRISON -> prison(to);
				case UNDER -> under(to);
			}
			return to.done();
		});
	}

	// ---------------------------------------------------------------- the city that keeps the Roll

	/** A run of wall, three thick: deepslate at the foot, stone above, a walk along the top with a parapet outside. */
	private static void wall(SparedSketch to, int x0, int z0, int x1, int z1, int ox, int oz) {
		boolean alongX = z0 == z1;
		for (int i = 0, n = alongX ? x1 - x0 : z1 - z0; i <= n; i++) {
			int x = alongX ? x0 + i : x0, z = alongX ? z0 : z0 + i;
			for (int t = 0; t < 3; t++) {
				int wx = x - ox * t, wz = z - oz * t;
				for (int y = 0; y <= WALL_HIGH; y++) {
					to.put(wx, y, wz, y <= 2 ? "cobbled_deepslate" : y == WALL_HIGH ? "stone_bricks" : t == 0 && Math.floorMod(i, 8) < 2 ? "deepslate_bricks" : "stone_bricks");
				}
			}
			to.put(x, WALL_HIGH + 1, z, Math.floorMod(i, 4) < 2 ? "stone_brick_wall" : "stone_brick_slab[type=bottom]");
			if (Math.floorMod(i, 4) < 2) {
				to.put(x, WALL_HIGH + 1, z, "stone_bricks").put(x, WALL_HIGH + 2, z, "stone_brick_slab[type=bottom]");
			}
			if (Math.floorMod(i, 24) == 12) {
				to.put(x - ox * 2, WALL_HIGH + 1, z - oz * 2, "stone_brick_wall").put(x - ox * 2, WALL_HIGH + 2, z - oz * 2, "lantern");
			}
		}
	}

	/** A square tower about (x, z), hollow, with a way up the inside. */
	private static void tower(SparedSketch to, int x, int z, int half, int high) {
		to.fill(x - half, 0, z - half, x + half, 0, z + half, "cobbled_deepslate");
		to.fill(x - half + 1, 1, z - half + 1, x + half - 1, high, z + half - 1, "air");
		to.walls(x - half, 1, z - half, x + half, high, z + half, "stone_bricks").walls(x - half, 1, z - half, x + half, 2, z + half, "cobbled_deepslate");
		for (int c = 0; c < 4; c++) {
			to.fill(x + (c % 2 == 0 ? -half : half), 1, z + (c < 2 ? -half : half), x + (c % 2 == 0 ? -half : half), high + 1, z + (c < 2 ? -half : half), "deepslate_bricks");
		}
		to.fill(x - half, high, z - half, x + half, high, z + half, "stone_bricks").walls(x - half, high + 1, z - half, x + half, high + 1, z + half, "stone_brick_wall");
		for (int y = 4; y < high - 1; y += 5) {
			to.fill(x - half, y, z, x - half, y + 1, z, "iron_bars").fill(x + half, y, z, x + half, y + 1, z, "iron_bars");
			to.fill(x, y, z - half, x, y + 1, z - half, "iron_bars").fill(x, y, z + half, x, y + 1, z + half, "iron_bars");
		}
		to.put(x, high + 1, z, "campfire[lit=true,signal_fire=false]");
	}

	private static void city(SparedSketch to) {
		wall(to, -WALL_X, WALL_N, WALL_X, WALL_N, 0, -1);
		wall(to, -WALL_X, WALL_S, WALL_X, WALL_S, 0, 1);
		wall(to, -WALL_X, WALL_N, -WALL_X, WALL_S, -1, 0);
		wall(to, WALL_X, WALL_N, WALL_X, WALL_S, 1, 0);
		for (int x : new int[] {-WALL_X, WALL_X}) {
			for (int z : new int[] {WALL_N, WALL_S}) {
				tower(to, x - Integer.signum(x), z - Integer.signum(z), 4, 15);
			}
			tower(to, x - Integer.signum(x), 24, 3, 13);
		}
		// the gatehouse: two towers, an arch between them wide enough for a cart, a grate hung over it
		tower(to, -WALL_X, GATE_Z - 7, 3, 14);
		tower(to, -WALL_X, GATE_Z + 7, 3, 14);
		to.fill(-WALL_X - 2, 0, GATE_Z - 3, -WALL_X + 4, 0, GATE_Z + 3, "polished_deepslate");
		to.fill(-WALL_X - 2, 1, GATE_Z - 3, -WALL_X + 4, 6, GATE_Z + 3, "air");
		to.fill(-WALL_X - 2, 7, GATE_Z - 3, -WALL_X + 3, 11, GATE_Z + 3, "deepslate_bricks");
		to.walls(-WALL_X - 2, 12, GATE_Z - 3, -WALL_X + 3, 12, GATE_Z + 3, "deepslate_brick_wall");
		to.fill(-WALL_X, 6, GATE_Z - 3, -WALL_X, 6, GATE_Z + 3, "iron_bars");
		for (int s : new int[] {-1, 1}) {
			to.fill(-WALL_X - 2, 5, GATE_Z + s * 3, -WALL_X + 3, 6, GATE_Z + s * 3, "deepslate_bricks");
			to.put(-WALL_X - 3, 5, GATE_Z + s * 4, "wall_torch[facing=west]");
			to.fill(-WALL_X - 3, 8, GATE_Z + s * 2, -WALL_X - 3, 9, GATE_Z + s * 2, "gray_wool");
		}
		// inside it: where papers are looked at, and the Roll itself on its stand
		to.fill(-WALL_X + 5, 0, GATE_Z - 8, -WALL_X + 11, 0, GATE_Z - 4, "spruce_planks");
		to.fill(-WALL_X + 5, 1, GATE_Z - 5, -WALL_X + 9, 1, GATE_Z - 5, "spruce_slab[type=top]").put(-WALL_X + 7, 2, GATE_Z - 5, "lantern");
		to.fill(-WALL_X + 5, 1, GATE_Z - 9, -WALL_X + 11, 3, GATE_Z - 9, "spruce_planks").fill(-WALL_X + 5, 4, GATE_Z - 9, -WALL_X + 11, 4, GATE_Z - 5, "spruce_slab[type=bottom]");
		to.put(-WALL_X + 11, 1, GATE_Z - 5, "spruce_fence").put(-WALL_X + 11, 2, GATE_Z - 5, "spruce_fence").put(-WALL_X + 11, 3, GATE_Z - 5, "spruce_fence");
		to.put(-WALL_X + 5, 2, GATE_Z - 5, "spruce_fence").put(-WALL_X + 5, 3, GATE_Z - 5, "spruce_fence");
		to.put(-WALL_X + 6, 1, GATE_Z - 8, "bookshelf").put(-WALL_X + 7, 1, GATE_Z - 8, "bookshelf").put(-WALL_X + 6, 2, GATE_Z - 8, "bookshelf");
		to.put(-WALL_X + 9, 1, GATE_Z - 7, "lectern[facing=south]");
		// the way in to the streets
		for (int x = -WALL_X + 5; x <= -38; x++) {
			for (int z = GATE_Z - 2; z <= GATE_Z + 2; z++) {
				to.put(x, 0, z, Math.floorMod(x * 7 + z * 13, 5) < 2 ? "cobblestone" : Math.floorMod(x * 3 + z * 5, 4) == 0 ? "andesite" : "gravel");
			}
		}
		// what the machines outside the wall stand on
		for (int[] m : machines()) {
			to.fill(m[0] - 1, 0, m[1] - 1, m[0] + 1, 0, m[1] + 1, "polished_blackstone_bricks").put(m[0], 1, m[1], "polished_blackstone");
		}
	}

	/** Where the city's machines stand, outside its wall, from its middle: either side of the gate, and along the west side. */
	static int[][] machines() {
		return new int[][] {{-WALL_X - 12, GATE_Z - 12}, {-WALL_X - 12, GATE_Z + 12}, {-WALL_X - 10, GATE_Z + 44}, {-WALL_X - 10, GATE_Z + 88}, {-WALL_X - 10, GATE_Z - 44}};
	}

	// ---------------------------------------------------------------- the free town

	private static void town(SparedSketch to) {
		// a ring of path round the green, and the road in from the east
		for (int x = -TOWN_ROUND + 2; x <= TOWN_ROUND; x++) {
			for (int z = -TOWN_ROUND + 2; z <= TOWN_ROUND - 2; z++) {
				boolean ring = Math.abs(x) <= 20 && Math.abs(z) <= 25 && (Math.abs(x) >= 17 || Math.abs(z) >= 22);
				boolean in = z >= -2 && z <= 2 && x >= 9 && x * x + z * z <= TOWN_ROUND * TOWN_ROUND;
				if (ring || in) {
					to.put(x, 0, z, Math.floorMod(x * 7 + z * 11, 6) == 0 ? "coarse_dirt" : "dirt_path");
				}
			}
		}
		// the open hall with the war table in it: a long table, a map of the line down its middle, the reports pinned to a board behind
		int hz = -36;
		to.fill(-7, 0, hz - 6, 7, 0, hz + 5, "spruce_planks").fill(-7, 1, hz - 6, 7, 6, hz + 5, "air");
		for (int x : new int[] {-7, 0, 7}) {
			for (int z : new int[] {hz - 6, hz + 5}) {
				if (x != 0 || z != hz + 5) {
					to.fill(x, 1, z, x, 4, z, "stripped_dark_oak_log[axis=y]");
				}
			}
		}
		for (int i = 0; i <= 6; i++) {
			// (a gabled roof, its ridge running east and west)
			to.fill(-8, 5 + i / 2, hz - 7 + i, 8, 5 + i / 2, hz - 7 + i, i % 2 == 0 ? "dark_oak_slab[type=bottom]" : "dark_oak_slab[type=top]");
			to.fill(-8, 5 + i / 2, hz + 6 - i, 8, 5 + i / 2, hz + 6 - i, i % 2 == 0 ? "dark_oak_slab[type=bottom]" : "dark_oak_slab[type=top]");
		}
		to.fill(-3, 1, hz - 1, 3, 1, hz + 1, "dark_oak_slab[type=top]").fill(0, 1, hz - 1, 0, 1, hz + 1, "blackstone_slab[type=top]");
		to.put(-2, 2, hz, "candle[candles=3,lit=true]").put(2, 2, hz + 1, "candle[candles=2,lit=true]");
		to.fill(-4, 1, hz - 6, 4, 3, hz - 6, "stripped_spruce_wood").put(-6, 1, hz - 5, "barrel[facing=up]").put(6, 1, hz - 5, "barrel[facing=up]").put(6, 1, hz - 4, "cartography_table");
		to.put(-5, 4, hz, "lantern[hanging=true]").put(5, 4, hz, "lantern[hanging=true]").fill(-5, 5, hz, -5, 6, hz, "iron_chain[axis=y]").fill(5, 5, hz, 5, 6, hz, "iron_chain[axis=y]");
		// the two rules, where anybody coming in sees them
		to.fill(50, 1, -5, 50, 3, -5, "stripped_dark_oak_log[axis=y]").fill(50, 1, -8, 50, 3, -8, "stripped_dark_oak_log[axis=y]").fill(50, 2, -7, 50, 3, -6, "stripped_spruce_wood");
		to.put(50, 4, -5, "lantern").put(50, 4, -8, "lantern");
		// gardens at the back, everybody's
		for (int[] g : new int[][] {{-14, -44}, {14, 40}, {-20, 40}}) {
			to.fill(g[0] - 4, 0, g[1] - 2, g[0] + 4, 0, g[1] + 2, "farmland[moisture=7]").fill(g[0] - 4, 0, g[1], g[0] + 4, 0, g[1], "water");
			for (int x = g[0] - 4; x <= g[0] + 4; x++) {
				for (int z : new int[] {g[1] - 2, g[1] - 1, g[1] + 1, g[1] + 2}) {
					to.put(x, 1, z, Math.floorMod(x + z, 3) == 0 ? "carrots[age=7]" : Math.floorMod(x, 2) == 0 ? "wheat[age=7]" : "potatoes[age=6]");
				}
			}
		}
	}

	// ---------------------------------------------------------------- the foundry

	private static void foundry(SparedSketch to) {
		// a fence of iron round the yard, with a way in from the west
		for (int i = -40; i <= 40; i++) {
			for (int x : new int[] {-46, 46}) {
				if (x > 0 || Math.abs(i) > 4) {
					to.put(x, 0, i, "polished_deepslate").fill(x, 1, i, x, 3, i, Math.floorMod(i, 8) == 0 ? "polished_deepslate_wall" : "iron_bars");
				}
			}
		}
		for (int i = -46; i <= 46; i++) {
			for (int z : new int[] {-40, 40}) {
				to.put(i, 0, z, "polished_deepslate").fill(i, 1, z, i, 3, z, Math.floorMod(i, 8) == 0 ? "polished_deepslate_wall" : "iron_bars");
			}
		}
		for (int s : new int[] {-5, 5}) {
			to.fill(-46, 0, s, -46, 6, s, "deepslate_bricks").put(-46, 7, s, "lantern");
		}
		// the casting hall, open to the yard on its south side
		int x0 = -38, x1 = -14, z0 = -30, z1 = -14;
		to.fill(x0, 0, z0, x1, 0, z1, "polished_blackstone_bricks").fill(x0, 1, z0, x1, 9, z1, "air");
		to.walls(x0, 1, z0, x1, 7, z1, "bricks").walls(x0, 1, z0, x1, 1, z1, "deepslate_bricks").fill(x0 + 3, 1, z1, x1 - 3, 5, z1, "air").fill(x0 + 3, 6, z1, x1 - 3, 6, z1, "stripped_dark_oak_log[axis=x]");
		to.fill(x0, 8, z0, x1, 8, z1, "waxed_weathered_cut_copper_slab[type=bottom]").fill(x0 + 5, 8, z0 + 5, x1 - 5, 8, z1 - 5, "iron_bars");
		for (int x = x0 + 4; x < x1 - 2; x += 6) {
			// each furnace: its mouth, its fire and its chimney
			to.fill(x - 1, 1, z0 + 1, x + 1, 3, z0 + 2, "nether_bricks").put(x, 1, z0 + 2, "blast_furnace[facing=south,lit=true]").put(x, 2, z0 + 1, "magma_block");
			to.fill(x, 4, z0 + 1, x, 13, z0 + 1, "brick_wall").put(x, 14, z0 + 1, "campfire[lit=true,signal_fire=true]");
		}
		to.fill(x0 + 5, 0, z0 + 8, x1 - 5, 0, z0 + 8, "lava").fill(x0 + 4, 1, z0 + 7, x1 - 4, 1, z0 + 7, "iron_bars").fill(x0 + 4, 1, z0 + 9, x1 - 4, 1, z0 + 9, "iron_bars");
		// the stand where the inventor's arms are kept, at the hall's east end
		to.fill(x1 - 4, 1, z0 + 11, x1 - 2, 1, z0 + 13, "polished_blackstone_slab[type=bottom]").fill(x1 - 1, 1, z0 + 12, x1 - 1, 4, z0 + 12, "waxed_oxidized_copper_bulb[lit=false]").put(x1 - 1, 5, z0 + 12, "redstone_lamp[lit=true]");
		// the yard: coal, iron, crates of what's made
		for (int[] heap : new int[][] {{-34, 20}, {-26, 26}, {-36, 30}}) {
			to.disc(heap[0], 1, heap[1], 3.2, "coal_block").disc(heap[0], 2, heap[1], 2.0, "coal_block").put(heap[0], 3, heap[1], "coal_block");
		}
		for (int i = 0; i < 4; i++) {
			to.fill(-20 + i * 3, 1, 22, -19 + i * 3, 1, 25, "iron_block").fill(-20 + i * 3, 2, 22, -19 + i * 3, 2, 23, "iron_block");
		}
		for (int[] crate : new int[][] {{-12, -8}, {-12, -6}, {-10, -8}, {-34, 8}, {-32, 8}, {-34, 10}, {-10, 30}, {-12, 32}}) {
			to.put(crate[0], 1, crate[1], "barrel[facing=up]");
		}
		to.put(-12, 2, -8, "barrel[facing=up]").put(-34, 2, 8, "barrel[facing=up]");
		// a line of rails from the hall to the gate
		to.fill(-45, 0, 1, -12, 0, 1, "gravel").fill(-45, 1, 1, -12, 1, 1, "rail[shape=east_west]");
		to.fill(-26, 0, -13, -26, 0, 0, "gravel").fill(-26, 1, -13, -26, 1, 0, "rail[shape=north_south]");
	}

	// ---------------------------------------------------------------- the talking field, and the rocks over it

	private static void field(SparedSketch to) {
		to.disc(0, 0, 0, 26.0, "coarse_dirt");
		for (int x = -24; x <= 24; x++) {
			for (int z = -24; z <= 24; z++) {
				if (x * x + z * z <= 24 * 24 && Math.floorMod(x * 5 + z * 7 + x * z, 4) != 0) {
					to.put(x, 0, z, "grass_block");
				}
			}
		}
		// the line itself, across the middle of it, in the other world's rock
		to.fill(0, 0, -26, 0, 0, 26, "cobbled_deepslate");
		// one long table that stands on both sides of it
		to.fill(-4, 1, -1, 4, 1, 1, "dark_oak_slab[type=top]").put(0, 2, 0, "candle[candles=4,lit=true]");
		for (int s : new int[] {-1, 1}) {
			String cloth = s < 0 ? "green" : "gray";
			int px = s * 16;
			for (int cx : new int[] {-4, 4}) {
				for (int cz : new int[] {-4, 4}) {
					to.fill(px + cx, 1, cz, px + cx, 4, cz, "stripped_spruce_log[axis=y]");
				}
			}
			for (int i = 0; i < 4; i++) {
				to.walls(px - 5 + i, 5 + i, -5 + i, px + 5 - i, 5 + i, 5 - i, (i % 2 == 0 ? cloth : "white") + "_wool");
			}
			to.fill(px - 1, 8, -1, px + 1, 8, 1, cloth + "_wool").put(px, 7, 0, "lantern[hanging=true]");
			to.fill(px - 2, 1, 4, px + 2, 1, 4, cloth + "_carpet").put(px, 1, -3, "barrel[facing=up]");
		}
		// a stone for each town that was under the line
		for (int i = 0; i < 9; i++) {
			double a = Math.PI * (0.62 + i * 0.095);
			int x = (int) Math.round(Math.cos(a) * 22.0), z = (int) Math.round(-Math.sin(a) * 22.0);
			to.put(x, 0, z, "cobbled_deepslate").fill(x, 1, z, x, 2 + i % 2, z, "deepslate_tile_wall").put(x, 1, z + 1, i % 3 == 0 ? "poppy" : "white_tulip");
		}
	}

	/** Where in the rocks somebody could lie with a clear sight of the talking field, from their middle, and how high. */
	static final int PERCH_X = 6, PERCH_Y = 12, PERCH_Z = 4;

	private static void ridge(SparedSketch to) {
		for (int x = -17; x <= 17; x++) {
			for (int z = -17; z <= 17; z++) {
				double d = Math.hypot(x * 0.9, z * 1.1) + Math.sin(x * 0.9) * 1.3 + Math.cos(z * 0.8 + x * 0.3) * 1.2;
				int top = (int) Math.round(14.5 * (1.0 - Math.pow(Math.max(0.0, d) / 16.0, 1.6)));
				for (int y = -3; y <= top; y++) {
					int s = Math.floorMod(x * 31 + y * 17 + z * 13, 11);
					to.put(x, y, z, y == top && s < 3 ? "coarse_dirt" : s < 5 ? "stone" : s < 8 ? "andesite" : "tuff");
				}
			}
		}
		// the ledge, cut in, with a lip to lie behind and a way up the back of it
		to.fill(PERCH_X - 3, PERCH_Y + 1, PERCH_Z - 3, PERCH_X + 1, PERCH_Y + 5, PERCH_Z + 2, "air").fill(PERCH_X - 3, PERCH_Y, PERCH_Z - 3, PERCH_X + 2, PERCH_Y, PERCH_Z + 3, "stone");
		to.fill(PERCH_X + 2, PERCH_Y + 1, PERCH_Z - 2, PERCH_X + 2, PERCH_Y + 1, PERCH_Z + 1, "cobblestone_wall");
		for (int i = 0; i < 13; i++) {
			int x = PERCH_X - 4 - i, y = PERCH_Y - i;
			to.fill(x, y, PERCH_Z - 1, x, y, PERCH_Z, "cobblestone").fill(x, y + 1, PERCH_Z - 1, x, y + 4, PERCH_Z, "air").fill(x, y - 2, PERCH_Z - 1, x, y - 1, PERCH_Z, "stone");
		}
	}

	// ---------------------------------------------------------------- the prison's gate

	private static void prison(SparedSketch to) {
		to.disc(0, 0, 0, 24.0, "polished_blackstone_bricks").disc(0, 0, 0, 20.0, "blackstone").disc(0, 0, 0, 7.0, "polished_blackstone");
		// the gate: a door's frame with nothing behind it
		to.fill(-4, 1, 0, 4, 9, 0, "polished_blackstone_bricks").fill(-2, 1, 0, 2, 7, 0, "air");
		to.fill(-5, 1, -1, -4, 10, 1, "polished_blackstone").fill(4, 1, -1, 5, 10, 1, "polished_blackstone").fill(-5, 10, -1, 5, 11, 1, "chiseled_polished_blackstone");
		for (int s : new int[] {-1, 1}) {
			tower(to, s * 17, -9, 3, 12);
			tower(to, s * 17, 11, 3, 10);
			to.fill(s * 8, 1, 3, s * 8, 3, 3, "polished_blackstone_wall").put(s * 8, 4, 3, "soul_lantern");
			for (int i = 0; i < 6; i++) {
				// (chains from the lintel out to the ground)
				to.put(s * (6 + i), 9 - i, 0, "iron_chain[axis=y]").put(s * (6 + i), 8 - i, 0, "iron_chain[axis=y]");
			}
			to.put(s * 12, 0, 0, "crying_obsidian");
		}
	}

	// ---------------------------------------------------------------- under the line

	private static void under(SparedSketch to) {
		int floor = -HALL_DOWN;
		// the hall: a round room cut out of the other world's rock
		for (int x = -HALL_WIDE - 2; x <= HALL_WIDE + 2; x++) {
			for (int z = -HALL_WIDE - 2; z <= HALL_WIDE + 2; z++) {
				double d = Math.hypot(x, z);
				if (d > HALL_WIDE + 2.2) {
					continue;
				}
				int top = d >= HALL_WIDE ? 0 : (int) Math.round(HALL_HIGH * Math.sqrt(1.0 - d * d / (HALL_WIDE * HALL_WIDE)));
				for (int y = floor - 1; y <= floor + HALL_HIGH + 2; y++) {
					boolean open = y > floor && y <= floor + top;
					int s = Math.floorMod(x * 13 + z * 7 + y * 5, 9);
					if (open || y <= floor || d >= HALL_WIDE - 1.0 || y <= floor + top + 2) {
						to.put(x, y, z, open ? "air" : y == floor && d < 5.0 ? "polished_deepslate" : s < 4 ? "deepslate" : s < 7 ? "cobbled_deepslate" : "blackstone");
					}
				}
			}
		}
		// roots come down through its roof, from the woods that were over it
		for (int i = 0; i < 14; i++) {
			double a = i * 2.4, r = 3.0 + i % 5 * 2.2;
			int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r), top = floor + (int) Math.round(HALL_HIGH * Math.sqrt(1.0 - r * r / (HALL_WIDE * HALL_WIDE)));
			to.fill(x, top - 1 - i % 4, z, x, top, z, "mangrove_roots").put(x, top - 2 - i % 4, z, "hanging_roots");
		}
		for (int i = 0; i < 6; i++) {
			double a = i * Math.PI / 3.0 + 0.5;
			int x = (int) Math.round(Math.cos(a) * 11.0), z = (int) Math.round(Math.sin(a) * 11.0);
			to.fill(x, floor + 1, z, x, floor + 4, z, "stripped_pale_oak_wood").put(x, floor + 5, z, "pearlescent_froglight");
		}
		// the way down, from the crater's west side: a stair two wide, with a landing where it turns to the hall
		for (int i = 0; i <= HALL_DOWN; i++) {
			int x = -HALL_WIDE - HALL_DOWN + i + 1, y = -i;
			to.fill(x, y, 0, x, y, 1, "cobbled_deepslate").fill(x, y - 1, 0, x, y - 1, 1, "deepslate").fill(x, y + 1, 0, x, y + 3, 1, "air");
			if (i > 2) {
				to.put(x, y + 4, 0, "deepslate").put(x, y + 4, 1, "deepslate");
			}
			for (int z : new int[] {-1, 2}) {
				if (i > 1) {
					to.fill(x, y, z, x, y + 3, z, "deepslate");
				}
			}
			if (i % 9 == 5) {
				to.put(x, y + 2, 1, "wall_torch[facing=north]");
			}
		}
		to.fill(-HALL_WIDE, floor + 1, 0, -HALL_WIDE + 2, floor + 3, 1, "air");
		// a lean-to over the mouth of it, half fallen in
		int mx = -HALL_WIDE - HALL_DOWN;
		to.fill(mx - 2, 0, -2, mx + 1, 0, 3, "coarse_dirt").fill(mx - 1, 1, -2, mx - 1, 3, -2, "stripped_spruce_log[axis=y]").fill(mx - 1, 1, 3, mx - 1, 2, 3, "stripped_spruce_log[axis=y]");
		to.fill(mx - 2, 4, -2, mx + 3, 4, 0, "spruce_slab[type=bottom]").fill(mx - 1, 3, 1, mx + 2, 3, 3, "spruce_slab[type=bottom]");
	}
}
