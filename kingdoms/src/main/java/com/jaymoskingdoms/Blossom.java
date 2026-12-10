package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomBlocks;
import com.jaymoskingdoms.blossomland.BlossomFurnishings;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * (0.7.250) The Blossom land's way of building: the cherry groves are the pack's Japan, as the north is its Norse lands
 * and the south its sands ({@link Climate#CHERRY}, the Blossom tongue in {@link Languages}, guards in the ronin
 * harness in {@link Outfits}). Andy (2026-10-27): the cherry blossom village is "perfect for the unused japanese/samurai
 * armor we have. they can be the analogue for japan in the pack like we have for most other locations."
 * <p>
 * A settlement among the cherry trees builds its houses as minka here: a dark timber frame over a stone footing,
 * boards below and white plaster above, paper windows, tatami floors, futons, a low table, a paper lantern under a wide
 * hipped roof of dark tile that overhangs on every side, and often a veranda (engawa) along the front. Its other
 * buildings take the same dark tile and plaster ({@link Buildings.Kit}). A Blossom village ({@link BlossomVillages})
 * also has a torii at its gate and a shrine at its heart. Drawn like every design: front on the north side (z = 0),
 * y = 0 the floor laid in place of the ground.
 */
final class Blossom {
	/**
	 * The frame's dark timber and the bonsai (looked up by name), and the blossom folk's own blocks ({@link BlossomBlocks},
	 * {@link BlossomFurnishings}): shoji for the windows, tatami, a futon, red lacquer for the torii, paper and stone lanterns.
	 */
	private static final BlockState TIMBER = named("stripped_dark_oak_log", Blocks.STRIPPED_SPRUCE_LOG);
	private static final BlockState BEAM = named("dark_oak_log", Blocks.SPRUCE_LOG);
	private static final BlockState PAPER = BlossomBlocks.SHOJI.defaultBlockState();
	private static final BlockState TATAMI = BlossomBlocks.TATAMI.defaultBlockState();
	private static final BlockState FUTON = BlossomFurnishings.FUTON.defaultBlockState();
	private static final BlockState VERMILION = BlossomBlocks.RED_LACQUER.defaultBlockState();
	private static final BlockState BONSAI = named("potted_cherry_sapling", Blocks.FLOWER_POT);

	/** A Blossom village roofs in thatch until it is this tier ({@link WalledTowns#tier}: a walled town); from then on, in tile. */
	static final int TILE_TIER = 3;
	/** The paddy: how wide and deep, bund and all. */
	static final int PADDY_WIDTH = 9, PADDY_DEPTH = 7;

	private Blossom() {
	}

	/**
	 * A rice paddy ({@link #PADDY_WIDTH} x {@link #PADDY_DEPTH}): a bund of packed mud one block high round a bed of mud
	 * under standing water, Kitchen's rice planted in it. Null without Kitchen (the village has no paddy then).
	 */
	static @org.jspecify.annotations.Nullable Blueprint paddy() {
		Block rice = KitchenCompat.riceCrop();
		if (rice == null) {
			return null;
		}
		Block sticky = KitchenCompat.stickyRiceCrop();
		Buildings.Sketch s = new Buildings.Sketch("blossom_paddy", PADDY_WIDTH, PADDY_DEPTH, 3);
		for (int x = 0; x < PADDY_WIDTH; x++) {
			for (int z = 0; z < PADDY_DEPTH; z++) {
				boolean bund = x == 0 || x == PADDY_WIDTH - 1 || z == 0 || z == PADDY_DEPTH - 1;
				s.set(x, 0, z, (bund ? Blocks.PACKED_MUD : Blocks.MUD).defaultBlockState());
				// (the last two rows by the far bund: sticky rice, Wok & Bowl's, for the steamer and the rice cakes)
				Block crop = sticky != null && x >= PADDY_WIDTH - 3 ? sticky : rice;
				s.set(x, 1, z, bund ? Blocks.PACKED_MUD.defaultBlockState() : crop.defaultBlockState());
			}
		}
		return s.done();
	}

	/**
	 * A minka: 7 or 9 wide, 7 or 9 deep, inside a ring of overhanging roof (the blueprint is two wider and deeper). Two
	 * futons when it's 9 wide (sometimes when it's 7), an engawa along the front half the time when it's 9 deep.
	 */
	static Blueprint minka(Buildings.Kit k) {
		// Psithurism's blocks where it's in the pack
		BlockState paper = PsithurismCompat.paper(PAPER), tatami = PsithurismCompat.tatami(TATAMI);
		BlockState timber = PsithurismCompat.timber(TIMBER), beam = PsithurismCompat.beam(BEAM), deck = PsithurismCompat.deck(k.p.planks());
		int w = k.pickInt(7, 9, 7), d = k.pickInt(7, 9, 9);
		boolean engawa = d == 9 && k.chance(0.5);
		// the house's walls run x 1..w, z front..d; the roof covers 0..w+1, 0..d+1
		int front = engawa ? 3 : 1;
		Buildings.Sketch s = new Buildings.Sketch("house", w + 2, d + 2, 16);
		BlockState footing = k.p.wall();
		int mid = (w + 1) / 2, zm = (front + d) / 2;
		for (int x = 1; x <= w; x++) {
			for (int z = front; z <= d; z++) {
				boolean alongX = z == front || z == d;
				boolean edge = x == 1 || x == w || alongX;
				s.set(x, 0, z, edge ? footing : tatami);
				if (!edge) {
					continue;
				}
				// posts at the corners, framing the door (and the middle of the back), and halfway along each side
				boolean post = (x == 1 || x == w) && alongX || (alongX ? Math.abs(x - mid) == 1 : z == zm);
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, post ? timber : y == 1 ? k.p.planks() : k.infill);
				}
				// the top plate the rafters sit on
				s.set(x, 4, z, post ? timber : Buildings.Sketch.lying(beam, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
		s.door(mid, 1, front, Direction.NORTH, BlossomFurnishings.SLIDING_DOOR);
		// paper windows: either side of the door, either side of each side's middle post, the back
		for (int z : new int[] {front, d}) {
			s.set(mid - 2, 2, z, paper);
			s.set(mid + 2, 2, z, paper);
		}
		for (int x : new int[] {1, w}) {
			s.set(x, 2, zm - 1, paper);
			s.set(x, 2, zm + 1, paper);
		}
		// the engawa: a plank deck under the roof's front, two posts and a beam
		if (engawa) {
			for (int x = 1; x <= w; x++) {
				for (int z = 1; z < front; z++) {
					s.set(x, 0, z, deck);
				}
				s.set(x, 4, 1, Buildings.Sketch.lying(beam, Direction.Axis.X));
			}
			for (int y = 1; y <= 3; y++) {
				s.set(1, y, 1, timber);
				s.set(w, y, 1, timber);
			}
		}
		// the roof: hipped, dark tile, overhanging all round
		s.hip(0, w + 1, 0, d + 1, 4, k.roofStairs, k.roofSlab);
		if (engawa) {
			// the front wall stands back under the roof: plaster up to it
			for (int x = 2; x < w; x++) {
				int roof = 4 + Math.min(Math.min(x, w + 1 - x), front);
				for (int y = 5; y < roof; y++) {
					s.set(x, y, front, k.infill);
				}
			}
		}
		int ridge = 4 + (Math.min(w, d) + 1) / 2;
		// inside: futons at the back, the hearth in the middle of the tatami (a low table in a small house), a bonsai,
		// a tansu against the wall, a paper lantern under the ridge
		s.bed(2, 1, d - 2, Direction.SOUTH, FUTON);
		if (w >= 9 || k.chance(0.5)) {
			s.bed(w - 1, 1, d - 2, Direction.SOUTH, FUTON);
		}
		boolean hearth = w >= 9 || d >= 9;
		s.set(mid, 1, zm, hearth ? BlossomFurnishings.HEARTH.defaultBlockState()
			: Buildings.Sketch.facing(k.p.trapdoor().getBlock(), Direction.NORTH));
		s.set(2, 1, front + 1, BONSAI);
		s.set(w - 1, 1, front + 1, BlossomFurnishings.TANSU.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST));
		if (hearth) {
			// (Wok & Bowl) the wok on the hearth, a steamer kept on the tansu for when it's wanted
			wokKit(s, mid, 2, zm, w - 1, 2, front + 1, 1);
		}
		s.set(mid, ridge - 1, (d + 1) / 2, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		// a lantern by the door, hung from the eaves
		if (k.chance(0.6)) {
			s.set(mid + 1, 3, 0, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		}
		return s.done();
	}

	/**
	 * A torii (7 x 1): two vermilion pillars, the tie beam through them, and the black lintel on top, its ends turned up.
	 * Stands over a village's road where it comes in.
	 */
	static Blueprint torii() {
		Buildings.Sketch s = new Buildings.Sketch("blossom_torii", 7, 1, 8);
		for (int y = 1; y <= 4; y++) {
			s.set(1, y, 0, VERMILION);
			s.set(5, y, 0, VERMILION);
		}
		for (int x = 0; x <= 6; x++) {
			s.set(x, 3, 0, VERMILION);
		}
		BlockState lintel = Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState();
		BlockState stairs = Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState();
		for (int x = 1; x <= 5; x++) {
			s.set(x, 5, 0, lintel);
		}
		s.set(0, 5, 0, Buildings.Sketch.stair(stairs, Direction.WEST));
		s.set(6, 5, 0, Buildings.Sketch.stair(stairs, Direction.EAST));
		// the plaque between the beams
		s.set(3, 4, 0, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		return s.done();
	}

	/**
	 * A shrine (7 x 7): a stone platform up two steps, a hall on vermilion posts with a plank back wall, an offering box
	 * at its open front, a hipped roof of dark tile, and a stone lantern either side of the steps.
	 */
	static Blueprint shrine() {
		Buildings.Sketch s = new Buildings.Sketch("blossom_shrine", 7, 7, 12);
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, stone);
				if (z >= 1) {
					s.set(x, 1, z, z == 1 ? Buildings.Sketch.stair(Blocks.STONE_BRICK_STAIRS.defaultBlockState(), Direction.SOUTH) : stone);
				}
			}
		}
		// the hall, x 1..5, z 2..6, its floor one up
		for (int x = 1; x <= 5; x++) {
			for (int z = 2; z <= 6; z++) {
				boolean corner = (x == 1 || x == 5) && (z == 2 || z == 6);
				if (corner) {
					for (int y = 2; y <= 4; y++) {
						s.set(x, y, z, VERMILION);
					}
				} else if (z == 6 || x == 1 || x == 5) {
					for (int y = 2; y <= 4; y++) {
						s.set(x, y, z, z == 6 || y == 4 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : PAPER);
					}
				}
			}
		}
		for (int x = 1; x <= 5; x++) {
			for (int z = 2; z <= 6; z++) {
				if (x == 1 || x == 5 || z == 2 || z == 6) {
					s.set(x, 5, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
				}
			}
		}
		for (int x = 2; x <= 4; x++) {
			s.set(x, 4, 2, Buildings.Sketch.lying(BEAM, Direction.Axis.X));
			s.set(x, 6, 2, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		}
		s.set(3, 2, 3, Blocks.BARREL.defaultBlockState());
		s.set(3, 2, 5, Healing.SHRINE.defaultBlockState());
		s.hip(0, 6, 0, 6, 5, Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState(), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState());
		s.set(3, 6, 4, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		// the stone lanterns
		for (int x : new int[] {0, 6}) {
			s.set(x, 1, 0, Blocks.STONE_BRICK_WALL.defaultBlockState());
			s.set(x, 2, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		}
		return s.done();
	}

	/**
	 * Walls round x0..x1, z0..z1 from y0 to y1 with posts at the corners only: boards on the first row, shoji on the
	 * second, plaster above, and the top plate over them.
	 */
	private static void frame(Buildings.Sketch s, Buildings.Kit k, int x0, int x1, int z0, int z1, int y0, int y1, BlockState post) {
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				if (x != x0 && x != x1 && z != z0 && z != z1) {
					continue;
				}
				boolean alongX = z == z0 || z == z1, corner = (x == x0 || x == x1) && alongX;
				for (int y = y0; y <= y1; y++) {
					s.set(x, y, z, corner ? post : y == y0 ? k.p.planks() : y == y0 + 1 ? PAPER : k.infill);
				}
				s.set(x, y1 + 1, z, corner ? post : Buildings.Sketch.lying(BEAM, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
	}

	/**
	 * The tea house (13 x 11, the Blossom land's tavern): a long minka with tables on the tatami, the hearth in the
	 * middle, and along the back the counter's stores and the brewer's corner (a cauldron, a brewing stand on a cask).
	 */
	static Blueprint teaHouse(Buildings.Kit k) {
		int w = 11, d = 9, mid = (w + 1) / 2;
		Buildings.Sketch s = new Buildings.Sketch("tavern", w + 2, d + 2, 14);
		for (int x = 1; x <= w; x++) {
			for (int z = 1; z <= d; z++) {
				s.set(x, 0, z, x == 1 || x == w || z == 1 || z == d ? k.p.wall() : TATAMI);
			}
		}
		storey(s, k, 1, w, 1, d, 1, 3, 0);
		s.door(mid, 1, 1, Direction.NORTH, BlossomFurnishings.SLIDING_DOOR);
		s.hip(0, w + 1, 0, d + 1, 4, k.roofStairs, k.roofSlab);
		DyeColor[] colours = {DyeColor.RED, DyeColor.ORANGE, DyeColor.PURPLE, DyeColor.CYAN};
		int c = 0;
		for (int x : new int[] {3, w - 2}) {
			for (int z : new int[] {3, 6}) {
				Buildings.table(s, k, x, 1, z, false);
				// (Wok & Bowl) floor cushions round the table, on the tatami where the stools would be
				BlockState cushion = KitchenCompat.cushion(colours[c++ % colours.length]);
				if (cushion != null) {
					s.set(x, 1, z - 1, cushion);
					s.set(x, 1, z + 1, cushion);
				}
			}
		}
		s.set(mid, 1, 5, BlossomFurnishings.HEARTH.defaultBlockState());
		// (Wok & Bowl) the wok on the hearth, the steamer two baskets high on the back counter
		wokKit(s, mid, 2, 5, mid, 2, d - 1, 2);
		for (int x = 3; x <= w - 4; x++) {
			s.set(x, 1, d - 1, BlossomFurnishings.TANSU.defaultBlockState().setValue(BarrelBlock.FACING, Direction.NORTH));
		}
		s.set(w - 2, 1, d - 1, Blocks.BARREL.defaultBlockState());
		s.set(w - 2, 2, d - 1, Blocks.BREWING_STAND.defaultBlockState());
		s.set(w - 1, 1, d - 1, Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));
		s.set(2, 1, d - 1, BONSAI);
		int ridge = 4 + (d + 1) / 2;
		s.set(mid, ridge - 1, (d + 1) / 2, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		s.set(mid + 1, 3, 0, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	/**
	 * (Wok & Bowl) Kitchen's wok at {@code (wx, wy, wz)} (on a hearth) and its bamboo steamer {@code baskets} high at
	 * {@code (sx, sy, sz)} (kept on a counter): nothing without Kitchen.
	 */
	private static void wokKit(Buildings.Sketch s, int wx, int wy, int wz, int sx, int sy, int sz, int baskets) {
		BlockState wok = KitchenCompat.wok(), steamer = KitchenCompat.steamer(baskets);
		if (wok != null) {
			s.set(wx, wy, wz, wok);
		}
		if (steamer != null) {
			s.set(sx, sy, sz, steamer);
		}
	}

	/**
	 * (Wok & Bowl) A noodle stall (5 x 5): the market stall's posts and awning over a raised counter, and behind it a
	 * sunken hearth with the wok on it and the steamer stacked beside, a cask of stores and bowls; a cook keeps it as an
	 * eatery ({@link Meals#eateries}) and sells hot bowls there. Without Kitchen, a plain market stall.
	 */
	static Blueprint noodleStall(Buildings.Kit k) {
		BlockState wok = KitchenCompat.wok(), steamer = KitchenCompat.steamer(2);
		if (wok == null || steamer == null) {
			return Buildings.stall(k);
		}
		Buildings.Sketch s = new Buildings.Sketch(NOODLE_STALL, 5, 5, 4);
		BlockState post = k.stripped;
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				s.set(x, 0, z, k.road);
				// the awning: the village's colour, its edge in the accent
				s.set(x, 3, z, x == 0 || x == 4 || z == 0 || z == 4 ? k.accentWool : k.wool);
				if ((x == 0 || x == 4) && (z == 0 || z == 4)) {
					s.set(x, 1, z, post);
					s.set(x, 2, z, post);
				}
			}
		}
		for (int x = 1; x <= 3; x++) {
			s.set(x, 1, 1, Buildings.Sketch.top(k.p.woodSlab()));
		}
		s.set(2, 1, 3, BlossomFurnishings.HEARTH.defaultBlockState());
		s.set(2, 2, 3, wok);
		s.set(1, 1, 3, Blocks.BARREL.defaultBlockState());
		s.set(1, 2, 3, steamer);
		s.set(3, 1, 3, BlossomFurnishings.TANSU.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST));
		s.set(2, 2, 0, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	/** The noodle stall's entry among a village's buildings. */
	static final String NOODLE_STALL = "noodle_stall";

	/**
	 * The dojo (9 x 9, the Blossom land's training hall; the school master stands at its middle): a bare tatami floor
	 * inside shoji walls, training posts and racks at the back, under a hipped roof.
	 */
	static Blueprint dojo(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("training_hall", 9, 9, 12);
		for (int x = 1; x <= 7; x++) {
			for (int z = 1; z <= 7; z++) {
				s.set(x, 0, z, x == 1 || x == 7 || z == 1 || z == 7 ? k.p.wall() : TATAMI);
			}
		}
		frame(s, k, 1, 7, 1, 7, 1, 3, TIMBER);
		s.door(4, 1, 1, Direction.NORTH, BlossomFurnishings.SLIDING_DOOR);
		s.hip(0, 8, 0, 8, 4, k.roofStairs, k.roofSlab);
		BlockState post = JobHalls.trainingPost();
		s.set(2, 1, 6, post);
		s.set(6, 1, 6, post);
		BlockState rack = Displays.rack(Direction.NORTH);
		if (rack != null) {
			s.set(3, 2, 6, rack);
			s.set(5, 2, 6, rack);
		}
		s.set(4, 7, 4, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	/**
	 * The koi pond (9 x 7): a garden pool a block deep inside a rim of mossy stone, lily pads on it, a stone lantern at one
	 * corner and at one end a timber arbour hung with wisteria. Koi find their own way into it
	 * ({@link com.jaymoskingdoms.blossomland.Koi}).
	 */
	static Blueprint koiPond(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("koi_pond", 9, 7, 6);
		BlockState rim = Blocks.MOSSY_COBBLESTONE.defaultBlockState(), stone = Blocks.COBBLESTONE.defaultBlockState();
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 6; z++) {
				boolean edge = x == 0 || x == 8 || z == 0 || z == 6;
				boolean corner = (x == 1 || x == 7) && (z == 1 || z == 5);
				s.set(x, 0, z, edge || corner ? ((x * 3 + z * 5) % 4 == 0 ? stone : rim) : Blocks.WATER.defaultBlockState());
			}
		}
		for (int[] pad : new int[][] {{2, 2}, {3, 4}, {6, 3}, {5, 1}}) {
			s.set(pad[0], 1, pad[1], Blocks.LILY_PAD.defaultBlockState());
		}
		s.set(8, 1, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		// the arbour over the far end
		for (int z : new int[] {0, 6}) {
			for (int y = 1; y <= 3; y++) {
				s.set(0, y, z, TIMBER);
				s.set(2, y, z, TIMBER);
			}
		}
		BlockState wisteria = com.jaymoskingdoms.blossomland.BlossomWilds.WISTERIA.defaultBlockState();
		for (int z = 0; z <= 6; z++) {
			s.set(0, 4, z, Buildings.Sketch.lying(BEAM, Direction.Axis.Z));
			s.set(2, 4, z, Buildings.Sketch.lying(BEAM, Direction.Axis.Z));
			s.set(1, 4, z, k.roofSlab);
			if (z >= 1 && z <= 5) {
				s.set(z % 2 == 0 ? 0 : 2, 3, z, wisteria);
				if (z % 3 == 0) {
					s.set(1, 3, z, wisteria);
				}
			}
		}
		return s.done();
	}

	/**
	 * The bath house (9 x 9): a stone floor round a pool one block deep, open on three sides under a hipped roof on four
	 * posts, a screen along the back. Its water is still, so a soak in it counts as a bath ({@link Lifestyle}).
	 */
	static Blueprint bathHouse(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("bath_house", 9, 9, 10);
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				boolean pool = x >= 2 && x <= 6 && z >= 3 && z <= 5;
				s.set(x, 0, z, pool ? Blocks.WATER.defaultBlockState() : k.p.wall());
			}
		}
		for (int x : new int[] {1, 7}) {
			for (int z : new int[] {1, 7}) {
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, TIMBER);
				}
			}
		}
		for (int i = 1; i <= 7; i++) {
			s.set(i, 4, 1, Buildings.Sketch.lying(BEAM, Direction.Axis.X));
			s.set(i, 4, 7, Buildings.Sketch.lying(BEAM, Direction.Axis.X));
			s.set(1, 4, i, Buildings.Sketch.lying(BEAM, Direction.Axis.Z));
			s.set(7, 4, i, Buildings.Sketch.lying(BEAM, Direction.Axis.Z));
		}
		for (int x = 2; x <= 6; x++) {
			s.set(x, 1, 7, k.p.planks());
			s.set(x, 2, 7, PAPER);
			s.set(x, 3, 7, k.infill);
		}
		s.hip(0, 8, 0, 8, 4, k.roofStairs, k.roofSlab);
		s.set(1, 1, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		s.set(7, 1, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		s.set(4, 7, 4, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	/**
	 * The pagoda (11 x 11, 20 high): three storeys, each standing a block inside the one below under its own skirt of
	 * roof, red posts, shoji and plaster, an altar on the ground floor and a spire on top. A walled town's building.
	 */
	static Blueprint pagoda(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("pagoda", 11, 11, 21);
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		for (int x = 1; x <= 9; x++) {
			for (int z = 1; z <= 9; z++) {
				s.set(x, 0, z, stone);
			}
		}
		// each storey: its walls' first and last column, its first and last row
		int[][] storeys = {{2, 8, 1, 4}, {3, 7, 6, 9}, {4, 6, 11, 13}};
		for (int[] st : storeys) {
			frame(s, k, st[0], st[1], st[0], st[1], st[2], st[3], VERMILION);
			if (st[2] > 1) {
				ceiling(s, Blocks.DARK_OAK_PLANKS.defaultBlockState(), st[0] - 1, st[1] + 1, st[0] - 1, st[1] + 1, st[2] - 1);
			}
		}
		skirt(s, 0, 10, 0, 10, 4, 2, k.roofStairs);
		skirt(s, 1, 9, 1, 9, 9, 2, k.roofStairs);
		s.hip(2, 8, 2, 8, 13, k.roofStairs, k.roofSlab);
		s.door(5, 1, 2, Direction.NORTH, BlossomFurnishings.SLIDING_DOOR);
		s.set(5, 1, 7, Healing.SHRINE.defaultBlockState());
		s.set(5, 4, 5, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		s.set(5, 17, 5, Blocks.STONE_BRICK_WALL.defaultBlockState());
		s.set(5, 18, 5, Blocks.STONE_BRICK_WALL.defaultBlockState());
		s.set(5, 19, 5, named("lightning_rod", Blocks.IRON_BARS));
		return s.done();
	}

	/** How much of a ruined minka is gone, by height: its floor stays, the first row mostly, the walls by halves, the roof nearly all. */
	static final float RUIN_LOW = 0.15F, RUIN_WALL = 0.45F, RUIN_ROOF = 0.8F;
	/** The share of a ruin's mats that have rotted to earth. */
	static final float RUIN_ROT = 0.4F;

	/**
	 * A ruined minka: a house of {@code k} with its door, bedding and lanterns gone, its hearth cold, more of it fallen
	 * the higher it stood, and its tansu still against the wall (the one who places it fills that).
	 */
	static Blueprint ruin(Buildings.Kit k, net.minecraft.util.RandomSource random) {
		Blueprint whole = minka(k);
		java.util.List<Blueprint.Placement> left = new java.util.ArrayList<>();
		for (Blueprint.Placement p : whole.blocks()) {
			BlockState state = p.state();
			Block block = state.getBlock();
			if (block instanceof net.minecraft.world.level.block.DoorBlock || block instanceof net.minecraft.world.level.block.BedBlock
				|| block == BlossomBlocks.PAPER_LANTERN || state.is(BONSAI.getBlock())) {
				continue;
			}
			int y = p.offset().getY();
			float gone = y == 0 || block == BlossomFurnishings.TANSU ? 0.0F : y == 1 ? RUIN_LOW : y <= 3 ? RUIN_WALL : RUIN_ROOF;
			if (random.nextFloat() < gone) {
				continue;
			}
			if (block == BlossomFurnishings.HEARTH) {
				state = state.setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false);
			} else if (block == BlossomBlocks.TATAMI && random.nextFloat() < RUIN_ROT) {
				state = Blocks.COARSE_DIRT.defaultBlockState();
			}
			left.add(new Blueprint.Placement(p.offset(), state));
		}
		return new Blueprint("blossom_ruin", whole.width(), whole.depth(), whole.height(), java.util.List.copyOf(left));
	}

	/** The watch tower's footprint (square). */
	static final int WATCH_SIZE = 5;

	/**
	 * A watch tower (5 x 5, 11 high) out on the road: four timber legs braced with fences, a ladder up the middle of the
	 * back, a railed deck, and a small hipped roof over a lantern. Open below, so the road runs under it.
	 */
	static Blueprint watchTower(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("blossom_watch", WATCH_SIZE, WATCH_SIZE, 12);
		int last = WATCH_SIZE - 1;
		for (int x = 0; x <= last; x++) {
			for (int z = 0; z <= last; z++) {
				boolean leg = (x == 0 || x == last) && (z == 0 || z == last);
				boolean edge = x == 0 || x == last || z == 0 || z == last;
				if (leg) {
					for (int y = 1; y <= 8; y++) {
						s.set(x, y, z, TIMBER);
					}
				}
				// the deck, and its rail
				if (!(x == 2 && z == last - 1)) {
					s.set(x, 5, z, leg ? TIMBER : k.p.planks());
				}
				if (edge && !leg) {
					s.set(x, 6, z, k.p.fence());
				}
			}
		}
		BlockState ladder = Buildings.Sketch.facing(Blocks.LADDER, Direction.NORTH);
		for (int y = 1; y <= 5; y++) {
			s.set(2, y, last - 1, ladder);
		}
		for (int y = 1; y <= 4; y++) {
			s.set(2, y, last, y == 4 ? Buildings.Sketch.lying(BEAM, Direction.Axis.X) : k.p.planks());
		}
		s.hip(0, last, 0, last, 9, k.roofStairs, k.roofSlab);
		s.set(2, 10, 2, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	/** A row of ramie (1 x {@link #PADDY_DEPTH}) on tilled ground along a paddy's bund, which keeps it wet: half grown, and one stand ready to cut. */
	static Blueprint fibreRow() {
		Buildings.Sketch s = new Buildings.Sketch("blossom_fibre", 1, PADDY_DEPTH, 3);
		for (int z = 0; z < PADDY_DEPTH; z++) {
			s.set(0, 0, z, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7));
			s.set(0, 1, z, com.jaymoskingdoms.blossomland.BlossomDress.RAMIE.defaultBlockState()
				.setValue(net.minecraft.world.level.block.CropBlock.AGE, z == PADDY_DEPTH / 2 ? 7 : 3 + z % 3));
		}
		return s.done();
	}

	/**
	 * A wayside shrine (3 x 3): an altar on a stone footing between two red posts, under a thatch cap. {@code altar} is
	 * the altar as it stands (given to one of the eight, or plain).
	 */
	static Blueprint wayside(BlockState altar) {
		Buildings.Sketch s = new Buildings.Sketch("blossom_wayside", 3, 3, 5);
		for (int x = 0; x < 3; x++) {
			for (int z = 0; z < 3; z++) {
				s.set(x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
				s.set(x, 3, z, BlossomBlocks.THATCH_SLAB.defaultBlockState());
			}
		}
		for (int x : new int[] {0, 2}) {
			s.set(x, 1, 2, VERMILION);
			s.set(x, 2, 2, VERMILION);
		}
		s.set(1, 1, 1, altar);
		return s.done();
	}

	/** A stone lantern (1 x 1) along the road. */
	static Blueprint stoneLantern() {
		Buildings.Sketch s = new Buildings.Sketch("blossom_lantern", 1, 1, 4);
		s.set(0, 1, 0, Blocks.STONE_BRICK_WALL.defaultBlockState());
		s.set(0, 2, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		return s.done();
	}

	/** The first {@code rings} rings of a hipped roof over x0..x1, z0..z1 from {@code y}: the skirt of roof round a storey that stands back from the one below. */
	private static void skirt(Buildings.Sketch s, int x0, int x1, int z0, int z1, int y, int rings, BlockState stairs) {
		for (int k = 0; k < rings; k++) {
			int ax0 = x0 + k, ax1 = x1 - k, az0 = z0 + k, az1 = z1 - k;
			for (int x = ax0; x <= ax1; x++) {
				s.set(x, y + k, az0, Buildings.Sketch.stair(stairs, Direction.SOUTH));
				s.set(x, y + k, az1, Buildings.Sketch.stair(stairs, Direction.NORTH));
			}
			for (int z = az0 + 1; z < az1; z++) {
				s.set(ax0, y + k, z, Buildings.Sketch.stair(stairs, Direction.EAST));
				s.set(ax1, y + k, z, Buildings.Sketch.stair(stairs, Direction.WEST));
			}
		}
	}

	/** One storey of the keep: walls round x0..x1, z0..z1 from y0 to y1 (stone for the first {@code stone} rows, plaster above, timber posts, paper windows), a top plate over them. */
	private static void storey(Buildings.Sketch s, Buildings.Kit k, int x0, int x1, int z0, int z1, int y0, int y1, int stone) {
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				if (x != x0 && x != x1 && z != z0 && z != z1) {
					continue;
				}
				boolean alongX = z == z0 || z == z1;
				int along = alongX ? x - x0 : z - z0, span = alongX ? x1 - x0 : z1 - z0;
				boolean post = (x == x0 || x == x1) && alongX || along % 4 == 0 && along != 0 && along != span;
				for (int y = y0; y <= y1; y++) {
					boolean window = !post && y == y0 + stone + 1 && along % 4 == 2;
					s.set(x, y, z, post ? TIMBER : y < y0 + stone ? k.p.wall() : window ? PAPER : k.infill);
				}
				s.set(x, y1 + 1, z, post ? TIMBER : Buildings.Sketch.lying(BEAM, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
	}

	/**
	 * The castle's size (its blueprint), and where its keep's middle is across it: the gatehouse wing stands off to the right.
	 * Andy: at the full size of the Ninja Castle build it takes after, not a third of it, so the town's levelled ground is widened
	 * to hold it ({@code BlossomVillages#CASTLE_REACH}). The keep's footing is {@link #KEEP_X0}..{@link #KEEP_X1} across and
	 * {@link #KEEP_Z0}..{@link #KEEP_Z1} deep, the moat {@link #MOAT} wide all round it and the wing.
	 */
	static final int CASTLE_WIDTH = 62, CASTLE_DEPTH = 48, CASTLE_HEIGHT = 42, CASTLE_MIDDLE = 25;
	static final int MOAT = 4, FOOT = 4, INSET = 4, RINGS = 6;
	static final int KEEP_X0 = MOAT, KEEP_X1 = 46, KEEP_Z0 = MOAT, KEEP_Z1 = 43;
	/** The wing's footing; its walls are one inside it, and the keep's right wall (GREAT_X1) is its left. */
	static final int WING_X0 = 45, WING_X1 = 57, WING_Z0 = 18, WING_Z1 = 30;
	/** The great room's walls (the storeys above stand INSET further in each side), and each storey's first and last rows. */
	static final int GREAT_X0 = 6, GREAT_X1 = 44, GREAT_Z0 = 9, GREAT_Z1 = 41;
	private static final int[] Y0 = {5, 12, 19, 26}, Y1 = {10, 17, 24, 31};
	/** How wide the gables on the castle's front eaves are, lowest first (half their width). */
	private static final int[] GABLE_HALF = {5, 4};

	/** The castle's roofs: grey stone tile, as the Blossom lords have always roofed their seats; the horns on the ridge are pale. */
	private static final BlockState ROOF = Blocks.STONE_BRICK_STAIRS.defaultBlockState();
	private static final BlockState ROOF_SLAB = Blocks.STONE_BRICK_SLAB.defaultBlockState();
	private static final BlockState HORN = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
	private static final BlockState HORN_TIP = Blocks.SMOOTH_SANDSTONE_STAIRS.defaultBlockState();

	/** The rough stone of the castle's footing: the land's own stone, so the seat's cellar can still be dug under it. */
	private static BlockState rock(int x, int y, int z) {
		int roll = Math.floorMod(x * 31 + y * 17 + z * 13 + x * z, 10);
		return (roll < 6 ? Blocks.STONE : roll < 9 ? Blocks.ANDESITE : Blocks.TUFF).defaultBlockState();
	}

	/** A skirt of roof (see {@link #skirt}) whose four corners turn up at the tips. */
	private static void eaves(Buildings.Sketch s, int x0, int x1, int z0, int z1, int y, int rings) {
		skirt(s, x0, x1, z0, z1, y, rings, ROOF);
		BlockState tip = Buildings.Sketch.top(ROOF_SLAB);
		for (int x : new int[] {x0, x1}) {
			for (int z : new int[] {z0, z1}) {
				s.set(x, y, z, tip);
			}
		}
	}

	/** A little gable standing on the front slope of a skirt of roof (its eave at z0, y): its middle at cx, {@code half} wide each side, plaster in its face. */
	private static void gablet(Buildings.Sketch s, Buildings.Kit k, int cx, int y, int z0, int half) {
		for (int i = 0; i <= half; i++) {
			int left = cx - half + i, right = cx + half - i, yy = y + 1 + i;
			// each course runs back until it meets the slope behind it
			for (int j = 0; j <= i; j++) {
				if (j == 1) {
					for (int x = left + 1; x < right; x++) {
						s.set(x, yy, z0 + j, k.infill);
					}
				}
				if (left == right) {
					s.set(left, yy, z0 + j, ROOF_SLAB);
				} else {
					s.set(left, yy, z0 + j, Buildings.Sketch.stair(ROOF, Direction.EAST));
					s.set(right, yy, z0 + j, Buildings.Sketch.stair(ROOF, Direction.WEST));
				}
			}
		}
	}

	/** A ladder up through the floor at {@code top}, against a post of its own behind it. */
	private static void ladder(Buildings.Sketch s, int x, int z, int bottom, int top) {
		BlockState ladder = Buildings.Sketch.facing(Blocks.LADDER, Direction.NORTH);
		for (int y = bottom; y < top; y++) {
			s.set(x, y, z + 1, TIMBER);
		}
		for (int y = bottom; y <= top; y++) {
			s.set(x, y, z, ladder);
		}
	}

	/**
	 * A castle in the Blossom way, at the full size of the Ninja Castle build it takes after (62 wide, 48 deep, 42 high; the
	 * keep itself 43 across): the seat of a Blossom town's kingdom. A moat runs all the way round it (four blocks of water
	 * on every side, the wing's included) with a stone bridge across the front, steps up a footing of rough stone that leans
	 * in as it rises, and on that a keep of four storeys, each standing back from the one below under a skirt of grey tile
	 * with turned-up corners (a gable on the front of the two lowest). White plaster between dark posts, paper windows, and
	 * a roof on top whose ridge ends in a pair of pale horns. Inside, the great room: a boarded hall between two raised
	 * tatami floors, and at its far end a niche for whoever rules there. Ladders climb to the guards' floor, the lord's
	 * rooms and the lookout; a door off the right-hand floor leads into the gatehouse wing.
	 */
	static Blueprint tenshu(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("blossom_tenshu", CASTLE_WIDTH, CASTLE_DEPTH, CASTLE_HEIGHT);
		BlockState boards = k.p.planks(), brick = Blocks.STONE_BRICKS.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
		BlockState steps = Blocks.STONE_BRICK_STAIRS.defaultBlockState(), rail = Blocks.STONE_BRICK_WALL.defaultBlockState();
		BlockState water = Blocks.WATER.defaultBlockState();
		int mid = CASTLE_MIDDLE;
		// the moat: four blocks of water round the keep's footing and the wing's, on every side
		for (int x = 0; x < CASTLE_WIDTH; x++) {
			for (int z = 0; z < CASTLE_DEPTH; z++) {
				boolean on = in(x, z, KEEP_X0, KEEP_X1, KEEP_Z0, KEEP_Z1) || in(x, z, WING_X0, WING_X1, WING_Z0, WING_Z1);
				boolean near = in(x, z, KEEP_X0 - MOAT, KEEP_X1 + MOAT, KEEP_Z0 - MOAT, KEEP_Z1 + MOAT)
					|| in(x, z, WING_X0 - MOAT, WING_X1 + MOAT, WING_Z0 - MOAT, WING_Z1 + MOAT);
				if (near && !on) {
					boolean bridge = z < KEEP_Z0 && Math.abs(x - mid) <= 3;
					s.set(x, 0, z, bridge ? brick : water);
					if (bridge && Math.abs(x - mid) == 3) {
						s.set(x, 1, z, rail);
					}
				}
			}
		}
		s.set(mid - 3, 2, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		s.set(mid + 3, 2, 0, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		s.set(mid - 3, 2, KEEP_Z0 - 1, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		s.set(mid + 3, 2, KEEP_Z0 - 1, BlossomBlocks.STONE_LANTERN.defaultBlockState());
		// the footing: rough stone, a block wider at the ground than above, the keep's walls flush with it at the sides and back
		for (int x = KEEP_X0; x <= KEEP_X1; x++) {
			for (int z = KEEP_Z0; z <= KEEP_Z1; z++) {
				s.set(x, 1, z, rock(x, 1, z));
				if (x > KEEP_X0 && x < KEEP_X1 && z > KEEP_Z0 && z < KEEP_Z1) {
					for (int y = 2; y < FOOT; y++) {
						s.set(x, y, z, rock(x, y, z));
					}
					boolean edge = x == KEEP_X0 + 1 || x == KEEP_X1 - 1 || z == KEEP_Z1 - 1;
					s.set(x, FOOT, z, z <= KEEP_Z0 + 2 || edge ? brick : Math.abs(x - mid) <= 7 || z <= KEEP_Z0 + 7 ? boards : rock(x, FOOT, z));
				}
			}
		}
		// the steps up it from the bridge
		for (int x = mid - 2; x <= mid + 2; x++) {
			for (int i = 0; i < FOOT; i++) {
				s.set(x, 1 + i, KEEP_Z0 + i, Buildings.Sketch.stair(steps, Direction.SOUTH));
				for (int y = 1; y <= i; y++) {
					s.set(x, y, KEEP_Z0 + i, brick);
				}
				for (int y = 2 + i; y <= FOOT; y++) {
					s.set(x, y, KEEP_Z0 + i, air);
				}
			}
		}
		// the great room, behind a terrace under the eaves
		storey(s, k, GREAT_X0, GREAT_X1, GREAT_Z0, GREAT_Z1, Y0[0], Y1[0], 2);
		s.door(mid, Y0[0], GREAT_Z0, Direction.NORTH, k.door);
		eaves(s, GREAT_X0 - 2, GREAT_X1 + 2, GREAT_Z0 - 2, GREAT_Z1 + 2, Y1[0], RINGS);
		gablet(s, k, mid, Y1[0], GREAT_Z0 - 2, GABLE_HALF[0]);
		// a raised tatami floor down each side of it, the boarded hall between them
		for (int z = GREAT_Z0 + 4; z <= GREAT_Z1 - 1; z++) {
			for (int x = GREAT_X0 + 1; x <= GREAT_X0 + 6; x++) {
				s.set(x, Y0[0], z, TATAMI);
				s.set(2 * mid - x, Y0[0], z, TATAMI);
			}
		}
		// the niche at the hall's far end, a notch four deep and one wide in a dais wall across the hall: the only place along
		// the back to set a seat (the seat finder takes the open cell furthest from the door with a wall behind it, so the
		// notch's end is further than any corner of the hall)
		for (int x = GREAT_X0 + 7; x <= GREAT_X1 - 7; x++) {
			if (x == mid) {
				continue;
			}
			for (int z = GREAT_Z1 - 4; z <= GREAT_Z1 - 1; z++) {
				for (int y = Y0[0]; y <= Y1[0]; y++) {
					s.set(x, y, z, Math.abs(x - mid) == 1 ? TIMBER : y == Y0[0] + 2 && x % 2 == 0 && z == GREAT_Z1 - 4 ? PAPER : k.infill);
				}
			}
		}
		// its ceiling is the guards' floor
		ceiling(s, boards, GREAT_X0, GREAT_X1, GREAT_Z0, GREAT_Z1, Y1[0] + 1);
		// the second storey
		storey(s, k, GREAT_X0 + INSET, GREAT_X1 - INSET, GREAT_Z0 + INSET, GREAT_Z1 - INSET, Y0[1], Y1[1], 0);
		eaves(s, GREAT_X0 + INSET - 2, GREAT_X1 - INSET + 2, GREAT_Z0 + INSET - 2, GREAT_Z1 - INSET + 2, Y1[1], RINGS);
		gablet(s, k, mid, Y1[1], GREAT_Z0 + INSET - 2, GABLE_HALF[1]);
		ceiling(s, boards, GREAT_X0 + INSET, GREAT_X1 - INSET, GREAT_Z0 + INSET, GREAT_Z1 - INSET, Y1[1] + 1);
		// the third
		int x2 = GREAT_X0 + 2 * INSET, x3 = GREAT_X1 - 2 * INSET, z2 = GREAT_Z0 + 2 * INSET, z3 = GREAT_Z1 - 2 * INSET;
		storey(s, k, x2, x3, z2, z3, Y0[2], Y1[2], 0);
		eaves(s, x2 - 2, x3 + 2, z2 - 2, z3 + 2, Y1[2], RINGS);
		ceiling(s, boards, x2, x3, z2, z3, Y1[2] + 1);
		// the lookout, under the top roof, whose ridge runs across the front
		int lx0 = GREAT_X0 + 3 * INSET, lx1 = GREAT_X1 - 3 * INSET, lz0 = GREAT_Z0 + 3 * INSET, lz1 = GREAT_Z1 - 3 * INSET;
		storey(s, k, lx0, lx1, lz0, lz1, Y0[3], Y1[3], 0);
		int rise = (lz1 - lz0 + 4) / 2;
		for (int i = 0; i <= rise; i++) {
			for (int x = lx0 - 2; x <= lx1 + 2; x++) {
				boolean end = i == 0 && (x == lx0 - 2 || x == lx1 + 2);
				if (i == rise) {
					s.set(x, Y1[3] + i, mid_z(lz0, lz1), ROOF_SLAB);
				} else {
					s.set(x, Y1[3] + i, lz0 - 2 + i, end ? Buildings.Sketch.top(ROOF_SLAB) : Buildings.Sketch.stair(ROOF, Direction.SOUTH));
					s.set(x, Y1[3] + i, lz1 + 2 - i, end ? Buildings.Sketch.top(ROOF_SLAB) : Buildings.Sketch.stair(ROOF, Direction.NORTH));
				}
			}
			// the gable ends, over the lookout's side walls
			for (int z = lz0 - 2 + i + 1; z <= lz1 + 2 - i - 1; z++) {
				if (i >= 2) {
					s.set(lx0, Y1[3] + i, z, k.infill);
					s.set(lx1, Y1[3] + i, z, k.infill);
				}
			}
		}
		// the horns at the ridge's ends, curling up and out
		int ridge = Y1[3] + rise, rz = mid_z(lz0, lz1);
		for (int h = 0; h < 3; h++) {
			s.set(lx0 - 1, ridge + h, rz, HORN);
			s.set(lx1 + 1, ridge + h, rz, HORN);
		}
		s.set(lx0 - 1, ridge + 3, rz, Buildings.Sketch.stair(HORN_TIP, Direction.WEST));
		s.set(lx1 + 1, ridge + 3, rz, Buildings.Sketch.stair(HORN_TIP, Direction.EAST));
		// the gatehouse wing against the great room's right side: its own footing, its floor a step up, its ridge dying into the keep
		for (int x = WING_X0; x <= WING_X1; x++) {
			for (int z = WING_Z0; z <= WING_Z1; z++) {
				s.set(x, 1, z, rock(x, 1, z));
				if (x < WING_X1 && z > WING_Z0 && z < WING_Z1) {
					for (int y = 2; y < FOOT; y++) {
						s.set(x, y, z, rock(x, y, z));
					}
					s.set(x, FOOT, z, brick);
					for (int y = FOOT + 1; y <= Y1[0]; y++) {
						s.set(x, y, z, y == FOOT + 1 ? boards : air);
					}
				}
			}
		}
		int wx0 = GREAT_X1, wx1 = WING_X1 - 1, wz0 = WING_Z0 + 1, wz1 = WING_Z1 - 1;
		storey(s, k, wx0, wx1, wz0, wz1, FOOT + 1, Y1[0], 1);
		s.gableX(wx0, wx1, wz0 - 2, wz1 + 2, Y1[0] + 1, ROOF, ROOF_SLAB, k.infill);
		int wmid = (wz0 + wz1) / 2;
		s.door(wx0, FOOT + 2, wmid, Direction.EAST, k.door);
		s.set(wx0 + 3, FOOT + 2, wz0 + 1, Blocks.BARREL.defaultBlockState());
		s.set(wx0 + 4, FOOT + 2, wz0 + 1, Blocks.BARREL.defaultBlockState());
		s.set(wx1 - 1, FOOT + 2, wz0 + 1, Blocks.BARREL.defaultBlockState());
		s.bed(wx1 - 1, FOOT + 2, wz1 - 1, Direction.SOUTH, FUTON);
		s.bed(wx1 - 3, FOOT + 2, wz1 - 1, Direction.SOUTH, FUTON);
		s.set((wx0 + wx1) / 2, Y1[0] + 7, wmid, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		// the ladders: guards' floor from the left-hand tatami, the lord's rooms, the lookout
		ladder(s, GREAT_X0 + 6, GREAT_Z1 - 6, Y0[0] + 1, Y1[0] + 1);
		ladder(s, x2 + 1, z3 - 1, Y0[1], Y1[1] + 1);
		ladder(s, lx0 + 3, lz1 - 1, Y0[2], Y1[2] + 1);
		// lanterns under the great room's ceiling and either side of the niche
		for (int[] at : new int[][] {{10, 16}, {40, 16}, {10, 25}, {40, 25}, {10, 34}, {40, 34}, {19, 12}, {31, 12}, {mid - 4, GREAT_Z1 - 5},
			{mid + 4, GREAT_Z1 - 5}, {mid, 14}}) {
			s.set(at[0], Y1[0], at[1], Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		}
		s.set(GREAT_X0 + 2, Y0[0] + 1, GREAT_Z1 - 2, BONSAI);
		s.set(GREAT_X1 - 2, Y0[0] + 1, GREAT_Z1 - 2, BONSAI);
		// the guards' floor: futons along the back, barrels by the ladder
		for (int x = x2; x <= x3; x += 6) {
			s.bed(x, Y0[1], GREAT_Z1 - INSET - 4, Direction.SOUTH, FUTON);
		}
		s.set(GREAT_X0 + INSET + 2, Y0[1], GREAT_Z0 + INSET + 2, Blocks.BARREL.defaultBlockState());
		s.set(GREAT_X1 - INSET - 2, Y0[1], GREAT_Z0 + INSET + 2, Blocks.BARREL.defaultBlockState());
		s.set(mid, Y1[1], mid_z(z2, z3), Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		s.set(mid - 8, Y1[1], mid_z(z2, z3), Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		s.set(mid + 8, Y1[1], mid_z(z2, z3), Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		// the lord's rooms, and the lookout
		s.bed(x3 - 4, Y0[2], z3 - 2, Direction.SOUTH, FUTON);
		s.bed(x3 - 6, Y0[2], z3 - 2, Direction.SOUTH, FUTON);
		s.set(x2 + 2, Y0[2], z2 + 2, Blocks.BARREL.defaultBlockState());
		s.set(x3 - 2, Y0[2], z2 + 2, BONSAI);
		s.set(mid, Y1[2], mid_z(z2, z3), Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		s.set(lx1 - 2, Y0[3], lz0 + 2, BONSAI);
		s.set(mid, ridge - 1, rz, Buildings.Sketch.hanging(BlossomBlocks.PAPER_LANTERN));
		return s.done();
	}

	private static boolean in(int x, int z, int x0, int x1, int z0, int z1) {
		return x >= x0 && x <= x1 && z >= z0 && z <= z1;
	}

	private static int mid_z(int z0, int z1) {
		return (z0 + z1) / 2;
	}

	/** The boards of a floor across the inside of the walls x0..x1, z0..z1 at {@code y}. */
	private static void ceiling(Buildings.Sketch s, BlockState boards, int x0, int x1, int z0, int z1, int y) {
		for (int x = x0 + 1; x < x1; x++) {
			for (int z = z0 + 1; z < z1; z++) {
				s.set(x, y, z, boards);
			}
		}
	}

	private static BlockState named(String name, Block fallback) {
		Block b = Townscape.named(name);
		return (b == null ? fallback : b).defaultBlockState();
	}
}
