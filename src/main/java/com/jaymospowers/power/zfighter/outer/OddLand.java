package com.jaymospowers.power.zfighter.outer;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The ground of the {@link OuterWorld}s that are like nothing at home, made as {@link OuterLand} makes the rest.
 * <ul>
 * <li><b>Giants</b>: islands afloat in the wind ({@link #ISLES}), and nothing between them and the dark floor far below ({@link #FLOOR}).</li>
 * <li><b>Slime</b>: hills of it, ponds, and great domes with a light in the middle.</li>
 * <li><b>Honey</b>: one comb, cell after cell: some full of honey, some grown over, some stood up as towers.</li>
 * <li><b>Blossom</b>: valley after valley of trees in flower, and their petals.</li>
 * <li><b>Crystal</b>: pale broken ground under crystals as tall as towers.</li>
 * <li><b>Coral</b>: a shallow sea, reef all over its bed, and sandy islets.</li>
 * <li><b>Grove</b>: trees as thick as houses and a hundred blocks tall, each hollow at the foot, and a wood under them.</li>
 * <li><b>Glass</b>: a shell of ice over a deep dark sea, cracked through here and there.</li>
 * <li><b>Living</b>: folds of moss with something pink and glowing down between them, and eyes that look up.</li>
 * </ul>
 */
final class OddLand extends OuterLand {
	/** About where a giant's floor is, and the lowest any of its islands' tops are. */
	static final int FLOOR = -42, ISLES = 118;
	/** How far under the ice the water of {@link OuterKind#GLASS} stands, and about how high the ice is. */
	private static final int SHELL = 96;

	private static final BlockState SLIME = Pen.block("slime_block"), LIME = Pen.block("lime_terracotta"), GREEN = Pen.block("green_terracotta"), JELLY = Pen.block("lime_stained_glass"),
		VERDANT = Pen.block("verdant_froglight"), OCHRE = Pen.block("ochre_froglight"), PEARL = Pen.block("pearlescent_froglight"), HONEY = Pen.block("honey_block"), COMB = Pen.block("honeycomb_block"),
		PETALS = Pen.block("pink_petals").setValue(BlockStateProperties.FLOWER_AMOUNT, 4), FEW = Pen.block("pink_petals"), CHERRY_LOG = Pen.block("cherry_log"), CHERRY_LEAF = Pen.block("cherry_leaves"),
		CLUSTER = Pen.block("amethyst_cluster"), BUDS = Pen.block("large_amethyst_bud"), VIOLET = Pen.block("purple_stained_glass"), SEAGRASS = Pen.block("seagrass"), PICKLE = Pen.block("sea_pickle"),
		LANTERN = Pen.block("sea_lantern"), PRISMARINE = Pen.block("prismarine"), DARK_OAK = Pen.block("dark_oak_log"), DARK_WOOD = Pen.block("dark_oak_wood"), DARK_LEAF = Pen.block("dark_oak_leaves"),
		OAK_LEAF = Pen.block("oak_leaves"), AZALEA = Pen.block("flowering_azalea_leaves"), LAYER = Pen.block("snow"), PINK = Pen.block("stripped_cherry_wood"), ROOTED = Pen.block("rooted_dirt"), QUARTZ = Pen.block("smooth_quartz"), PALE_WOOD = Pen.block("stripped_pale_oak_wood"),
		BUSH = Pen.block("flowering_azalea"), CRYING = Pen.block("crying_obsidian"), DIAMONDS = Pen.block("deepslate_diamond_ore");
	private static final String[] REEFS = {"tube", "brain", "bubble", "fire", "horn"};
	private static final BlockState[] REEF = new BlockState[REEFS.length], TWIGS = new BlockState[REEFS.length], FANS = new BlockState[REEFS.length];

	static {
		for (int i = 0; i < REEFS.length; i++) {
			REEF[i] = Pen.block(REEFS[i] + "_coral_block");
			TWIGS[i] = Pen.block(REEFS[i] + "_coral");
			FANS[i] = Pen.block(REEFS[i] + "_coral_fan");
		}
	}

	/** What a giant's islands are made of, one row to each giant: the top, under it, the rest, what shines in it, what hangs from it, its trees' wood and leaves, and what grows. */
	private static final BlockState[][] ISLE = {
		row("moss_block", "packed_mud", "smooth_sandstone", "ochre_froglight", "dripstone_block", "acacia_log", "acacia_leaves", "short_dry_grass"),
		row("snow_block", "calcite", "diorite", "pearlescent_froglight", "packed_ice", "birch_log", "pale_oak_leaves", "fern"),
		row("mycelium", "smooth_basalt", "blackstone", "crying_obsidian", "amethyst_block", "dark_oak_log", "azalea_leaves", "brown_mushroom"),
		row("warped_nylium", "prismarine", "tuff", "sea_lantern", "dark_prismarine", "warped_stem", "warped_wart_block", "warped_roots"),
		row("crimson_nylium", "red_terracotta", "granite", "shroomlight", "nether_wart_block", "crimson_stem", "nether_wart_block", "crimson_roots")};

	private static BlockState[] row(String... ids) {
		BlockState[] out = new BlockState[ids.length];
		for (int i = 0; i < ids.length; i++) {
			out[i] = Pen.block(ids[i]);
		}
		return out;
	}

	OddLand(OuterWorld world, long seed) {
		super(world, seed);
	}

	// ---------------------------------------------------------------- how high

	@Override
	boolean wet() {
		return switch (this.kind) {
			case SLIME, BLOSSOM, CORAL, GROVE -> true;
			default -> false;
		};
	}

	@Override
	int raw(int x, int z) {
		return switch (this.kind) {
			case GIANT -> {
				int[] isles = this.isles(x, z);
				int top = this.floor(x, z);
				for (int i = 0; i < isles.length; i += 2) {
					top = Math.max(top, isles[i]);
				}
				yield top;
			}
			case SLIME -> (int) Math.round(53.0 + 27.0 * Math.sqrt(this.soft(1, x / 62.0, z / 62.0)) * (0.55 + 0.45 * this.soft(2, x / 150.0, z / 150.0)) + 3.0 * this.soft(3, x / 14.0, z / 14.0));
			case HONEY -> this.comb(x, z);
			case BLOSSOM -> {
				double h = 64.0 + (this.broad(1, x / 145.0, z / 145.0) - 0.38) * 62.0, river = this.line(6, x / 230.0, z / 230.0, 0.05);
				yield (int) Math.round(h > 56.0 ? 56.0 + (h - 56.0) * ease(river) : h);
			}
			case SHARD -> {
				double h = 62.0 + (this.broad(1, x / 120.0, z / 120.0) - 0.4) * 56.0, broken = Math.abs(this.soft(4, x / 26.0, z / 26.0) - 0.5) * 2.0;
				yield (int) Math.round(h + 7.0 * broken * broken + 5.0 * ease((this.broad(8, x / 45.0, z / 45.0) - 0.55) / 0.03));
			}
			case CORAL -> {
				double h = 28.0 + this.broad(1, x / 130.0, z / 130.0) * 44.0 + 5.0 * this.soft(4, x / 18.0, z / 18.0);
				// (islets, flat on top)
				yield (int) Math.round(h > SEA + 1 ? SEA + 1 + (h - SEA - 1) * 0.45 : h);
			}
			case GROVE -> (int) Math.round(57.0 + this.broad(1, x / 170.0, z / 170.0) * 28.0 + 2.0 * this.soft(4, x / 17.0, z / 17.0));
			case GLASS -> this.cracked(x, z) ? this.bed(x, z) : this.shell(x, z);
			case LIVING -> (int) Math.round(58.0 + 30.0 * this.broad(1, x / 210.0, z / 210.0) + 11.0 * ease(this.fold(x, z) * 1.5));
			default -> super.ground(x, z);
		};
	}

	@Override
	int top(int x, int z) {
		int ground = this.ground(x, z);
		return this.kind == OuterKind.GLASS ? Math.max(ground, SHELL) : Math.max(ground, this.wet() ? SEA : ground);
	}

	/** The floor of a giant. */
	private int floor(int x, int z) {
		return FLOOR + (int) Math.round(9.0 * this.broad(320, x / 70.0, z / 70.0) - 4.0);
	}

	/** Every island of a giant over a place: its top and its bottom, for each. */
	private int[] isles(int x, int z) {
		int[] out = new int[4];
		int many = 0;
		OuterTowns.Town town = this.towns() == null ? null : this.towns().at(x, z);
		if (town != null) {
			// (one of its own for whoever lives here, level on top)
			double off = town.off(x, z) / (OuterTowns.ROUND + 5.0) + (this.soft(312, x / 9.0, z / 9.0) - 0.5) * 0.08;
			if (off < 1.0) {
				out[many++] = town.y();
				out[many++] = (int) Math.round(town.y() - 3.0 - 30.0 * Math.pow(1.0 - off * off, 1.3) * (0.7 + 0.6 * this.soft(313, x / 8.0, z / 8.0)));
			}
			if (town.off(x, z) < OuterTowns.BLENDS) {
				// (and nothing over it or by it)
				return java.util.Arrays.copyOf(out, many);
			}
		}
		for (int layer = 0; layer < 2; layer++) {
			int apart = layer == 0 ? 98 : 82, cx = Math.floorDiv(x, apart), cz = Math.floorDiv(z, apart), salt = 300 + layer * 8;
			for (int i = -1; i <= 1; i++) {
				for (int j = -1; j <= 1; j++) {
					int ix = cx + i, iz = cz + j;
					if (this.at(salt, ix, iz) > (layer == 0 ? 0.86 : 0.55)) {
						continue;
					}
					double size = this.at(salt + 1, ix, iz), round = layer == 0 ? 20.0 + 40.0 * size * size : 11.0 + 17.0 * size;
					double px = ix * apart + apart * (0.25 + 0.5 * this.at(salt + 2, ix, iz)), pz = iz * apart + apart * (0.25 + 0.5 * this.at(salt + 3, ix, iz));
					double off = Math.hypot(x - px, z - pz) / round;
					if (off > 1.25) {
						continue;
					}
					off += (this.broad(salt + 4, x / 19.0, z / 19.0) - 0.45) * 0.55;
					if (off >= 1.0) {
						continue;
					}
					double in = 1.0 - Math.max(0.0, off) * Math.max(0.0, off), middle = (layer == 0 ? ISLES + 8 : ISLES + 72) + 46.0 * this.at(salt + 5, ix, iz);
					int top = (int) Math.round(middle + 5.0 * this.broad(salt + 6, x / 30.0, z / 30.0) * ease(in * 3.0) - 2.5 * (1.0 - ease(in * 2.5)));
					int bottom = (int) Math.round(middle - 1.0 - round * 0.85 * Math.pow(in, 1.5) * (0.55 + 0.9 * this.soft(salt + 7, x / 9.0, z / 9.0) * this.soft(salt + 7, z / 23.0, x / 23.0)));
					if (many + 2 > out.length) {
						out = java.util.Arrays.copyOf(out, out.length + 4);
					}
					out[many++] = top;
					out[many++] = Math.min(top, bottom);
				}
			}
		}
		return java.util.Arrays.copyOf(out, many);
	}

	/** How wide a cell of the comb is, and its walls (blocks). */
	private static final double CELL = 13.0, WALL = 1.15;

	/** The cell of the comb that a place is in: which (two numbers), and how far it is from the cell's edge. */
	private static double[] cell(int x, int z) {
		double q = (0.57735 * x - z / 3.0) / CELL, r = z * 2.0 / 3.0 / CELL, s = -q - r;
		double rq = Math.rint(q), rr = Math.rint(r), rs = Math.rint(s), dq = Math.abs(rq - q), dr = Math.abs(rr - r), ds = Math.abs(rs - s);
		if (dq > dr && dq > ds) {
			rq = -rr - rs;
		} else if (dr > ds) {
			rr = -rq - rs;
		}
		double dx = x - CELL * 1.73205 * (rq + rr / 2.0), dz = z - CELL * 1.5 * rr, edge = CELL * 0.866025;
		double off = Math.max(Math.abs(dx), Math.max(Math.abs(dx * 0.5 + dz * 0.866025), Math.abs(dx * 0.5 - dz * 0.866025)));
		return new double[] {rq, rr, edge - off};
	}

	/** What cell ({@code q}, {@code r}) is: 0 honey, 1 grown over, 2 empty, 3 a tower. */
	private int full(int q, int r) {
		double roll = this.at(330, q, r);
		return roll < 0.3 ? 0 : roll < 0.68 ? 1 : roll < 0.92 ? 2 : 3;
	}

	/** How high the floor of that cell is, wall and all. */
	private int raised(int q, int r) {
		double x = CELL * 1.73205 * (q + r / 2.0), z = CELL * 1.5 * r;
		return (int) (62.0 + 42.0 * this.broad(1, x / 190.0, z / 190.0) + 5.0 * this.at(331, q, r)) + (this.full(q, r) == 3 ? 22 + (int) (24 * this.at(332, q, r)) : 0);
	}

	private int comb(int x, int z) {
		double[] cell = cell(x, z);
		int q = (int) cell[0], r = (int) cell[1], full = this.full(q, r), high = this.raised(q, r);
		return cell[2] < WALL ? high + 1 : full == 2 ? high - 6 : full == 1 ? high - 1 : high;
	}

	/** How far up out of the crease between two folds a place is: 0 down in it, 1 on top. */
	private double fold(int x, int z) {
		double f = 6.0 * (this.soft(370, x / 105.0, z / 105.0) * 0.78 + this.soft(371, x / 44.0, z / 44.0) * 0.22);
		return Math.abs(2.0 * (f - Math.floor(f)) - 1.0);
	}

	private boolean cracked(int x, int z) {
		return this.line(340, x / 260.0, z / 260.0, 0.02) < 0.55;
	}

	private int shell(int x, int z) {
		return SHELL + 4 + (int) Math.round(9.0 * this.broad(341, x / 90.0, z / 90.0));
	}

	/** The bed of the sea under the ice. */
	private int bed(int x, int z) {
		return (int) Math.round(-8.0 + 70.0 * this.broad(344, x / 140.0, z / 140.0) + 46.0 * ease((this.soft(348, x / 34.0, z / 34.0) - 0.86) / 0.1));
	}

	// ---------------------------------------------------------------- blocks

	@Override
	BlockState skin(int x, int y, int z, int deep, double patch) {
		BlockState rock = y < 0 ? DEEPSLATE : STONE;
		return switch (this.kind) {
			case SLIME -> deep < 2 ? y < SEA ? CLAY : patch < 0.52 ? SLIME : MOSS : deep < 9 ? patch < 0.45 ? LIME : GREEN : rock;
			case HONEY -> {
				double[] cell = cell(x, z);
				if (y < 24) {
					yield rock;
				}
				int full = this.full((int) cell[0], (int) cell[1]);
				yield cell[2] < WALL ? COMB : full == 0 || full == 3 ? deep < 5 ? HONEY : COMB : full == 1 ? deep == 0 ? GRASS : deep < 3 ? DIRT : COMB
					: deep == 0 && this.at(333, x, z) < 0.03 ? OCHRE : deep < 12 ? COMB : YELLOW;
			}
			case BLOSSOM -> deep == 0 ? y < SEA ? CLAY : GRASS : deep < 4 ? DIRT : deep < 16 && patch > 0.55 ? CALCITE : rock;
			case SHARD -> deep < 1 ? patch < 0.3 ? AMETHYST : patch < 0.5 ? CALCITE : SMOOTH_BASALT : deep < 7 ? patch < 0.5 ? CALCITE : SMOOTH_BASALT : deep < 9 ? AMETHYST : rock;
			case CORAL -> {
				if (y >= SEA - 3 || patch < 0.36) {
					yield deep < 4 ? SAND : deep < 9 ? SANDSTONE : rock;
				}
				yield deep < 3 ? REEF[this.reef(x, z)] : deep < 7 ? CALCITE : rock;
			}
			case LIVING -> {
				double fold = this.fold(x, z);
				yield fold < 0.16 ? deep == 0 && fold < 0.07 && this.at(372, x, z) < 0.5 ? PEARL : deep < 12 ? PINK : rock : deep == 0 ? patch > 0.62 ? GRASS : MOSS : deep < 3 ? ROOTED : deep < 14 ? PINK : rock;
			}
			case GROVE -> deep == 0 ? y < SEA ? CLAY : patch < 0.4 ? PODZOL : patch < 0.55 ? MOSS : GRASS : deep < 5 ? DIRT : rock;
			default -> rock;
		};
	}

	/** Which coral a stretch of reef is of. */
	private int reef(int x, int z) {
		return Math.min(4, (int) (5.0 * Math.clamp((this.broad(350, x / 34.0, z / 34.0) - 0.22) / 0.56, 0.0, 0.999)));
	}

	@Override
	double wide() {
		return this.kind == OuterKind.SHARD ? 2.0 : this.kind == OuterKind.CORAL ? 0.7 : 1.2;
	}

	@Override
	BlockState floor(int x, int y, int z) {
		double roll = this.at(43, x, y, z);
		return switch (this.kind) {
			case SLIME -> roll < 0.3 ? SLIME : roll < 0.33 ? VERDANT : null;
			case HONEY -> roll < 0.3 ? HONEY : roll < 0.33 ? OCHRE : null;
			case SHARD -> roll < 0.4 ? AMETHYST : roll < 0.5 ? CALCITE : null;
			case LIVING -> roll < 0.3 ? MOSS : roll < 0.34 ? PEARL : null;
			case BLOSSOM, GROVE -> roll < 0.5 ? MOSS : null;
			default -> null;
		};
	}

	@Override
	BlockState under(int x, int y, int z) {
		double roll = this.at(44, x, y, z);
		return switch (this.kind) {
			case SHARD -> roll < 0.1 && this.at(43, x, y - 1, z) < 0.4 ? roll < 0.05 ? CLUSTER : BUDS : null;
			case BLOSSOM, GROVE -> roll < 0.1 ? CARPET : null;
			default -> null;
		};
	}

	@Override
	boolean bears(BlockState was, int y) {
		return super.bears(was, y) || was == COMB && y < 60 || this.kind == OuterKind.GIANT && y > ISLES - 60 && was == ISLE[this.look % ISLE.length][2];
	}

	@Override
	Vein[] veins() {
		return switch (this.kind) {
			// (the islands are small: they need a lot of tries)
			case GIANT -> new Vein[] {vein("gold", 26.0, 8, 95, 250), vein("copper", 30.0, 10, 95, 250), vein(this.look == 0 || this.look == 3 ? "emerald" : "redstone", 24.0, 6, 95, 250),
				vein("diamond", 5.0, 6, -58, -38), vein(this.look == 1 || this.look == 4 ? "lapis" : "iron", 26.0, 8, 95, 250)};
			case SLIME -> new Vein[] {vein("copper", 15.0, 12, -10, 60), vein("emerald", 7.0, 5, -40, 50), vein("iron", 9.0, 9, -40, 60), vein("lapis", 5.0, 7, -50, 30)};
			case HONEY -> new Vein[] {vein("gold", 19.0, 10, -50, 60), vein("copper", 12.0, 12, -10, 60), vein("coal", 8.0, 11, 0, 60), vein("redstone", 4.0, 8, -58, 10)};
			case BLOSSOM -> new Vein[] {vein("iron", 10.0, 9, -40, 70), vein("coal", 12.0, 12, 0, 90), vein("lapis", 9.0, 8, -50, 50), vein("gold", 5.0, 7, -50, 40)};
			case SHARD -> new Vein[] {vein("diamond", 8.0, 7, -58, 40), vein("redstone", 14.0, 9, -58, 50), vein("lapis", 10.0, 8, -50, 60), vein("emerald", 4.0, 4, -40, 60)};
			case CORAL -> new Vein[] {vein("copper", 16.0, 13, -20, 45), vein("gold", 8.0, 8, -50, 30), vein("lapis", 10.0, 9, -50, 40), vein("iron", 6.0, 8, -40, 45)};
			case GROVE -> new Vein[] {vein("coal", 17.0, 14, 0, 70), vein("iron", 13.0, 10, -40, 70), vein("emerald", 6.0, 5, -40, 70), vein("copper", 8.0, 11, -10, 70)};
			case LIVING -> new Vein[] {vein("emerald", 9.0, 5, -40, 50), vein("lapis", 8.0, 8, -50, 40), vein("iron", 8.0, 9, -40, 50), vein("redstone", 8.0, 8, -58, 30)};
			case GLASS -> new Vein[] {vein("diamond", 9.0, 7, -58, 30), vein("lapis", 12.0, 9, -50, 50), vein("gold", 6.0, 8, -50, 40), vein("iron", 8.0, 9, -40, 50)};
			default -> super.veins();
		};
	}

	// ---------------------------------------------------------------- making a chunk

	@Override
	void column(Pen pen, int x, int z) {
		if (this.kind == OuterKind.GIANT) {
			this.aloft(pen, x, z);
		} else if (this.kind == OuterKind.GLASS) {
			this.sealed(pen, x, z);
		} else {
			super.column(pen, x, z);
		}
	}

	private void bottom(Pen pen, int x, int z, int top, java.util.function.IntFunction<BlockState> block) {
		for (int y = -64; y <= top; y++) {
			pen.set(x, y, z, y < -60 && (y == -64 || this.at(40, x, y, z) < 0.55) ? BEDROCK : block.apply(y));
		}
	}

	private void aloft(Pen pen, int x, int z) {
		BlockState[] of = ISLE[this.look % ISLE.length];
		double patch = this.broad(17, x / 21.0, z / 21.0);
		int floor = this.floor(x, z);
		this.bottom(pen, x, z, floor, y -> y < floor - 2 ? DEEPSLATE : patch < 0.42 ? CALCITE : patch < 0.6 ? SMOOTH_BASALT : BLACKSTONE);
		double roll = this.at(18, x, z);
		if (roll < 0.006) {
			pen.set(x, floor, z, DIAMONDS);
		} else if (roll < 0.01) {
			pen.set(x, floor, z, of[3]);
		}
		int[] isles = this.isles(x, z);
		for (int i = 0; i < isles.length; i += 2) {
			int top = isles[i], bottom = isles[i + 1];
			for (int y = bottom; y <= top; y++) {
				int deep = top - y;
				pen.set(x, y, z, this.at(302 + i, x, y, z) < (y < bottom + 4 ? 0.05 : 0.004) ? of[3] : deep == 0 ? of[0] : deep < 4 ? of[1] : of[2]);
			}
			// (what hangs from under it)
			if (top - bottom > 8 && this.at(311, x, z) < 0.05) {
				for (int y = 1 + (int) (9 * this.at(312, x, z)); y > 0; y--) {
					pen.set(x, bottom - y, z, of[4]);
				}
			}
			if (roll > 0.9 && !this.ruins().on(x, z) && pen.get(x, top + 1, z).isAir()) {
				pen.set(x, top + 1, z, this.look == 1 && roll < 0.97 ? LAYER : of[7]);
			}
		}
	}

	private void sealed(Pen pen, int x, int z) {
		int bed = this.bed(x, z), shell = this.shell(x, z), under = SHELL - 1 - (int) (7.0 * this.soft(342, x / 27.0, z / 27.0));
		double patch = this.broad(17, x / 26.0, z / 26.0), roll = this.at(18, x, z);
		boolean cracked = this.cracked(x, z);
		this.bottom(pen, x, z, bed, y -> y < bed - 4 ? y < 0 ? DEEPSLATE : STONE : patch < 0.36 ? GRAVEL : patch < 0.6 ? CLAY : PRISMARINE);
		for (int y = bed + 1; y <= SHELL; y++) {
			pen.set(x, y, z, WATER);
		}
		if (roll < 0.004) {
			pen.set(x, bed, z, roll < 0.001 ? MAGMA : LANTERN);
		} else if (roll < 0.16) {
			pen.set(x, bed + 1, z, roll < 0.03 ? PICKLE : SEAGRASS);
		}
		if (cracked) {
			return;
		}
		double rib = this.line(346, x / 44.0, z / 44.0, 0.05);
		for (int y = under; y <= shell; y++) {
			pen.set(x, y, z, rib < 0.35 ? y == shell ? PACKED : BLUE : rib < 0.6 ? PACKED : ICE);
		}
		if (patch > 0.55) {
			pen.set(x, shell, z, SNOW);
		} else if (patch > 0.48 && rib >= 0.35 && !this.ruins().on(x, z)) {
			pen.set(x, shell, z, PACKED);
			pen.set(x, shell + 1, z, LAYER);
		}
	}

	@Override
	void over(Pen pen, int x, int z, int top, double patch) {
		double roll = this.at(18, x, z);
		boolean bare = this.ruins().on(x, z);
		if (this.wet()) {
			for (int y = top + 1; y <= SEA; y++) {
				pen.set(x, y, z, WATER);
			}
		}
		switch (this.kind) {
			case SLIME -> {
				if (top > SEA && patch >= 0.52 && roll < 0.3 && !bare) {
					pen.set(x, top + 1, z, roll < 0.1 ? CARPET : roll < 0.12 ? FIREFLIES : FERN);
				}
			}
			case HONEY -> {
				double[] cell = cell(x, z);
				if (cell[2] >= WALL && this.full((int) cell[0], (int) cell[1]) == 1 && roll < 0.55 && !bare) {
					// (one kind of flower to each cell)
					pen.set(x, top + 1, z, roll < 0.25 ? FLOWERS[(int) (FLOWERS.length * this.at(334, (int) cell[0], (int) cell[1]))] : SHORT);
				} else if (cell[2] < WALL && roll < 0.05) {
					// (and run over the edge)
					pen.set(x, top, z, HONEY);
				}
			}
			case BLOSSOM -> {
				if (top < SEA) {
					if (roll < 0.05) {
						pen.set(x, SEA + 1, z, LILY);
					}
				} else if (top > SEA && roll < 0.62 && !bare) {
					pen.set(x, top + 1, z, patch < 0.55 ? roll < 0.4 ? PETALS : FEW : roll < 0.12 ? FEW : SHORT);
				}
			}
			case SHARD -> {
				if (patch < 0.3 && roll < 0.12 && !bare) {
					pen.set(x, top + 1, z, roll < 0.05 ? CLUSTER : BUDS);
				}
			}
			case CORAL -> {
				if (top < SEA - 1) {
					boolean sandy = top >= SEA - 3 || patch < 0.36;
					int which = this.reef(x, z);
					if (sandy ? roll < 0.35 : roll < 0.5) {
						pen.set(x, top + 1, z, sandy ? roll < 0.02 ? PICKLE : SEAGRASS : roll < 0.04 ? PICKLE : roll < 0.28 ? TWIGS[(which + (int) (2 * this.at(19, x, z))) % 5] : FANS[which]);
					}
				} else if (top > SEA && roll < 0.05 && !bare) {
					pen.set(x, top + 1, z, DRY);
				}
			}
			case LIVING -> {
				if (roll < 0.4 && !bare && this.fold(x, z) > 0.2) {
					pen.set(x, top + 1, z, roll < 0.16 ? CARPET : roll < 0.26 ? FEW : roll < 0.29 ? BUSH : roll < 0.3 ? FIREFLIES : FERN);
				}
			}
			case GROVE -> {
				if (top > SEA && roll < 0.5 && !bare) {
					pen.set(x, top + 1, z, roll < 0.24 ? FERN : roll < 0.3 ? CARPET : roll < 0.315 ? FIREFLIES : roll < 0.33 ? BROWN_SHROOM : SHORT);
				}
			}
			default -> {
			}
		}
	}

	// ---------------------------------------------------------------- what stands on it

	@Override
	void stands(Pen pen) {
		switch (this.kind) {
			case GIANT -> {
				BlockState[] of = ISLE[this.look % ISLE.length];
				this.each(pen, 60, 13, 5, 0.34, (x, top, z, cx, cz) -> {
					if (top > ISLES - 20 && this.ground(x + 2, z) > ISLES - 20 && this.ground(x - 2, z) > ISLES - 20) {
						this.tree(pen, x, top, z, of[5], of[6], 4 + (int) (5 * this.at(63, cx, cz)), 2.4 + 1.2 * this.at(64, cx, cz), 0.6);
						pen.set(x, top, z, of[1]);
					}
				});
				// (spires on the floor, of whatever has come down)
				this.each(pen, 70, 40, 9, 0.5, (x, top, z, cx, cz) -> this.spike(pen, x, this.floor(x, z), z, 12.0 + 40.0 * Math.pow(this.at(73, cx, cz), 2.0), of[4], SMOOTH_BASALT));
			}
			case SLIME -> {
				this.each(pen, 60, 46, 13, 0.55, (x, top, z, cx, cz) -> this.dome(pen, x, top, z, 5.0 + 8.0 * this.at(63, cx, cz)));
				this.each(pen, 70, 58, 6, 0.4, (x, top, z, cx, cz) -> this.wobble(pen, x, top, z, 3 + (int) (4 * this.at(73, cx, cz))));
			}
			case HONEY -> this.each(pen, 60, 60, 6, 0.4, (x, top, z, cx, cz) -> {
				double[] cell = cell(x, z);
				if (cell[2] > 3.0 && this.full((int) cell[0], (int) cell[1]) == 1) {
					this.tree(pen, x, top, z, Pen.block("oak_log"), AZALEA, 5 + (int) (4 * this.at(63, cx, cz)), 3.8, 0.6);
				}
			});
			case BLOSSOM -> {
				BlockState[] wood = {CHERRY_LOG, CHERRY_LEAF};
				this.each(pen, 60, 12, 6, 0.5, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.tree(pen, x, top, z, CHERRY_LOG, CHERRY_LEAF, 5 + (int) (4 * this.at(63, cx, cz)), 3.3 + 1.5 * this.at(64, cx, cz), 0.5);
					}
				});
				this.each(pen, 70, 52, 13, 0.6, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.giant(pen, x, top, z, 16 + (int) (12 * this.at(73, cx, cz)), wood, cx, cz);
					}
				});
			}
			case SHARD -> {
				this.each(pen, 60, 38, 16, 0.6, (x, top, z, cx, cz) -> {
					double big = this.at(63, cx, cz);
					this.spike(pen, x, top, z, 9.0 + 52.0 * big * big * big, AMETHYST, big > 0.6 ? VIOLET : AMETHYST);
				});
				this.each(pen, 70, 90, 8, 0.4, (x, top, z, cx, cz) -> this.spike(pen, x, top, z, 7.0 + 9.0 * this.at(73, cx, cz), CRYING, OBSIDIAN));
			}
			case CORAL -> {
				this.each(pen, 60, 15, 7, 0.5, (x, top, z, cx, cz) -> {
					if (top < SEA - 7) {
						this.coral(pen, x, top, z, Math.min(SEA - 2 - top, 6 + (int) (10 * this.at(63, cx, cz))), cx, cz);
					}
				});
				this.each(pen, 70, 9, 6, 0.4, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.palm(pen, x, top, z, 5 + (int) (4 * this.at(73, cx, cz)), this.at(74, cx, cz) * 6.28);
					}
				});
			}
			case GROVE -> {
				this.each(pen, 60, 17, 6, 0.5, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.tree(pen, x, top, z, DARK_OAK, this.at(65, cx, cz) < 0.5 ? DARK_LEAF : OAK_LEAF, 6 + (int) (7 * this.at(63, cx, cz)), 3.0 + 1.5 * this.at(64, cx, cz), 0.6);
					}
				});
				this.each(pen, 70, 76, 32, 0.85, (x, top, z, cx, cz) -> {
					if (top > SEA) {
						this.pillar(pen, x, top, z, 78 + (int) (62 * this.at(73, cx, cz)), cx, cz);
					}
				});
			}
			case LIVING -> {
				this.each(pen, 60, 23, 6, 0.4, (x, top, z, cx, cz) -> {
					if (this.fold(x, z) > 0.45) {
						int tall = 5 + (int) (6 * this.at(63, cx, cz));
						this.tree(pen, x, top, z, PALE_WOOD, this.at(65, cx, cz) < 0.5 ? AZALEA : CHERRY_LEAF, tall, 2.6 + 1.4 * this.at(64, cx, cz), 0.8);
					}
				});
				// (what it feels with: a stalk up out of a crease, and a light at the end)
				this.each(pen, 80, 31, 2, 0.6, (x, top, z, cx, cz) -> {
					if (this.fold(x, z) < 0.3) {
						int tall = 6 + (int) (12 * this.at(83, cx, cz));
						for (int y = 1; y <= tall; y++) {
							pen.set(x, top + y, z, y == tall ? PEARL : PINK);
						}
						for (int i = 0; i < 4; i++) {
							pen.set(x + (i == 0 ? 1 : i == 1 ? -1 : 0), top + tall - 1, z + (i == 2 ? 1 : i == 3 ? -1 : 0), PINK);
						}
					}
				});
				this.each(pen, 70, 140, 20, 0.7, (x, top, z, cx, cz) -> this.eye(pen, x, top, z, this.at(73, cx, cz) * Math.PI, this.at(74, cx, cz)));
			}
			case GLASS -> this.each(pen, 60, 44, 7, 0.35, (x, top, z, cx, cz) -> {
				if (top > SHELL) {
					this.spike(pen, x, top, z, 5.0 + 24.0 * Math.pow(this.at(63, cx, cz), 2.0), BLUE, PACKED);
				}
			});
			default -> {
			}
		}
	}

	/** One of its eyes, looking up, with a lid of moss each side, turned {@code turn}. */
	private void eye(Pen pen, int px, int top, int pz, double turn, double hue) {
		double c = Math.cos(turn), s = Math.sin(turn);
		BlockState iris = hue < 0.34 ? Pen.block("warped_wart_block") : hue < 0.67 ? Pen.block("honeycomb_block") : Pen.block("amethyst_block");
		for (int dx = -19; dx <= 19; dx++) {
			for (int dz = -19; dz <= 19; dz++) {
				double u = dx * c + dz * s, v = dz * c - dx * s, r = Math.hypot(u, v), open = Math.abs(v) / (9.0 * Math.max(0.0, 1.0 - u * u / 256.0) + 0.01);
				int x = px + dx, z = pz + dz;
				if (Math.abs(u) > 16.0 || open > 1.7) {
					continue;
				}
				boolean in = open <= 1.0;
				int high = top + (int) Math.round(in ? 4.0 * Math.sqrt(Math.max(0.0, 1.0 - r * r / 290.0)) : 6.0 - 7.0 * (open - 1.0));
				for (int y = high - 9; y <= high; y++) {
					pen.set(x, y, z, in ? y < high - 1 ? QUARTZ : r < 2.6 ? OBSIDIAN : r < 6.6 ? iris : QUARTZ : y == high ? MOSS : PINK);
				}
				for (int y = high + 1; y < top + 24; y++) {
					pen.set(x, y, z, Pen.AIR);
				}
			}
		}
	}

	/** A dome of slime with green glass in it, hollow, and a light afloat in the middle. */
	private void dome(Pen pen, int px, int top, int pz, double round) {
		int reach = (int) Math.ceil(round), middle = top + (int) (round * 0.35);
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dy = -reach; dy <= reach; dy++) {
					double r = Math.sqrt(dx * dx + dz * dz + dy * dy);
					if (r <= round && (dy >= 0 || middle + dy > top - 3)) {
						pen.set(px + dx, middle + dy, pz + dz, r < round * 0.22 ? VERDANT : r > round - 1.6 ? this.at(360, px + dx, dy, pz + dz) < 0.35 ? JELLY : SLIME : Pen.AIR);
					}
				}
			}
		}
	}

	/** Balls of slime one on another, each smaller than the last and none quite over it. */
	private void wobble(Pen pen, int px, int top, int pz, int many) {
		double y = top, round = 4.6;
		for (int i = 0; i < many; i++) {
			y += round * 0.75;
			double mx = px + 1.6 * (this.at(361, px + i, pz) - 0.5) * i, mz = pz + 1.6 * (this.at(362, px + i, pz) - 0.5) * i;
			for (int dx = -5; dx <= 5; dx++) {
				for (int dz = -5; dz <= 5; dz++) {
					for (int dy = -5; dy <= 5; dy++) {
						double r = Math.sqrt(dx * dx + dz * dz + dy * dy * 1.3);
						if (r <= round) {
							pen.set((int) Math.round(mx) + dx, (int) Math.round(y) + dy, (int) Math.round(mz) + dz, r < 1.1 ? VERDANT : SLIME);
						}
					}
				}
			}
			y += round * 0.75;
			round *= 0.78;
		}
	}

	/** Coral grown up into a tree, a table or a horn, all of it under water. */
	private void coral(Pen pen, int px, int top, int pz, int tall, int cx, int cz) {
		BlockState of = REEF[(int) (5 * this.at(66, cx, cz) * 0.999)];
		double shape = this.at(67, cx, cz);
		for (int y = 1; y <= tall; y++) {
			pen.set(px, top + y, pz, of);
		}
		if (shape < 0.4) {
			// a table
			double round = 2.5 + tall * 0.25;
			int reach = (int) Math.ceil(round);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					if (Math.hypot(dx, dz) < round - this.at(68, px + dx, pz + dz)) {
						pen.set(px + dx, top + tall, pz + dz, of);
					}
				}
			}
			return;
		}
		for (int i = 0; i < 5; i++) {
			double turn = 6.28 * (i / 5.0 + 0.2 * this.at(69 + i, cx, cz));
			int from = (int) (tall * (0.3 + 0.12 * i)), far = 2 + (int) (3 * this.at(74 + i, cx, cz));
			for (int s = 1; s <= far; s++) {
				int bx = px + (int) Math.round(Math.cos(turn) * s), bz = pz + (int) Math.round(Math.sin(turn) * s), by = top + from + (shape < 0.7 ? s : s / 2);
				if (by < SEA - 1) {
					pen.set(bx, by, bz, of);
				}
			}
		}
	}

	/** One of the trees that hold up the sky: hollow at the foot with a way in, great boughs with a wood of leaves on each, and shelves of fungus. */
	private void pillar(Pen pen, int x, int top, int z, int tall, int cx, int cz) {
		double thick = 5.0 + 3.6 * this.at(75, cx, cz), door = 6.28 * this.at(76, cx, cz);
		for (int dx = -17; dx <= 17; dx++) {
			for (int dz = -17; dz <= 17; dz++) {
				if (!pen.near(x + dx, z + dz, 0)) {
					continue;
				}
				double r = Math.hypot(dx, dz), way = Math.atan2(dz, dx), root = 1.0 + 0.9 * Math.pow(Math.abs(Math.cos(way * 3.5 + door)), 5.0);
				int foot = this.ground(x + dx, z + dz);
				for (int y = foot - 1 - top; y <= tall; y++) {
					double flare = y < 16 ? 1.0 + (root - 0.6) * Math.pow(1.0 - Math.max(0, y) / 16.0, 2.0) : 1.0, wide = thick * flare * (1.0 - 0.45 * Math.max(0, y) / tall) + 0.7 * this.soft(363, way * 3.0 + 20.0, y / 9.0);
					if (r > wide) {
						continue;
					}
					boolean room = y > 0 && y < 9 && r < thick * 0.72 - Math.max(0, y - 6) * 0.8, in = y > 0 && y < 4 && Math.cos(way - door) * r > 0.0 && Math.abs(Math.sin(way - door) * r) < 1.6;
					pen.set(x + dx, top + y, z + dz, room || in ? Pen.AIR : y == 9 && r < 1.2 ? SHROOM : y == 0 && r < thick * 0.72 ? PODZOL : DARK_WOOD);
				}
			}
		}
		for (int i = 0; i < 9; i++) {
			boolean crown = i == 8;
			double turn = 6.28 * (i * 0.382 + 0.1 * this.at(380 + i, cx, cz)), out = crown ? 0.0 : 13.0 + 7.0 * this.at(390 + i, cx, cz), up = crown ? tall : tall * (0.34 + 0.075 * i), round = crown ? 12.0 : 7.0 + 3.5 * this.at(400 + i, cx, cz);
			int hx = (int) Math.round(x + Math.cos(turn) * out), hz = (int) Math.round(z + Math.sin(turn) * out), hy = top + (int) up, reach = (int) Math.ceil(round) + 1;
			for (int s = 0; s <= out; s++) {
				double bough = 2.0 - s * 0.07;
				int bx = (int) Math.round(x + Math.cos(turn) * s), bz = (int) Math.round(z + Math.sin(turn) * s), by = hy - (int) ((out - s) * 0.4);
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						for (int dy = -2; dy <= 2; dy++) {
							if (dx * dx + dy * dy + dz * dz <= bough * bough) {
								pen.set(bx + dx, by + dy, bz + dz, DARK_WOOD);
							}
						}
					}
				}
			}
			if (!pen.near(hx, hz, reach)) {
				continue;
			}
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					for (int dy = -2; dy <= 5; dy++) {
						double off = Math.sqrt(dx * dx + dz * dz + dy * dy * (dy < 0 ? 9.0 : 3.6)) + (this.at(83, hx + dx, dy + i * 9, hz + dz) - 0.5) * 2.0;
						if (off <= round) {
							pen.grow(hx + dx, hy + dy, hz + dz, this.at(364, hx + dx, dy, hz + dz) < 0.006 ? PEARL : i % 3 == 1 ? OAK_LEAF : DARK_LEAF);
						}
					}
				}
			}
		}
		// (shelves of it, a stair of sorts, up the first of the trunk)
		for (int i = 0; i < 14; i++) {
			double turn = door + 0.9 + i * 0.75;
			this.cap(pen, (int) Math.round(x + Math.cos(turn) * (thick + 1.6)), top + 5 + i * 3, (int) Math.round(z + Math.sin(turn) * (thick + 1.6)), 2.6, 1, BROWN_CAP, 1000);
		}
	}

	// ---------------------------------------------------------------- somewhere to come down

	@Override
	boolean stands(int x, int z, int here) {
		return (this.kind != OuterKind.GIANT || here > ISLES - 20) && super.stands(x, z, here);
	}
}
