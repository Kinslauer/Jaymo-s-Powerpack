package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One chunk of a falling world's broken city: its streets, and a tower, flats, a shop, houses, a park or a building site on it,
 * taller toward the middle, all of it fallen in here and there. Ported from the city builder of Incursions: Colliding Worlds
 * 1.6.2 by davit (Davitotty1), with their leave ({@code licenses/incursions/PERMISSION.md}); its people and signs are left out,
 * and its middle holds the world's heart ({@link Landing}).
 */
final class FallingCity {
	static final int LIVING = 0, DEAD = 1, STRIPPED = 2;
	/** How far gone a living world's city is, of a dead one's. */
	private static final float LIVING_RUIN = 0.4F;
	private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();
	private static final String[] PAINT = new String[]{"white", "light_gray", "cyan", "light_blue", "orange", "yellow", "brown", "red"};
	private final WorldGenLevel level;
	private final boolean ruined;
	private final boolean stripped;
	private boolean keepCamp;
	private final int x0;
	private final int z0;
	private final int floor;
	private final int dx;
	private final int dz;
	private final Random random;
	private final boolean west;
	private final MutableBlockPos pos = new MutableBlockPos();
	private static final String[] WORK = new String[]{
		"smoker[facing=north]",
		"cartography_table",
		"blast_furnace[facing=north]",
		"fletching_table",
		"lectern[facing=north]",
		"loom[facing=north]",
		"smithing_table",
		"stonecutter[facing=north]",
		"composter",
		"barrel[facing=up]"
	};

	/** {@code floor}: the height of its streets. {@code style}: {@link #LIVING}, {@link #DEAD} or {@link #STRIPPED}. */
	FallingCity(WorldGenLevel level, int cityX, int cityZ, long seed, int style, int chunkX, int chunkZ, int floor) {
		this.floor = floor;
		this.level = level;
		this.ruined = style == DEAD;
		this.stripped = style == STRIPPED;
		this.x0 = chunkX * 16;
		this.z0 = chunkZ * 16;
		this.dx = chunkX - cityX;
		this.dz = chunkZ - cityZ;
		this.random = new Random(seed + this.dx * 341873128712L + this.dz * 132897987541L);
		this.random.nextInt();
		this.west = this.random.nextBoolean();
	}

	void all() {
		this.streets();
		if (this.dx == 0 && this.dz == 0) {
			this.square();
		} else if (this.dx == 1 && this.dz == 0) {
			this.landing();
		} else if (this.stripped && this.dx == 0 && this.dz == -1) {
			this.camp();
		} else {
			double far = Math.hypot(this.dx, this.dz);
			int roll = this.random.nextInt(100);
			if (far < 1.6) {
				if (roll < 75) {
					this.tower(8 + this.random.nextInt(7));
				} else {
					this.tower(5 + this.random.nextInt(3));
				}
			} else if (far < 2.6) {
				if (roll < 30) {
					this.tower(5 + this.random.nextInt(5));
				} else if (roll < 62) {
					this.flats(3 + this.random.nextInt(3));
				} else if (roll < 82) {
					this.shop();
				} else if (roll < 92) {
					this.park();
				} else {
					this.site();
				}
			} else if (roll < 38) {
				this.flats(2 + this.random.nextInt(2));
			} else if (roll < 62) {
				this.shop();
			} else if (roll < 80) {
				this.houses();
			} else if (roll < 94) {
				this.park();
			} else {
				this.site();
			}
		}
	}

	/** The block written as in a command, air if there's none. */
	private static BlockState state(String said) {
		return STATES.computeIfAbsent(said, s -> {
			try {
				return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, s, false).blockState();
			} catch (CommandSyntaxException e) {
				JaymosPowers.LOGGER.warn("There is no block {}", s);
				return Blocks.AIR.defaultBlockState();
			}
		});
	}

	private static long mix(int x, int y, int z) {
		long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L;
		h = (h ^ h >>> 13) * 1540483477L;
		return (h ^ h >>> 15) & 2147483647L;
	}

	private void raw(int x, int y, int z, BlockState state, String said) {
		this.pos.set(this.x0 + x, this.floor + y, this.z0 + z);
		if (!this.keepCamp && (this.ruined || this.stripped) && said.contains("leaves")) {
			return;
		}
		if (!this.keepCamp && this.stripped && y > 0 && (said.contains("glass") || said.contains("door") || said.contains("bed[")
			|| said.contains("lantern") || said.contains("carpet") || said.contains("torch") || said.contains("furnace")
			|| said.contains("smoker") || said.contains("barrel") || said.contains("table") || said.contains("bookshelf")
			|| said.contains("flower") || said.contains("water"))) {
			return;
		}
		if (!this.keepCamp && !said.equals("air")) {
			float gone = this.ruined ? 1.0F : this.stripped ? 0.72F : LIVING_RUIN;
			long roll = mix(this.pos.getX(), this.pos.getY(), this.pos.getZ()) % 1000L;
			boolean weak = said.contains("glass") || said.contains("door") || said.contains("bed[") || said.contains("lantern") || said.contains("carpet")
				|| said.contains("torch");
			if (y > 0 && roll < gone * (weak ? 800 : Math.min(620, 140 + y * 16)) || y > 0 && said.equals("water")) {
				return;
			}

			if (this.ruined && roll > 900L && !said.contains("[")) {
				state = state(y > 0 ? (roll > 965L ? "cobweb" : "blackstone") : (roll > 960L ? "magma_block" : "cracked_stone_bricks"));
			} else if (this.stripped && roll > 920L && !said.contains("[")) {
				state = state(y > 0 ? "cobweb" : "gravel");
			}
		}

		this.level.setBlock(this.pos, state, 18);
		if (said.contains("pane") || said.contains("fence") || said.contains("bars") || said.contains("wall") || said.equals("water")) {
			this.level.getChunk(this.pos).markPosForPostProcessing(this.pos);
		}
	}

	private void street(int x, int y, int z, String block) {
		this.raw(x, y, z, state(block), block);
	}

	private void set(int x, int y, int z, String block) {
		BlockState state = state(block);
		if (this.west) {
			this.raw(5 + z, y, 5 + x, state.rotate(Rotation.CLOCKWISE_90).mirror(Mirror.FRONT_BACK), block);
		} else {
			this.raw(5 + x, y, 5 + z, state, block);
		}
	}

	private void box(int xa, int ya, int za, int xb, int yb, int zb, String block) {
		for (int y = ya; y <= yb; y++) {
			for (int x = xa; x <= xb; x++) {
				for (int z = za; z <= zb; z++) {
					this.set(x, y, z, block);
				}
			}
		}
	}

	private void chest(int x, int y, int z, String facing) {
		this.set(x, y, z, "chest[facing=" + facing + "]");
		if (this.stripped) {
			// already picked clean by the raiders
			return;
		}
		if (this.level.getBlockEntity(this.pos) instanceof Container chest) {
			Item[] kinds = new Item[]{
				Items.BREAD,
				Items.EMERALD,
				Items.IRON_INGOT,
				Items.PAPER,
				Items.APPLE,
				Items.COPPER_INGOT,
				Items.REDSTONE,
				Items.GLASS_BOTTLE,
				Items.BOOK,
				Items.GOLD_NUGGET,
				Items.COOKED_BEEF
			};
			int i = 0;

			for (int n = this.ruined ? 3 : 3 + this.random.nextInt(4); i < n; i++) {
				chest.setItem(this.random.nextInt(27), new ItemStack(kinds[this.random.nextInt(kinds.length)], 1 + this.random.nextInt(5)));
			}
		}
	}

	private void streets() {
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				if (x >= 5 && z >= 5) {
					this.street(x, 0, z, "smooth_stone");
				} else {
					boolean alongZ = x < 5;
					boolean alongX = z < 5;
					boolean cross = alongX && alongZ;
					int across = alongZ ? x : z;
					int along = alongZ ? z : x;
					boolean pavement = !cross ? across == 0 || across == 4 : (x == 0 || x == 4) && (z == 0 || z == 4);
					boolean zebra = !cross && along == 5 && !pavement;
					boolean line = !cross && across == 2 && along % 4 < 2;
					this.street(x, 0, z, pavement ? "polished_andesite" : (!zebra && !line ? "gray_concrete" : "white_concrete"));
				}
			}
		}

		if (!this.stripped) {
			for (int[] at : new int[][]{{4, 9}, {9, 4}}) {
				this.street(at[0], 1, at[1], "polished_blackstone_wall");
				this.street(at[0], 2, at[1], "dark_oak_fence");
				this.street(at[0], 3, at[1], "dark_oak_fence");
				this.street(at[0], 4, at[1], "lantern");
			}

			if (this.random.nextInt(4) == 0) {
				this.car(this.random.nextBoolean());
			}
		}
	}

	private void car(boolean along) {
		String paint = PAINT[this.random.nextInt(PAINT.length)] + "_concrete";
		int at = 8 + this.random.nextInt(4);

		for (int i = 0; i < 4; i++) {
			for (int s = 1; s <= 2; s++) {
				String low = i == 0 ? "sea_lantern" : paint;
				String high = i != 1 && i != 2 ? null : "black_stained_glass";
				this.street(along ? s : at + i, 1, along ? at + i : s, low);
				if (high != null) {
					this.street(along ? s : at + i, 2, along ? at + i : s, high);
				}
			}
		}
	}

	/** The middle of it, bare round where the heart stands ({@link Landing#heart}). */
	private void square() {
		this.box(0, 0, 0, 10, 0, 10, "polished_diorite");

		for (int x = 0; x <= 10; x++) {
			for (int z = 0; z <= 10; z++) {
				double d = Math.hypot(x - 5, z - 5);
				if (d < 4.4) {
					this.set(x, 0, z, d > 3.4 ? "magma_block" : "blackstone");
				}
			}
		}
	}

	/** The raiders' salvage camp just off the square on a stripped world: tents, a fire, loot crates, and a lookout platform eyeing your world. */
	private void camp() {
		this.keepCamp = true;
		try {
			this.box(0, 0, 0, 10, 0, 10, "cobblestone");
			// central soul campfire with stone seating
			this.set(5, 1, 5, "soul_campfire[lit=true]");
			this.set(3, 1, 5, "spruce_stairs[facing=east]");
			this.set(7, 1, 5, "spruce_stairs[facing=west]");
			// west tent (dark wool awning over fence poles)
			for (int[] pole : new int[][]{{0, 0}, {3, 0}, {0, 3}, {3, 3}}) {
				this.set(pole[0], 1, pole[1], "spruce_fence");
				this.set(pole[0], 2, pole[1], "spruce_fence");
			}
			this.box(0, 3, 0, 3, 3, 3, "gray_wool");
			this.box(1, 4, 1, 2, 4, 2, "black_wool");
			// east tent
			for (int[] pole : new int[][]{{7, 0}, {10, 0}, {7, 3}, {10, 3}}) {
				this.set(pole[0], 1, pole[1], "spruce_fence");
				this.set(pole[0], 2, pole[1], "spruce_fence");
			}
			this.box(7, 3, 0, 10, 3, 3, "gray_wool");
			this.box(8, 4, 1, 9, 4, 2, "black_wool");
			// salvage piles and supply chests
			this.set(1, 1, 1, "iron_block");
			this.set(2, 1, 1, "barrel[facing=up]");
			this.salvageChest(8, 1, 1, "south", true);
			this.salvageChest(1, 1, 2, "south", false);
			// raised lookout scaffold on the south edge eyeing the world below
			for (int y = 1; y <= 5; y++) {
				this.set(3, y, 7, "spruce_fence");
				this.set(7, y, 7, "spruce_fence");
				this.set(3, y, 10, "spruce_fence");
				this.set(7, y, 10, "spruce_fence");
			}
			this.box(3, 6, 7, 7, 6, 10, "spruce_planks");
			for (int x = 3; x <= 7; x++) {
				this.set(x, 7, 10, "iron_bars");
			}
			this.set(5, 7, 9, "cartography_table");
			this.set(3, 7, 7, "lantern");
			this.set(7, 7, 7, "lantern");
		} finally {
			this.keepCamp = false;
		}
	}

	private void salvageChest(int x, int y, int z, String facing, boolean lookout) {
		this.set(x, y, z, "chest[facing=" + facing + "]");
		if (this.level.getBlockEntity(this.pos) instanceof Container chest) {
			if (lookout) {
				chest.setItem(0, new ItemStack(Items.SPYGLASS, 1));
				chest.setItem(1, new ItemStack(Items.MAP, 2));
			}
			Item[] loot = new Item[]{
				Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.EMERALD,
				Items.COAL, Items.REDSTONE, Items.DIAMOND, Items.IRON_PICKAXE
			};
			for (int i = 0; i < 6; i++) {
				Item pick = loot[this.random.nextInt(loot.length)];
				int count = pick == Items.IRON_PICKAXE || pick == Items.DIAMOND ? 1 : 2 + this.random.nextInt(7);
				chest.setItem(2 + this.random.nextInt(24), new ItemStack(pick, count));
			}
		}
	}

	private void landing() {
		for (int x = 0; x < 11; x++) {
			for (int z = 0; z < 11; z++) {
				double d = Math.hypot(x - 5, z - 5);
				boolean h = Math.abs(z - 5) <= 2 && Math.abs(x - 5) == 2 || z == 5 && Math.abs(x - 5) <= 2;
				this.set(x, 0, z, h ? "white_concrete" : (d > 4.4 && d < 5.4 ? "orange_concrete" : "gray_concrete"));
			}
		}

		for (int s = 0; s <= 10; s += 10) {
			for (int t = 0; t <= 10; t += 10) {
				this.set(s, 0, t, "sea_lantern");
			}
		}

		this.box(1, 1, 1, 1, 2, 1, "orange_concrete");
	}

	private void floors(int in, int many, String wall, String glass, int every, String ground) {
		int a = in;
		int b = 10 - in;

		for (int f = 0; f < many; f++) {
			int y = f * 4;
			this.box(a, y, a, b, y, b, f == 0 ? ground : wall);

			for (int h = 1; h < 4; h++) {
				for (int k = a; k <= b; k++) {
					boolean corner = k == a || k == b;
					boolean window = !corner && (every == 1 || k % every != 0) && (every == 1 || h > 1);
					String block = window ? glass : wall;
					this.set(k, y + h, a, block);
					this.set(k, y + h, b, block);
					this.set(a, y + h, k, block);
					this.set(b, y + h, k, block);
				}

				this.box(a + 1, y + h, a + 1, b - 1, y + h, b - 1, "air");
			}
		}

		this.box(a, many * 4, a, b, many * 4, b, wall);

		for (int f = 0; f < many; f++) {
			this.set(5, (f + 1) * 4, 5, "sea_lantern");
		}

		for (int y = 1; y <= many * 4; y++) {
			this.set(b - 1, y, b, wall);
			this.set(b - 1, y, b - 1, "ladder[facing=north]");
		}

		this.set(5, 1, a, "oak_door[facing=south,half=lower]");
		this.set(5, 2, a, "oak_door[facing=south,half=upper]");
		this.set(5, 3, a, wall);
	}

	private void parapet(int in, int y, String block) {
		for (int k = in; k <= 10 - in; k++) {
			this.set(k, y, in, block);
			this.set(k, y, 10 - in, block);
			this.set(in, y, k, block);
			this.set(10 - in, y, k, block);
		}
	}

	private void tower(int many) {
		String[] walls = new String[]{"white_concrete", "light_gray_concrete", "gray_concrete", "smooth_quartz", "polished_deepslate"};
		String[] panes = new String[]{"light_blue_stained_glass", "cyan_stained_glass", "blue_stained_glass", "gray_stained_glass", "glass"};
		String wall = walls[this.random.nextInt(walls.length)];
		String glass = panes[this.random.nextInt(panes.length)];
		int in = this.random.nextInt(3) == 0 ? 1 : 0;
		this.floors(in, many, wall, glass, this.random.nextInt(3) == 0 ? 3 : 1, "polished_andesite");

		for (int f = 0; f < many; f++) {
			int y = f * 4 + 1;
			if (f == 0) {
				this.box(3, y, 7, 7, y, 7, "smooth_quartz");
				this.set(8, y, 3, "potted_fern");
			} else if (this.random.nextInt(2) == 0) {
				for (int x = 3; x <= 7; x += 2) {
					this.set(x, y, 3, "dark_oak_stairs[facing=south]");
					this.set(x, y, 4, "birch_slab[type=top]");
				}

				if (this.random.nextInt(3) == 0) {
					this.set(2, y, 7, "lectern[facing=north]");
				}
			}
		}

		int top = many * 4 + 1;
		this.parapet(in, top, wall);
		switch (this.random.nextInt(3)) {
			case 0:
				this.box(5, top, 5, 5, top + 7, 5, "iron_bars");
				this.set(5, top + 8, 5, "redstone_block");
				break;
			case 1:
				for (int x = 3; x <= 7; x++) {
					for (int z = 3; z <= 6; z++) {
						this.set(x, top - 1, z, x != 3 && x != 7 && z != 5 ? "gray_concrete" : "white_concrete");
					}
				}
				break;
			default:
				this.box(2, top, 2, 6, top, 5, "moss_block");
				this.box(3, top + 1, 3, 4, top + 2, 4, "oak_leaves[persistent=true]");
		}
	}

	private void flats(int many) {
		String[] walls = new String[]{"bricks", "stone_bricks", "yellow_terracotta", "white_terracotta", "mud_bricks", "light_gray_terracotta"};
		this.floors(0, many, walls[this.random.nextInt(walls.length)], "glass_pane", 2, "oak_planks");

		for (int f = 0; f < many; f++) {
			int y = f * 4 + 1;
			String colour = PAINT[this.random.nextInt(PAINT.length)];
			this.set(2, y, 8, colour + "_bed[facing=south,part=foot]");
			this.set(2, y, 9, colour + "_bed[facing=south,part=head]");
			this.set(4, y, 8, colour + "_bed[facing=south,part=foot]");
			this.set(4, y, 9, colour + "_bed[facing=south,part=head]");
			this.box(2, y, 3, 4, y, 5, colour + "_carpet");
			this.set(8, y, 2, "crafting_table");
			this.set(8, y, 3, "furnace[facing=west]");
			if (this.random.nextInt(3) == 0) {
				this.chest(8, y, 5, "west");
			} else {
				this.set(8, y, 5, "bookshelf");
			}

		}

		this.parapet(0, many * 4 + 1, "iron_bars");
		this.box(2, many * 4 + 1, 2, 3, many * 4 + 2, 3, "barrel[facing=up]");
	}

	private void shop() {
		String[] walls = new String[]{"bricks", "oak_planks", "white_terracotta", "spruce_planks", "stone_bricks"};
		this.floors(0, 2, walls[this.random.nextInt(walls.length)], "glass_pane", 3, "polished_andesite");

		for (int x = 1; x <= 9; x++) {
			if (x < 4 || x > 6) {
				this.box(x, 1, 0, x, 2, 0, "glass");
			}
		}

		String colour = PAINT[1 + this.random.nextInt(PAINT.length - 1)];

		for (int x = 0; x <= 10; x++) {
			this.set(x, 3, -1, (x % 2 == 0 ? "white" : colour) + "_wool");
		}

		this.box(2, 1, 5, 7, 1, 5, "birch_planks");
		this.set(7, 1, 5, "air");
		this.set(3, 1, 7, WORK[this.random.nextInt(WORK.length)]);
		this.chest(5, 1, 8, "north");
		this.box(1, 1, 9, 1, 3, 9, "bookshelf");
		String bed = colour + "_bed[facing=south,part=";
		this.set(2, 5, 7, bed + "foot]");
		this.set(2, 5, 8, bed + "head]");
		this.parapet(0, 9, "stone_brick_slab[type=bottom]");
	}

	private void houses() {
		this.box(0, 0, 0, 10, 0, 10, this.ruined ? "coarse_dirt" : "grass_block");
		String[] walls = new String[]{"white_terracotta", "birch_planks", "bricks", "light_blue_terracotta"};

		for (int i = 0; i < 2; i++) {
			int x = i * 6;
			String wall = walls[this.random.nextInt(walls.length)];
			String colour = PAINT[this.random.nextInt(PAINT.length)];
			this.box(x, 0, 2, x + 4, 0, 8, "oak_planks");

			for (int y = 1; y <= 3; y++) {
				for (int k = 2; k <= 8; k++) {
					this.set(x, y, k, y == 2 && k % 2 == 1 ? "glass_pane" : wall);
					this.set(x + 4, y, k, y == 2 && k % 2 == 1 ? "glass_pane" : wall);
				}

				for (int k = 1; k <= 3; k++) {
					this.set(x + k, y, 2, wall);
					this.set(x + k, y, 8, y == 2 && k == 2 ? "glass_pane" : wall);
				}
			}

			for (int h = 0; h < 3; h++) {
				this.box(x + h, 4 + h, 1, x + h, 4 + h, 9, h == 2 ? "dark_oak_planks" : "dark_oak_stairs[facing=east]");
				if (h < 2) {
					this.box(x + 4 - h, 4 + h, 1, x + 4 - h, 4 + h, 9, "dark_oak_stairs[facing=west]");
				}

				for (int k = x + h + 1; h < 2 && k < x + 4 - h; k++) {
					this.set(k, 4 + h, 2, wall);
					this.set(k, 4 + h, 8, wall);
				}
			}

			this.set(x + 2, 1, 2, "oak_door[facing=south,half=lower]");
			this.set(x + 2, 2, 2, "oak_door[facing=south,half=upper]");
			this.box(x + 2, 0, 0, x + 2, 0, 1, "gravel");
			this.set(x + 1, 1, 6, colour + "_bed[facing=south,part=foot]");
			this.set(x + 1, 1, 7, colour + "_bed[facing=south,part=head]");
			this.set(x + 3, 1, 7, "crafting_table");
			this.set(x + 3, 3, 5, "lantern[hanging=false]");
			this.set(x + 3, 2, 5, wall);
			this.set(x + 3, 1, 5, "bookshelf");
		}

		this.set(5, 1, 4, this.ruined ? "dead_bush" : "poppy");
		this.set(5, 1, 6, this.ruined ? "dead_bush" : "cornflower");
	}

	private void park() {
		this.box(0, 0, 0, 10, 0, 10, this.ruined ? "coarse_dirt" : "grass_block");

		for (int k = 0; k <= 10; k++) {
			this.set(5, 0, k, "gravel");
			this.set(k, 0, 5, "gravel");
		}

		int[][] trees = new int[][]{{2, 2}, {8, 2}, {2, 8}};

		for (int[] at : trees) {
			int high = 4 + this.random.nextInt(2);
			this.box(at[0], 1, at[1], at[0], high, at[1], "oak_wood");

			for (int x = -2; x <= 2 && !this.ruined; x++) {
				for (int y = 0; y <= 2; y++) {
					for (int z = -2; z <= 2; z++) {
						if (Math.hypot(Math.hypot(x, z), y * 1.1) < 2.6
							&& at[0] + x >= 0
							&& at[0] + x <= 10
							&& at[1] + z >= 0
							&& at[1] + z <= 10
							&& (x != 0 || z != 0 || y > 0)) {
							this.set(at[0] + x, high + y, at[1] + z, "oak_leaves[persistent=true]");
						}
					}
				}
			}
		}

		this.box(7, 0, 7, 9, 0, 9, this.ruined ? "gravel" : "water");
		this.set(4, 1, 3, "oak_stairs[facing=west]");
		this.set(6, 1, 7, "oak_stairs[facing=west]");
		String[] flowers = new String[]{"poppy", "dandelion", "azure_bluet", "oxeye_daisy", "cornflower"};

		for (int i = 0; i < 6 && !this.ruined; i++) {
			int x = this.random.nextInt(4);
			int z = 6 + this.random.nextInt(4);
			if (x != 2 || z != 8) {
				this.set(x, 1, z, flowers[this.random.nextInt(flowers.length)]);
			}
		}

	}

	private void site() {
		this.box(0, 0, 0, 10, 0, 10, "coarse_dirt");
		int many = 2 + this.random.nextInt(2);

		for (int f = 0; f <= many; f++) {
			int y = f * 4;
			if (f > 0) {
				this.box(0, y, 2, 7, y, 10, "light_gray_concrete");
				this.set(6, y, 9, "air");
			}

			if (f < many) {
				for (int[] at : new int[][]{{0, 2}, {7, 2}, {0, 10}, {7, 10}}) {
					this.box(at[0], y + 1, at[1], at[0], y + 3, at[1], "light_gray_concrete");
				}
			}
		}

		for (int y = 1; y <= many * 4; y++) {
			this.set(6, y, 10, "light_gray_concrete");
			this.set(6, y, 9, "ladder[facing=north]");
		}

		int high = many * 4 + 9;
		this.box(9, 1, 1, 9, high, 1, "yellow_concrete");
		this.box(1, high + 1, 1, 10, high + 1, 1, "yellow_concrete");
		this.box(2, high - 4, 1, 2, high, 1, "iron_bars");
		this.set(2, high - 5, 1, "iron_block");
		this.set(10, high, 1, "stone");
	}
}
