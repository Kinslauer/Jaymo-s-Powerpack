package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * What's left on the {@link OuterWorld}s of whoever was there before: one now and then ({@link #APART}), in the stone of the place, each with
 * a chest somebody left. Rings of standing stones, broken towers, sunken domes, halls of pillars, shafts, and the hulls of ships that came
 * down hard.
 */
final class OuterRuins {
	/** One to a square this wide (blocks), for this share of them, no nearer the square's edge than this. */
	private static final int APART = 250, EDGE = 40;
	private static final double CHANCE = 0.62;
	/** How far round its middle any of them reaches, and how far the ground is kept clear for it. */
	private static final int REACH = 18;
	private static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosPowers.id("chests/outer_ruin"));

	private enum Kind {
		RING(12), TOWER(8), DOME(11), HALL(16), SHAFT(8), HULL(18);

		final int round;

		Kind(int round) {
			this.round = round;
		}
	}

	/** One of them: what it is, its middle, and the ground there. */
	private record Ruin(Kind kind, int x, int y, int z, int cx, int cz) {
		/** Where its chest is. */
		BlockPos chest() {
			return switch (this.kind) {
				case RING -> new BlockPos(this.x, this.y + 2, this.z);
				case TOWER -> new BlockPos(this.x + 2, this.y + 1, this.z + 2);
				case DOME -> new BlockPos(this.x, this.y - 3, this.z);
				case HALL -> new BlockPos(this.x + 12, this.y + 2, this.z);
				case SHAFT -> new BlockPos(this.x, this.y - 15, this.z);
				case HULL -> new BlockPos(this.x + 6, this.y + 1, this.z);
			};
		}
	}

	private final OuterLand land;
	private final BlockState main, worn, lit;

	OuterRuins(OuterLand land) {
		this.land = land;
		String[] of = switch (land.kind) {
			case ICE -> new String[] {"polished_diorite", "calcite", "sea_lantern"};
			case DESERT -> land.world.look == 1 ? new String[] {"cut_red_sandstone", "red_sandstone", "chiseled_red_sandstone"} : new String[] {"cut_sandstone", "sandstone", "chiseled_sandstone"};
			case MESA -> new String[] {"bricks", "granite", "waxed_chiseled_copper"};
			case JUNGLE -> new String[] {"mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks"};
			case PRAIRIE -> new String[] {"polished_andesite", "cobblestone", "chiseled_tuff_bricks"};
			case MARSH -> new String[] {"mud_bricks", "packed_mud", "ochre_froglight"};
			case FUNGAL -> new String[] {"end_stone_bricks", "end_stone", "pearlescent_froglight"};
			case VOLCANIC -> new String[] {"polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "gilded_blackstone"};
			case GIANT -> new String[] {"deepslate_tiles", "cracked_deepslate_tiles", "waxed_copper_bulb"};
			case SLIME -> new String[] {"prismarine_bricks", "prismarine", "verdant_froglight"};
			case HONEY -> new String[] {"cut_sandstone", "honeycomb_block", "ochre_froglight"};
			case BLOSSOM -> new String[] {"mossy_stone_bricks", "stripped_cherry_wood", "pearlescent_froglight"};
			case SHARD -> new String[] {"quartz_bricks", "calcite", "crying_obsidian"};
			case CORAL -> new String[] {"dark_prismarine", "prismarine_bricks", "sea_lantern"};
			case GROVE -> new String[] {"stripped_dark_oak_wood", "mossy_cobblestone", "shroomlight"};
			case GLASS -> new String[] {"prismarine_bricks", "packed_ice", "sea_lantern"};
			case LIVING -> new String[] {"polished_tuff", "mossy_cobblestone", "pearlescent_froglight"};
		};
		this.main = Pen.block(of[0]);
		this.worn = Pen.block(of[1]);
		this.lit = Pen.block(of[2]);
	}

	/** The middle (x, z) of whatever is in the square ({@code cx}, {@code cz}), or null with nothing there. */
	private int @Nullable [] middle(int cx, int cz) {
		if (this.land.at(201, cx, cz) > CHANCE) {
			return null;
		}
		return new int[] {cx * APART + EDGE + (int) ((APART - EDGE * 2) * this.land.at(202, cx, cz)), cz * APART + EDGE + (int) ((APART - EDGE * 2) * this.land.at(203, cx, cz))};
	}

	private Kind kind(int cx, int cz) {
		return Kind.values()[(int) (Kind.values().length * this.land.at(204, cx, cz) * 0.9999)];
	}

	/** Whether one of them has ({@code x}, {@code z}): nothing else grows there. */
	boolean on(int x, int z) {
		if (this.land.towns() != null && this.land.towns().in(x, z)) {
			// (nor in a town)
			return true;
		}
		int cx = Math.floorDiv(x, APART), cz = Math.floorDiv(z, APART);
		int[] middle = middle(cx, cz);
		if (middle == null) {
			return false;
		}
		int round = kind(cx, cz).round;
		return Math.abs(x - middle[0]) <= round && Math.abs(z - middle[1]) <= round;
	}

	/** The one that the square ({@code cx}, {@code cz}) has, or null: none in the water or on a cliff. */
	private @Nullable Ruin ruin(int cx, int cz) {
		int[] middle = middle(cx, cz);
		if (middle == null) {
			return null;
		}
		if (this.land.towns() != null && this.land.towns().at(middle[0], middle[1]) != null) {
			return null;
		}
		int x = middle[0], z = middle[1], low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		Kind kind = kind(cx, cz);
		for (int[] by : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			int px = x + by[0] * kind.round * 2 / 3, pz = z + by[1] * kind.round * 2 / 3, at = this.land.ground(px, pz);
			if (this.land.top(px, pz) > at) {
				return null;
			}
			low = Math.min(low, at);
			high = Math.max(high, at);
		}
		return high - low > 9 ? null : new Ruin(kind, x, low + (high - low) / 3, z, cx, cz);
	}

	/** Every one that reaches into the chunk at ({@code x0}, {@code z0}). */
	private void each(int x0, int z0, java.util.function.Consumer<Ruin> then) {
		for (int cx = Math.floorDiv(x0 - REACH, APART); cx <= Math.floorDiv(x0 + 15 + REACH, APART); cx++) {
			for (int cz = Math.floorDiv(z0 - REACH, APART); cz <= Math.floorDiv(z0 + 15 + REACH, APART); cz++) {
				int[] middle = middle(cx, cz);
				if (middle != null && middle[0] + REACH >= x0 && middle[0] - REACH < x0 + 16 && middle[1] + REACH >= z0 && middle[1] - REACH < z0 + 16) {
					Ruin ruin = ruin(cx, cz);
					if (ruin != null) {
						then.accept(ruin);
					}
				}
			}
		}
	}

	/** Their stones that are in the chunk {@code pen} writes. */
	void lay(Pen pen) {
		each(pen.x0, pen.z0, ruin -> {
			for (int i = 0; i < 256; i++) {
				int x = pen.x0 + (i & 15), z = pen.z0 + (i >> 4), dx = x - ruin.x, dz = z - ruin.z;
				if (Math.abs(dx) <= REACH && Math.abs(dz) <= REACH) {
					switch (ruin.kind) {
						case RING -> ring(pen, ruin, x, z, dx, dz);
						case TOWER -> tower(pen, ruin, x, z, dx, dz);
						case DOME -> dome(pen, ruin, x, z, dx, dz);
						case HALL -> hall(pen, ruin, x, z, dx, dz);
						case SHAFT -> shaft(pen, ruin, x, z, dx, dz);
						case HULL -> hull(pen, ruin, x, z, dx, dz);
					}
				}
			}
		});
	}

	/** Their chests, once the chunk is one that things can be put in. */
	void chests(WorldGenLevel level, ChunkAccess chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		each(x0, z0, ruin -> {
			BlockPos at = ruin.chest();
			if (at.getX() >> 4 == x0 >> 4 && at.getZ() >> 4 == z0 >> 4) {
				level.setBlock(at, Blocks.CHEST.defaultBlockState(), 2);
				RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(level.getSeed() ^ at.asLong()), at, LOOT);
			}
		});
	}

	private BlockState stone(int x, int y, int z) {
		double roll = this.land.at(205, x, y, z);
		return roll < 0.3 ? this.worn : roll > 0.985 ? this.lit : this.main;
	}

	/** From the ground up to {@code y}: something for it to stand on. */
	private void under(Pen pen, int x, int y, int z) {
		for (int down = y; down > this.land.ground(x, z); down--) {
			pen.set(x, down, z, this.worn);
		}
	}

	private void ring(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		double off = Math.hypot(dx, dz);
		int ground = this.land.ground(x, z);
		if (off < 10.8 && this.land.at(206, x, z) < 0.55) {
			pen.set(x, ground, z, this.worn);
		}
		if (off < 2.3) {
			under(pen, x, ruin.y + 1, z);
			pen.set(x, ruin.y + 1, z, off < 0.5 ? this.lit : this.main);
			for (int y = ruin.y + 2; y < ruin.y + 5; y++) {
				pen.set(x, y, z, Pen.AIR);
			}
			return;
		}
		int stones = 9, near = (int) Math.round(Math.atan2(dz, dx) / (Math.PI * 2.0) * stones);
		double turn = near * Math.PI * 2.0 / stones, sx = Math.cos(turn) * 9.0, sz = Math.sin(turn) * 9.0;
		if (Math.max(Math.abs(dx - sx), Math.abs(dz - sz)) < 1.1) {
			int which = Math.floorMod(near, stones), tall = this.land.at(207, ruin.cx * 31 + which, ruin.cz) < 0.22 ? 1 : 4 + (int) (4 * this.land.at(208, ruin.cx * 31 + which, ruin.cz));
			for (int y = -1; y <= tall; y++) {
				pen.set(x, ground + y, z, stone(x, y, z));
			}
		}
	}

	private void tower(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		double off = Math.hypot(dx, dz);
		if (off > 6.4) {
			return;
		}
		under(pen, x, ruin.y, z);
		int tall = 9 + (int) (11 * this.land.at(207, ruin.cx, ruin.cz)), top = tall - (int) (7.0 * this.land.soft(209, Math.atan2(dz, dx) * 1.3 + 9.0, ruin.cx));
		pen.set(x, ruin.y, z, stone(x, 0, z));
		for (int y = 1; y <= tall; y++) {
			boolean wall = off > 4.6, door = dx > 3 && Math.abs(dz) <= 1 && y <= 3, slit = y % 6 == 4 && (dx == 0 || dz == 0);
			boolean story = y % 6 == 0 && off <= 4.6 && this.land.at(210, x, y, z) < 0.62 && Math.hypot(dx - 2, dz - 2) > 1.6;
			if (wall && !door && !slit && y <= top || story && y < top) {
				pen.set(x, ruin.y + y, z, stone(x, y, z));
			} else {
				pen.set(x, ruin.y + y, z, Pen.AIR);
			}
		}
	}

	private void dome(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		int middle = ruin.y - 4;
		for (int y = 0; y <= 10; y++) {
			double r = Math.sqrt(dx * dx + dz * dz + y * y * 1.1);
			if (r > 10.2) {
				continue;
			}
			// (broken open on one side, where you can get in)
			boolean broken = Math.hypot(dx - 6.5, y - 6.0) + Math.abs(dz) * 0.7 < 4.6 || this.land.solid(211, x / 3.0, y / 3.0, z / 3.0) > 0.8;
			if (y == 0) {
				pen.set(x, middle, z, stone(x, 0, z));
			} else if (r > 8.9 && !broken) {
				pen.set(x, middle + y, z, stone(x, y, z));
			} else {
				pen.set(x, middle + y, z, Pen.AIR);
			}
		}
	}

	private void hall(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		if (Math.abs(dx) > 15 || Math.abs(dz) > 7) {
			return;
		}
		under(pen, x, ruin.y, z);
		if (this.land.at(206, x, z) < 0.85) {
			pen.set(x, ruin.y, z, stone(x, 0, z));
		}
		for (int y = 1; y <= 9; y++) {
			pen.set(x, ruin.y + y, z, Pen.AIR);
		}
		boolean end = dx > 10 && Math.abs(dz) < 3;
		if (end) {
			pen.set(x, ruin.y + 1, z, this.main);
		}
		int bay = Math.floorDiv(dx + 15, 6), side = dz < 0 ? 0 : 1;
		boolean pillar = Math.floorMod(dx + 15, 6) < 2 && Math.abs(dz) >= 4 && Math.abs(dz) <= 5;
		int tall = this.land.at(207, ruin.cx * 13 + bay, ruin.cz * 2 + side) < 0.35 ? 2 + (int) (4 * this.land.at(208, ruin.cx * 13 + bay, ruin.cz * 2 + side)) : 8;
		if (pillar) {
			for (int y = 1; y <= tall; y++) {
				pen.set(x, ruin.y + y, z, y == 1 || y == 8 ? this.lit : stone(x, y, z));
			}
		} else if (Math.abs(dz) >= 4 && Math.abs(dz) <= 5 && this.land.at(212, ruin.cx * 13 + bay, ruin.cz * 2 + side) < 0.45) {
			pen.set(x, ruin.y + 9, z, stone(x, 9, z));
		}
	}

	private void shaft(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		int off = Math.max(Math.abs(dx), Math.abs(dz)), deep = 16;
		if (off > 7) {
			return;
		}
		int ground = this.land.ground(x, z);
		if (off == 5 || off == 4) {
			for (int y = ruin.y - deep; y <= Math.max(ground, ruin.y) + (off == 4 && (dx + dz & 1) == 0 ? 2 : 1); y++) {
				pen.set(x, y, z, stone(x, y, z));
			}
			return;
		}
		if (off < 4) {
			for (int y = ruin.y - deep; y <= Math.max(ground, ruin.y) + 3; y++) {
				pen.set(x, y, z, y == ruin.y - deep ? stone(x, y, z) : Pen.AIR);
			}
			if (off == 3) {
				// (a stair round the wall, some of it gone)
				int step = dz == -3 ? dx + 3 : dx == 3 ? 6 + dz + 3 : dz == 3 ? 12 + 3 - dx : 18 + 3 - dz;
				for (int turn = 0; turn * 24 + step <= deep + 24; turn++) {
					int down = turn * 24 + step;
					if (down < deep && this.land.at(213, ruin.cx * 40 + down, ruin.cz) < 0.88) {
						pen.set(x, ruin.y - down, z, this.main);
					}
				}
			}
		}
	}

	private static final BlockState PLATE = Pen.block("light_gray_concrete"), DARK = Pen.block("gray_concrete"), GLASS = Pen.block("black_stained_glass"), BARS = Pen.block("waxed_oxidized_cut_copper"),
		GLOW = Pen.block("sea_lantern");

	/** A ship's hull on its side in the ground, one end up, with a hole torn in it. */
	private void hull(Pen pen, Ruin ruin, int x, int z, int dx, int dz) {
		if (Math.abs(dz) > 6) {
			return;
		}
		double along = (dx + 17) / 34.0, round = 4.6 * Math.sqrt(Math.max(0.0, 1.0 - Math.pow(2.0 * along - 0.9, 4.0) * 0.8)), middle = 1.0 + dx * 0.22;
		if (dx < -17 || dx > 17 || round < 1.0) {
			return;
		}
		for (int y = -9; y <= 12; y++) {
			double r = Math.hypot(dz, y - middle);
			if (r > round + 0.5) {
				continue;
			}
			boolean torn = this.land.solid(214, x / 4.0, y / 4.0, z / 4.0) > 0.74 || Math.abs(dx + 3) < 3 && y > middle && dz > 0;
			if (r > round - 0.8) {
				if (!torn) {
					pen.set(x, ruin.y + y, z, dx > 11 && y > middle ? GLASS : dx % 6 == 0 ? BARS : this.land.at(215, x, y, z) < 0.25 ? DARK : PLATE);
				} else if (y > 0) {
					pen.set(x, ruin.y + y, z, Pen.AIR);
				}
			} else {
				boolean deck = y == (int) Math.floor(middle) - 2;
				pen.set(x, ruin.y + y, z, deck ? dx % 8 == 0 && dz == 0 ? GLOW : DARK : Pen.AIR);
			}
		}
	}
}
