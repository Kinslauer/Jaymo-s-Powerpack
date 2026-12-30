package com.jaymospowers.power.zfighter.outer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The settlements of the ten peoples ({@link OuterPeople}): one to a square of their world ({@link #APART}), the first of them close to where a
 * ship comes down by itself. Each is a round of level ground with a square in the middle, seven houses looking in on it, a pad for a ship
 * and paths between, worked out from the seed as the land is. Every people builds in its own shape ({@link Form}) and its own stuff.
 */
final class OuterTowns {
	/** How far apart they are, how far round the ground is level, and how far out it takes to be itself again (blocks). */
	static final int APART = 1500, ROUND = 36, BLENDS = 56;
	/** Where the houses stand, the pad, and how big the square is. */
	private static final double HOUSES = 22.0, PAD = 27.0, SQUARE = 9.0;
	/** Places looked at for the best ground, and how steep it may be. */
	private static final int TRIES = 24;

	private enum Form {
		DOME, BLOCK, HEX, SPIRE, TIERS, FORGE, CAP, TENT, IGLOO, BARREL
	}

	/** How a people builds: the shape, walls, what holds them up, windows, roof, floor, path, light, and what stands in the square. */
	private record Style(Form form, BlockState wall, BlockState rib, BlockState pane, BlockState roof, BlockState floor, BlockState path, BlockState light, BlockState proud) {
		static Style of(Form form, String... of) {
			return new Style(form, Pen.block(of[0]), Pen.block(of[1]), Pen.block(of[2]), Pen.block(of[3]), Pen.block(of[4]), Pen.block(of[5]), Pen.block(of[6]), Pen.block(of[7]));
		}
	}

	private static Style style(OuterPeople people) {
		return switch (people) {
			case VELARI -> Style.of(Form.DOME, "light_blue_stained_glass", "prismarine_bricks", "cyan_stained_glass", "prismarine_bricks", "smooth_quartz", "prismarine", "sea_lantern", "dark_prismarine");
			case KORRUN -> Style.of(Form.BLOCK, "cut_red_sandstone", "granite", "orange_stained_glass", "polished_granite", "smooth_red_sandstone", "red_sandstone", "ochre_froglight", "chiseled_red_sandstone");
			case IXI -> Style.of(Form.HEX, "honeycomb_block", "waxed_cut_copper", "yellow_stained_glass", "waxed_cut_copper", "stripped_oak_wood", "cut_sandstone", "ochre_froglight", "gold_block");
			case LUMENID -> Style.of(Form.SPIRE, "purple_stained_glass", "amethyst_block", "magenta_stained_glass", "quartz_bricks", "polished_diorite", "quartz_bricks", "pearlescent_froglight", "crying_obsidian");
			case SENNITH -> Style.of(Form.TIERS, "smooth_quartz", "stripped_cherry_wood", "white_stained_glass", "pink_terracotta", "cherry_planks", "polished_diorite", "pearlescent_froglight", "cherry_wood");
			case CORUNDI -> Style.of(Form.FORGE, "polished_blackstone_bricks", "polished_basalt", "red_stained_glass", "blackstone", "polished_blackstone", "gilded_blackstone", "shroomlight", "redstone_block");
			case THALLOI -> Style.of(Form.CAP, "mushroom_stem", "mossy_cobblestone", "lime_stained_glass", "red_mushroom_block", "moss_block", "podzol", "shroomlight", "jungle_wood");
			case KAAVI -> Style.of(Form.TENT, "white_wool", "stripped_acacia_wood", "light_blue_stained_glass", "blue_wool", "acacia_planks", "smooth_sandstone", "ochre_froglight", "yellow_wool");
			case MURREL -> Style.of(Form.IGLOO, "snow_block", "packed_ice", "light_blue_stained_glass", "snow_block", "spruce_planks", "packed_ice", "sea_lantern", "blue_ice");
			case FERRIK -> Style.of(Form.BARREL, "waxed_cut_copper", "iron_block", "gray_stained_glass", "waxed_weathered_cut_copper", "light_gray_concrete", "gray_concrete", "sea_lantern", "waxed_oxidized_cut_copper");
		};
	}

	/** One of them: its middle, the top block of its ground, which square it is, and how it's turned. */
	record Town(int x, int y, int z, int cx, int cz, double turn) {
		/** How far off its middle a place is. */
		double off(int px, int pz) {
			return Math.hypot(px - this.x, pz - this.z);
		}

		/** Which way house (or, 7, the pad) {@code i} is from the middle. */
		double way(int i) {
			return this.turn + Math.PI * 2.0 * i / 8.0;
		}

		/** The middle of house {@code i}. */
		int[] house(int i) {
			double far = i == 7 ? PAD : HOUSES;
			return new int[] {this.x + (int) Math.round(Math.cos(way(i)) * far), this.z + (int) Math.round(Math.sin(way(i)) * far)};
		}
	}

	/** What somebody there does, and where they stand (the block they stand in). */
	record Spot(String does, BlockPos at) {
	}

	private static final Town NONE = new Town(0, 0, 0, 0, 0, 0.0);

	private final OuterLand land;
	private final Style style;
	private final Map<Long, Town> known = new ConcurrentHashMap<>();

	private OuterTowns(OuterLand land, OuterPeople people) {
		this.land = land;
		this.style = style(people);
	}

	static @Nullable OuterTowns of(OuterLand land) {
		OuterPeople people = OuterPeople.of(land.world);
		return people == null ? null : new OuterTowns(land, people);
	}

	/** The one whose square has ({@code x}, {@code z}), however far from it that is; null where no ground was good enough. */
	@Nullable Town near(int x, int z) {
		int cx = Math.floorDiv(x - this.land.world.middle() + APART / 2, APART), cz = Math.floorDiv(z + APART / 2, APART);
		Town town = this.known.computeIfAbsent((long) cx << 32 ^ cz & 0xFFFFFFFFL, key -> this.settle(cx, cz));
		return town == NONE ? null : town;
	}

	/** The one with ({@code x}, {@code z}) on or about its ground, or null. */
	@Nullable Town at(int x, int z) {
		Town town = this.near(x, z);
		return town == null || Math.abs(x - town.x) > BLENDS || Math.abs(z - town.z) > BLENDS ? null : town;
	}

	/** Whether ({@code x}, {@code z}) is in one of them. */
	boolean in(int x, int z) {
		Town town = this.at(x, z);
		return town != null && town.off(x, z) <= ROUND + 1.0;
	}

	/** The ground there, {@code was} high by itself, as the town has it. */
	int level(int x, int z, int was) {
		Town town = this.at(x, z);
		if (town == null || this.land.kind == OuterKind.GIANT) {
			return was;
		}
		double off = town.off(x, z);
		return off >= BLENDS ? was : (int) Math.round(OuterNoise.lerp(OuterNoise.ease((off - ROUND) / (BLENDS - ROUND)), town.y, was));
	}

	private Town settle(int cx, int cz) {
		// (the first is always near where ships come down)
		boolean first = cx == 0 && cz == 0;
		int mx = this.land.world.middle() + cx * APART, mz = cz * APART;
		double turn = this.land.at(500, cx, cz) * Math.PI * 2.0;
		if (this.land.kind == OuterKind.GIANT) {
			// (an island of its own: OddLand)
			int spread = first ? 0 : 900;
			return new Town(mx + 90 + (int) ((this.land.at(501, cx, cz) - 0.5) * spread), OddLand.ISLES + 34, mz + 60 + (int) ((this.land.at(502, cx, cz) - 0.5) * spread), cx, cz, turn);
		}
		Town best = null;
		double worst = Double.MAX_VALUE;
		for (int i = 0; i < TRIES * (first ? 3 : 1); i++) {
			double spread = first ? 160.0 + i * 12.0 : 1100.0;
			int x = mx + (int) ((this.land.at(503, cx * 97 + i, cz) - 0.5) * spread), z = mz + (int) ((this.land.at(504, cx * 97 + i, cz) - 0.5) * spread);
			if (!this.land.settles(x, z)) {
				continue;
			}
			int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0;
			for (int j = 0; j < 9; j++) {
				int at = this.land.raw(x + (int) Math.round(Math.cos(j * 0.785) * (j == 8 ? 0 : 30)), z + (int) Math.round(Math.sin(j * 0.785) * (j == 8 ? 0 : 30)));
				low = Math.min(low, at);
				high = Math.max(high, at);
				sum += at;
			}
			if (high - low < worst) {
				worst = high - low;
				best = new Town(x, Math.max(sum / 9, OuterLand.SEA + 2), z, cx, cz, turn);
			}
		}
		return best == null || !first && worst > 26 ? NONE : best;
	}

	/** Who stands where: somebody who speaks for them all, somebody who trades, somebody who mends, two who keep watch, and whoever else. */
	List<Spot> spots(Town town) {
		List<Spot> out = new ArrayList<>();
		String[] does = {"speaker", "trader", "smith", "folk", "folk", "folk", "folk"};
		for (int i = 0; i < does.length; i++) {
			double far = HOUSES - 7.5;
			out.add(new Spot(does[i], new BlockPos(town.x + (int) Math.round(Math.cos(town.way(i)) * far), town.y + 1, town.z + (int) Math.round(Math.sin(town.way(i)) * far))));
		}
		for (int i = 0; i < 2; i++) {
			double way = town.way(i * 4) + 0.4;
			out.add(new Spot("guard", new BlockPos(town.x + (int) Math.round(Math.cos(way) * 31.0), town.y + 1, town.z + (int) Math.round(Math.sin(way) * 31.0))));
		}
		return out;
	}

	// ---------------------------------------------------------------- building it

	/** Its stones that are in the chunk {@code pen} writes. */
	void lay(Pen pen) {
		Town town = this.near(pen.x0 + 8, pen.z0 + 8);
		if (town == null || !pen.near(town.x, town.z, ROUND + 6)) {
			return;
		}
		for (int i = 0; i < 256; i++) {
			int x = pen.x0 + (i & 15), z = pen.z0 + (i >> 4);
			double off = town.off(x, z);
			if (off > ROUND + 3.0) {
				continue;
			}
			// (nothing over it but sky, whatever the land had there)
			for (int y = 1; y < 40; y++) {
				if (off <= ROUND && !pen.get(x, town.y + y, z).isAir()) {
					pen.set(x, town.y + y, z, Pen.AIR);
				}
			}
			this.square(pen, town, x, z, off);
			for (int h = 0; h < 8; h++) {
				int[] middle = town.house(h);
				int dx = x - middle[0], dz = z - middle[1];
				if (Math.abs(dx) > 8 || Math.abs(dz) > 8) {
					continue;
				}
				double c = -Math.cos(town.way(h)), s = -Math.sin(town.way(h));
				// (along: toward the middle of town, where its door is; side: across that)
				if (h == 7) {
					this.pad(pen, town, x, z, Math.hypot(dx, dz));
				} else {
					this.house(pen, town, h, x, z, dx, dz, dx * c + dz * s, -dx * s + dz * c);
				}
			}
		}
	}

	private void square(Pen pen, Town town, int x, int z, double off) {
		Style s = this.style;
		if (off < SQUARE) {
			pen.set(x, town.y, z, off > SQUARE - 1.3 ? s.rib : this.land.at(510, x, z) < 0.12 ? s.wall == s.floor ? s.path : s.floor : s.path);
		} else {
			// (a path to every door)
			double way = Math.atan2(z - town.z, x - town.x) - town.turn, near = Math.abs(way - Math.rint(way / (Math.PI / 4.0)) * (Math.PI / 4.0)) * off;
			if (near < 1.3 && off < HOUSES - 3.0) {
				pen.set(x, town.y, z, s.path);
			}
		}
		if (off < 3.4) {
			pen.set(x, town.y + 1, z, off > 2.4 ? s.rib : s.proud);
			if (off < 1.6) {
				pen.set(x, town.y + 2, z, s.proud);
			}
			if (off < 0.6) {
				for (int y = 3; y < 8; y++) {
					pen.set(x, town.y + y, z, y == 7 ? s.light : s.rib);
				}
			} else if (off < 1.2) {
				pen.set(x, town.y + 6, z, s.rib);
			}
		}
		for (int i = 0; i < 8; i++) {
			// lamps round the square, and round the edge of town
			double way = town.way(i) + Math.PI / 8.0;
			for (double far : new double[] {SQUARE + 1.0, ROUND - 1.5}) {
				if (x == town.x + (int) Math.round(Math.cos(way) * far) && z == town.z + (int) Math.round(Math.sin(way) * far)) {
					pen.set(x, town.y + 1, z, s.rib);
					pen.set(x, town.y + 2, z, s.rib);
					pen.set(x, town.y + 3, z, s.light);
				}
			}
		}
	}

	private void pad(Pen pen, Town town, int x, int z, double off) {
		if (off < 6.5) {
			int ring = (int) off;
			pen.set(x, town.y, z, off > 5.4 ? ((x + z) % 4 == 0 ? this.style.light : this.style.rib) : ring == 3 ? this.style.proud : this.style.floor);
		}
	}

	private void house(Pen pen, Town town, int which, int x, int z, int dx, int dz, double along, double side) {
		Style s = this.style;
		boolean big = which == 0;
		double round = big ? 6.2 : 5.0;
		int tall = switch (s.form) {
			case DOME, IGLOO -> (int) round + 1;
			case SPIRE -> big ? 19 : 14;
			case HEX -> big ? 15 : 10;
			case TIERS, CAP -> big ? 12 : 9;
			case BLOCK -> big ? 8 : 6;
			case FORGE -> 8;
			case TENT -> big ? 10 : 8;
			case BARREL -> 6;
		};
		double flat = Math.hypot(dx, dz), square = Math.max(Math.abs(along), Math.abs(side));
		for (int y = 0; y <= tall + 3; y++) {
			// (how far out from its middle the wall is at this height, and how far this place is)
			double wall = round, off = flat;
			boolean roof = false;
			switch (s.form) {
				case DOME -> wall = y > round ? -1.0 : Math.sqrt(Math.max(0.0, round * round - y * y * 0.8));
				case IGLOO -> wall = y > round - 0.5 ? -1.0 : Math.sqrt(Math.max(0.0, round * round - y * y * 1.1));
				case SPIRE -> wall = y > tall ? -1.0 : round * (1.0 - Math.pow(y / (double) tall, 1.7) * 0.94);
				case HEX -> {
					off = Math.max(Math.abs(side), Math.max(Math.abs(side * 0.5 + along * 0.866), Math.abs(side * 0.5 - along * 0.866)));
					roof = y >= tall - 4;
					wall = roof ? (tall - y) * round / 4.0 + 0.4 : round - 0.6;
				}
				case BLOCK -> {
					off = square;
					roof = y == tall;
					wall = y > tall ? -1.0 : roof ? round + 0.6 : round - 0.6 - (y > 3 ? 0.0 : 0.0);
				}
				case FORGE -> {
					off = square;
					roof = y >= 5;
					wall = roof ? round - 0.2 - (y - 5) * 1.4 : round - 0.6;
				}
				case TIERS -> {
					off = square;
					int up = y % 5;
					roof = y >= 4 && up >= 4 || y >= tall - 1;
					double shrink = (y / 5) * 1.6;
					wall = y > tall ? -1.0 : roof ? round + 1.0 - shrink - (y >= tall - 1 ? 1.5 + (y - tall + 1) : 0.0) : round - 0.8 - shrink;
				}
				case CAP -> {
					roof = y >= tall - 4;
					double up = (y - (tall - 4)) / 4.0;
					wall = y > tall ? -1.0 : roof ? (round + 2.2) * Math.sqrt(Math.max(0.0, 1.0 - up * up * 0.92)) : round - 1.0 + Math.max(0, 2 - y) * 0.4;
				}
				case TENT -> {
					roof = y >= 3;
					wall = y > tall ? -1.0 : roof ? (round + 0.7) * (1.0 - (y - 3) / (double) (tall - 2)) + 0.3 : round - 0.3;
				}
				case BARREL -> {
					off = Math.hypot(side, y * 0.92);
					wall = Math.abs(along) > round ? -1.0 : round - 0.4;
				}
			}
			if (off > wall + 0.5 || y == 0 && off > wall + 0.2) {
				continue;
			}
			boolean ends = s.form == Form.BARREL && Math.abs(along) > round - 1.0, skin = off > wall - 0.55 || ends || roof && s.form != Form.TENT && s.form != Form.HEX && s.form != Form.CAP && y == tall;
			BlockState of;
			if (y == 0) {
				of = s.floor;
			} else if (skin) {
				double turn = Math.atan2(side, along), step = Math.PI / 4.0;
				boolean rib = Math.abs(turn - Math.rint(turn / step) * step) * flat < 0.65, door = along > 0.0 && Math.abs(side) < 1.1 && y <= (big ? 3 : 2) && !roof, window = !rib && !roof && (y == 2 || y == 3 || s.form == Form.HEX && y % 5 == 3);
				if (door) {
					of = Pen.AIR;
				} else if (along > 0.0 && Math.abs(side) < 2.1 && y <= (big ? 4 : 3) && !roof) {
					of = s.rib;
				} else if (roof) {
					of = s.form == Form.TENT && (int) Math.floor((turn + Math.PI) / (Math.PI / 6.0)) % 2 == 0 ? s.wall : s.form == Form.CAP && this.land.at(511, x, y, z) < 0.09 ? s.light : s.roof;
				} else {
					of = window ? s.pane : rib ? s.rib : s.form == Form.SPIRE && y > tall - 4 ? s.rib : s.wall;
				}
			} else {
				of = this.inside(which, dx, y, dz, along, side, round, roof, wall);
			}
			pen.set(x, town.y + y, z, of);
		}
		if (s.form == Form.FORGE && dx == -(int) Math.signum(along) * 0 && Math.abs(side - 2.5) < 0.6 && Math.abs(along + 2.5) < 0.6) {
			// (its chimney)
			for (int y = 5; y < 12; y++) {
				pen.set(x, town.y + y, z, y == 11 ? Pen.block("magma_block") : s.rib);
			}
		}
	}

	private static final BlockState CRAFTS = Pen.block("crafting_table"), ANVIL = Pen.block("anvil"), BOOKS = Pen.block("bookshelf"), MAPS = Pen.block("cartography_table"), SMITHING = Pen.block("smithing_table"),
		LOOM = Pen.block("loom"), HAY = Pen.block("hay_block"), CARPET = Pen.block("red_carpet"), STONES = Pen.block("stonecutter");

	/** What's in a house: a light over the middle, a rug under it, and what whoever lives there does. */
	private BlockState inside(int which, int dx, int y, int dz, double along, double side, double round, boolean roof, double wall) {
		if (dx == 0 && dz == 0 && y == (wall > 2.0 && !roof ? 4 : 5)) {
			return this.style.light;
		}
		if (y == 1) {
			boolean back = along < -round + 2.6 && along > -round + 1.3;
			if (back && Math.abs(side) < 2.6) {
				int place = (int) Math.round(side) + 2;
				return switch (which) {
					case 0 -> place % 2 == 0 ? BOOKS : MAPS;
					case 1 -> place % 2 == 0 ? HAY : LOOM;
					case 2 -> place == 2 ? ANVIL : place % 2 == 0 ? SMITHING : STONES;
					default -> place == 1 + which % 3 ? CRAFTS : place == 0 ? BOOKS : Pen.AIR;
				};
			}
			if (Math.hypot(dx, dz) < 1.8) {
				return CARPET;
			}
		}
		return Pen.AIR;
	}
}
