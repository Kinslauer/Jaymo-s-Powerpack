package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.ShoreThings;
import com.jaymoskingdoms.world.hunters.Herbalists;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.250) Andy (2026-10-27): Tax' Village Architect "adds the new buildings we need for jobs (butcher, stable, etc)".
 * It is all rights reserved and Forge/NeoForge 1.21.1 only, so these are our own: the job halls a settlement builds as
 * it grows ({@link Buildings#register}), drawn in code from its {@link Buildings.Kit} like every other building (so
 * among the cherry trees they take the Blossom land's dark tile roofs and white plaster). Each holds its trade's job site
 * block, so a villager who moves in near it takes the trade (a smoker for a butcher, a barrel for a fisherman, a
 * fletching table for a fletcher), and each is a player job's workplace ({@link Careers.Job#hall}): a town where it
 * stands is always hiring for that job and pays more an order. Like every design, door (or front) on the north side
 * (z = 0), y = 0 the floor laid in place of the ground.
 */
final class JobHalls {
	private JobHalls() {
	}

	/** (0.7.483) The land a hall is built for, so each draws its own design there (Andy: "their own specific buildings per biome"). */
	enum Region {
		/** plains, forest and the rest: timber and plank */
		GREEN,
		/** snow and taiga: shut in stone, round a fire */
		COLD,
		/** desert, badlands, savanna: flat roofs, thick walls, striped awnings */
		DRY,
		/** jungle and swamp: open sides for the air, deep hipped roofs */
		WET,
		/** among the cherry trees: white plaster, paper windows, dark tile */
		BLOSSOM;

		static Region of(Buildings.Kit k) {
			Palette land = k.land;
			if (land == Palette.CHERRY) {
				return BLOSSOM;
			} else if (land == Palette.SNOWY || land == Palette.TAIGA) {
				return COLD;
			} else if (land == Palette.DESERT || land == Palette.BADLANDS || land == Palette.SAVANNA || land == Palette.VELD) {
				return DRY;
			} else if (land == Palette.JUNGLE || land == Palette.SWAMP || land == Palette.THORN) {
				return WET;
			}
			return GREEN;
		}
	}

	/** (0.7.483) A butcher's shop in the land's own way: a smokehouse in the cold, a market stall in the dry, an open shed in the wet. */
	static Blueprint butcher(Buildings.Kit k) {
		return switch (Region.of(k)) {
			case COLD -> smokehouse(k);
			case DRY -> meatStall(k);
			case WET -> butcherShed(k);
			default -> butcherShop(k);
		};
	}

	/**
	 * A butcher's shop (7 x 7): an open counter across the front with a gate through it, a smoker, a chopping block and
	 * a barrel of cuts at the back, chains hanging from the roof beam, stone or plank walls, a gable along the counter.
	 */
	static Blueprint butcherShop(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("butcher", 7, 7, 12);
		Palette p = k.p;
		boolean wooden = k.chance(0.5);
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, p.floor());
				boolean side = x == 0 || x == 6;
				boolean back = z == 6;
				if (!side && !back) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					boolean corner = side && (z == 0 || z == 6);
					s.set(x, y, z, corner ? p.log() : wooden ? p.planks() : Buildings.Sketch.weathered(p, x, y, z, k.salt));
				}
			}
		}
		// the counter, with a gate through its middle and a beam over the serving window
		for (int x = 1; x <= 5; x++) {
			if (x == 3) {
				s.set(x, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
			} else {
				s.set(x, 1, 0, Buildings.Sketch.top(p.woodSlab()));
			}
			s.set(x, 3, 0, Buildings.Sketch.lying(p.log(), Direction.Axis.X));
		}
		boolean mirrored = k.chance(0.5);
		int left = mirrored ? 5 : 1, right = mirrored ? 1 : 5;
		s.set(right, 1, 5, Buildings.Sketch.facing(Blocks.SMOKER, Direction.NORTH));
		s.set(left, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(3, 1, 5, k.stripped);
		if (k.chance(0.5)) {
			s.set(3, 2, 5, k.plate());
		}
		// (Spots) the butcher at the chopping block
		s.spot(3, 1, 4, "butcher", Direction.SOUTH);
		// a beam down the middle to hang the chains and the lamp from, under the roof
		for (int x = 1; x <= 5; x++) {
			s.set(x, 4, 3, Buildings.Sketch.lying(p.log(), Direction.Axis.X));
		}
		s.set(2, 3, 3, hook());
		s.set(4, 3, 3, hook());
		s.set(3, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.gableX(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab, wooden ? p.planks() : p.wall());
		BlockState rack = Displays.rack(Direction.NORTH);
		if (rack != null && k.chance(0.7)) {
			s.set(left, 2, 5, rack);
		}
		// hay for the beasts waiting their turn
		if (k.chance(0.5)) {
			s.set(mirrored ? 1 : 5, 1, 1, Blocks.HAY_BLOCK.defaultBlockState());
		}
		return s.done();
	}

	/**
	 * A fishery (7 x 9): a drying rack and stacks of dried kelp out front, and a plank hut behind with the catch in a
	 * barrel, a chest of tackle and a window either side.
	 */
	static Blueprint fishery(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("fishery", 7, 9, 12);
		Palette p = k.p;
		// the yard: the rack's posts and rail, the kelp drying
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 3; z++) {
				s.set(x, 0, z, k.road);
			}
		}
		int[] posts = k.chance(0.5) ? new int[] {0, 6} : new int[] {1, 5};
		for (int x : posts) {
			s.set(x, 1, 1, p.fence());
			s.set(x, 2, 1, p.fence());
		}
		for (int x = posts[0]; x <= posts[1]; x++) {
			s.set(x, 3, 1, p.fence());
		}
		s.set(2, 1, 1, Blocks.DRIED_KELP_BLOCK.defaultBlockState());
		if (k.chance(0.6)) {
			s.set(4, 1, 1, Blocks.DRIED_KELP_BLOCK.defaultBlockState());
			s.set(4, 2, 1, Blocks.DRIED_KELP_BLOCK.defaultBlockState());
		}
		// a net hung on the rack to dry, baskets by the chest and a boiling pot ({@link ShoreThings})
		if (k.chance(0.7)) {
			BlockState net = ShoreThings.FISHING_NET.defaultBlockState().setValue(ShoreThings.FishingNet.FACING, Direction.EAST);
			s.set(3, 1, 1, net);
			s.set(3, 2, 1, net.setValue(ShoreThings.FishingNet.UPPER, true));
		}
		// the hut
		for (int x = 0; x < 7; x++) {
			for (int z = 3; z < 9; z++) {
				boolean edge = x == 0 || x == 6 || z == 3 || z == 8;
				boolean corner = (x == 0 || x == 6) && (z == 3 || z == 8);
				s.set(x, 0, z, edge ? p.planks() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? p.log() : p.planks());
				}
			}
		}
		s.door(3, 1, 3, Direction.NORTH, k.door);
		s.set(0, 2, 5, k.pane);
		s.set(6, 2, 5, k.pane);
		s.gable(0, 6, 3, 8, 4, k.roofStairs, k.roofSlab, p.planks());
		s.set(5, 1, 7, KitchenCompat.fishBarrel());
		s.set(1, 1, 7, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		s.set(3, 3, 7, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		if (k.chance(0.5)) {
			s.set(5, 2, 7, Blocks.LANTERN.defaultBlockState());
		}
		if (k.chance(0.6)) {
			s.set(3, 1, 7, ShoreThings.BASKET.defaultBlockState().setValue(ShoreThings.Basket.COUNT, 1 + k.nextInt(4)));
		}
		if (k.chance(0.5)) {
			s.set(5, 1, 5, ShoreThings.BOILING_POT.defaultBlockState().setValue(ShoreThings.BoilingPot.FACING, Direction.WEST));
		}
		return s.done();
	}

	/**
	 * A hunting lodge (9 x 7): a log cabin with a fletching table, a chest, pelts on the floor and a rack for the bows,
	 * and beside it a target on a hay bale to practise on.
	 */
	static Blueprint huntingLodge(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("hunting_lodge", 9, 7, 12);
		Palette p = k.p;
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				boolean alongX = z == 0 || z == 6;
				boolean edge = x == 0 || x == 6 || alongX;
				boolean corner = (x == 0 || x == 6) && alongX;
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					// logs laid along each wall, upright at the corners
					s.set(x, y, z, corner ? p.log() : Buildings.Sketch.lying(p.log(), alongX ? Direction.Axis.X : Direction.Axis.Z));
				}
			}
		}
		s.door(3, 1, 0, Direction.NORTH, k.door);
		s.set(0, 2, 3, k.pane);
		s.set(6, 2, 3, k.pane);
		s.gable(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab, p.planks());
		s.set(1, 1, 5, Blocks.FLETCHING_TABLE.defaultBlockState());
		s.set(5, 1, 5, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		BlockState pelt = named("brown_carpet");
		if (pelt != null) {
			s.set(3, 1, 3, pelt);
			if (k.chance(0.5)) {
				s.set(2, 1, 3, pelt);
				s.set(4, 1, 3, pelt);
			}
		}
		BlockState rack = Displays.rack(Direction.NORTH);
		if (rack != null && k.chance(0.8)) {
			s.set(3, 2, 5, rack);
		}
		s.set(3, 3, 5, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		// the practice butt beside the door
		for (int z = 0; z < 7; z++) {
			s.set(7, 0, z, k.road);
			s.set(8, 0, z, k.road);
		}
		s.set(8, 1, 4, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(8, 2, 4, Blocks.TARGET.defaultBlockState());
		return s.done();
	}

	/**
	 * (0.7.384) A training hall (9 x 9, Weapon Forms): the school's hall in a realm, a school master's post ({@link SchoolHalls}
	 * puts them at its middle). Plank-and-timber walls with a window either side, a gable roof, a runner of carpet down the
	 * floor, a pair of training posts (Powers' block if it is loaded; else bales) with a practice butt beside the door side, and
	 * a tool rack either side of the back wall under wall torches.
	 */
	static Blueprint trainingHall(Buildings.Kit k) {
		if (k.blossom && !k.classic) {
			// the Blossom land's school hall is a dojo
			return Blossom.dojo(k);
		}
		Buildings.Sketch s = new Buildings.Sketch("training_hall", 9, 9, 12);
		Palette p = k.p;
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 9; z++) {
				boolean edge = x == 0 || x == 8 || z == 0 || z == 8;
				boolean corner = (x == 0 || x == 8) && (z == 0 || z == 8);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? p.log() : Buildings.Sketch.weathered(p, x, y, z, k.salt));
				}
			}
		}
		s.door(4, 1, 0, Direction.NORTH, k.door);
		for (int z : new int[] {2, 6}) {
			s.set(0, 2, z, k.pane);
			s.set(8, 2, z, k.pane);
		}
		s.set(2, 2, 8, k.pane);
		s.set(6, 2, 8, k.pane);
		s.gable(0, 8, 0, 8, 4, k.roofStairs, k.roofSlab, p.planks());
		// the runner down the middle, keeping the master's place at the centre open
		for (int z = 1; z <= 7; z++) {
			for (int x = 3; x <= 5; x++) {
				s.set(x, 1, z, k.carpet);
			}
		}
		BlockState post = trainingPost();
		s.set(1, 1, 7, post);
		s.set(7, 1, 7, post);
		// the practice butt: a bale with a target on it
		s.set(7, 1, 1, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(7, 2, 1, Blocks.TARGET.defaultBlockState());
		BlockState rack = Displays.rack(Direction.NORTH);
		for (int x : new int[] {2, 6}) {
			if (rack != null && k.chance(0.85)) {
				s.set(x, 2, 7, rack);
			}
			s.set(x, 3, 7, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.NORTH));
		}
		return s.done();
	}

	// ---- (0.7.483) the butcher's shop by region ---------------------------------------------------------------------

	/**
	 * In the snow and the taiga, a smokehouse (7 x 7): shut-in stone walls and a door against the cold, the smoker and a
	 * fire on a hearth at the back, cuts hanging on chains from the beam, a chopping block, a barrel and a fur underfoot.
	 */
	static Blueprint smokehouse(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("butcher", 7, 7, 12);
		Palette p = k.p;
		shell(s, k, 7, 7, true);
		s.door(3, 1, 0, Direction.NORTH, k.door);
		s.set(0, 2, 3, k.pane);
		s.set(6, 2, 3, k.pane);
		s.gable(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab, p.planks());
		// the hearth: a fire between two stones at the back, the smoker beside it
		boolean mirrored = k.chance(0.5);
		s.set(3, 1, 5, Blocks.CAMPFIRE.defaultBlockState());
		s.set(2, 1, 5, p.wall());
		s.set(4, 1, 5, p.wall());
		s.set(mirrored ? 1 : 5, 1, 5, Buildings.Sketch.facing(Blocks.SMOKER, Direction.NORTH));
		s.set(mirrored ? 5 : 1, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(mirrored ? 5 : 1, 1, 2, k.stripped);
		s.set(mirrored ? 5 : 1, 2, 2, k.plate());
		// (Spots) the butcher at the chopping block, and places to sit by the fire
		s.spot(mirrored ? 4 : 2, 1, 2, "butcher", mirrored ? Direction.EAST : Direction.WEST);
		s.spot(3, 1, 4, "hearth", Direction.SOUTH);
		s.set(3, 1, 2, carpet("brown_carpet", k));
		beam(s, k, 1, 5, 3);
		s.set(2, 3, 3, hook());
		s.set(4, 3, 3, hook());
		s.set(3, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	/**
	 * In the desert, the badlands and the savanna, a meat stall (7 x 7): four posts under a striped awning in the
	 * settlement's colours, a low back wall for shade, a counter of slabs with a gate, the smoker and a barrel behind it,
	 * cuts hanging from the awning and pots of salt and spice.
	 */
	static Blueprint meatStall(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("butcher", 7, 7, 12);
		Palette p = k.p;
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, p.floor());
				// the awning, striped across
				s.set(x, 4, z, x % 2 == 0 ? k.wool : k.accentWool);
			}
			s.set(x, 1, 6, p.wall());
			s.set(x, 2, 6, p.wall());
		}
		for (int[] c : new int[][] {{0, 0}, {6, 0}, {0, 6}, {6, 6}}) {
			for (int y = 1; y <= 3; y++) {
				s.set(c[0], y, c[1], p.log());
			}
		}
		for (int x = 1; x <= 5; x++) {
			s.set(x, 1, 1, x == 3 ? Buildings.Sketch.facing(k.gate, Direction.NORTH) : Buildings.Sketch.top(p.woodSlab()));
		}
		boolean mirrored = k.chance(0.5);
		s.set(mirrored ? 1 : 5, 1, 5, Buildings.Sketch.facing(Blocks.SMOKER, Direction.NORTH));
		s.set(mirrored ? 5 : 1, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(3, 1, 5, k.stripped);
		// (Spots) the butcher at the chopping block
		s.spot(3, 1, 4, "butcher", Direction.SOUTH);
		s.set(mirrored ? 2 : 4, 2, 1, Blocks.DECORATED_POT.defaultBlockState());
		if (k.chance(0.6)) {
			s.set(mirrored ? 4 : 2, 2, 1, Blocks.DECORATED_POT.defaultBlockState());
		}
		s.set(2, 3, 3, hook());
		s.set(4, 3, 3, hook());
		s.set(3, 3, 4, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	/**
	 * In the jungle and the swamp, a butcher's shed (7 x 7): open sides behind a rail for the air, posts under a deep
	 * hipped roof, the smoker and a barrel at the back, a chopping block, hooks on chains and a lantern from the beam.
	 */
	static Blueprint butcherShed(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("butcher", 7, 7, 12);
		Palette p = k.p;
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, p.planks());
				boolean edge = x == 0 || x == 6 || z == 0 || z == 6;
				boolean post = (x == 0 || x == 6 || x == 3) && (z == 0 || z == 6 || z == 3);
				if (post && edge) {
					for (int y = 1; y <= 3; y++) {
						s.set(x, y, z, p.log());
					}
				} else if (edge && !(z == 0 && x == 3)) {
					s.set(x, 1, z, p.fence());
				}
			}
		}
		s.set(3, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
		s.hip(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab);
		boolean mirrored = k.chance(0.5);
		s.set(mirrored ? 1 : 5, 1, 5, Buildings.Sketch.facing(Blocks.SMOKER, Direction.NORTH));
		s.set(mirrored ? 5 : 1, 1, 5, Blocks.BARREL.defaultBlockState());
		s.set(3, 1, 4, k.stripped);
		// (Spots) the butcher at the chopping block
		s.spot(3, 1, 3, "butcher", Direction.SOUTH);
		beam(s, k, 1, 5, 3);
		s.set(2, 3, 3, hook());
		s.set(4, 3, 3, hook());
		s.set(3, 3, 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	/**
	 * The herbalist's stall (7 x 5): four posts under an awning in the settlement's colours, the herbalist's table (their
	 * job site) at the back, a counter of slabs across the front with a gate, barrels and pots of herbs and a lantern.
	 */
	static Blueprint herbalistStall(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("herbalist_stall", 7, 5, 6);
		Palette p = k.p;
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 5; z++) {
				s.set(x, 0, z, p.floor());
				s.set(x, 4, z, x % 2 == 0 ? k.wool : k.accentWool);
			}
		}
		for (int[] c : new int[][] {{0, 0}, {6, 0}, {0, 4}, {6, 4}}) {
			for (int y = 1; y <= 3; y++) {
				s.set(c[0], y, c[1], p.log());
			}
		}
		for (int x = 1; x <= 5; x++) {
			s.set(x, 1, 1, x == 3 ? Buildings.Sketch.facing(k.gate, Direction.NORTH) : Buildings.Sketch.top(p.woodSlab()));
		}
		boolean mirrored = k.chance(0.5);
		s.set(3, 1, 3, Herbalists.TABLE.defaultBlockState());
		s.set(mirrored ? 1 : 5, 1, 3, Blocks.BARREL.defaultBlockState());
		s.set(mirrored ? 5 : 1, 1, 3, Blocks.COMPOSTER.defaultBlockState());
		s.set(mirrored ? 2 : 4, 2, 1, k.flowerPot());
		s.set(mirrored ? 4 : 2, 2, 1, k.flowerPot());
		s.set(3, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	// ---- (0.7.483) the healer's infirmary --------------------------------------------------------------------------

	/**
	 * (0.7.483) The healer's infirmary, where a town's cleric works: a brewing stand (their job site, so a cleric who
	 * moves in near it takes the trade), a cauldron of water, infirmary cots along the side walls ({@link InfirmaryCot};
	 * one near a brewing stand treats you as you lie on it), herbs in pots and a lantern. A kingdom's is bigger (11 x 9,
	 * four cots, a lectern for the healer's book) than a village's (9 x 7, two). Each land builds its own:
	 * <ul>
	 * <li>green lands: a timber-framed house under a gable;</li>
	 * <li>the cold: thick stone round a hearth at the back, fur rugs;</li>
	 * <li>the dry: a flat roof behind a parapet, grilles in the windows, pots of herbs and spice;</li>
	 * <li>the wet: half walls and open sides under a deep hipped roof, ferns;</li>
	 * <li>the Blossom land: white plaster between posts, paper windows, a dark tile hipped roof.</li>
	 * </ul>
	 */
	static Blueprint infirmary(Buildings.Kit k) {
		Region region = Region.of(k);
		boolean big = !k.village;
		int w = big ? 11 : 9, d = big ? 9 : 7;
		Buildings.Sketch s = new Buildings.Sketch("infirmary", w, d, 14);
		Palette p = k.p;
		int mid = w / 2;
		switch (region) {
			case COLD -> {
				shell(s, k, w, d, true);
				windows(s, k, w, d, k.pane);
				s.gable(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab, p.wall());
			}
			case DRY -> {
				shell(s, k, w, d, true);
				windows(s, k, w, d, p.fence());
				s.flat(0, w - 1, 0, d - 1, 4, p.wall(), p.slab());
			}
			case WET -> {
				for (int x = 0; x < w; x++) {
					for (int z = 0; z < d; z++) {
						boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
						boolean post = (x == 0 || x == w - 1 || x == mid && z == d - 1) && (z == 0 || z == d - 1) || (x == 0 || x == w - 1) && z == d / 2;
						s.set(x, 0, z, p.planks());
						if (z == 0 && x == mid) {
							// the open doorway, a beam over it
							s.set(x, 3, z, Buildings.Sketch.lying(p.log(), Direction.Axis.X));
						} else if (post) {
							for (int y = 1; y <= 3; y++) {
								s.set(x, y, z, p.log());
							}
						} else if (edge) {
							s.set(x, 1, z, p.wall());
							s.set(x, 2, z, p.fence());
						}
					}
				}
				s.hip(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab);
			}
			case BLOSSOM -> {
				for (int x = 0; x < w; x++) {
					for (int z = 0; z < d; z++) {
						boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
						s.set(x, 0, z, edge ? p.log() : p.planks());
						if (!edge) {
							continue;
						}
						boolean post = x % 2 == 0 && (z == 0 || z == d - 1) || z % 2 == 0 && (x == 0 || x == w - 1);
						for (int y = 1; y <= 3; y++) {
							s.set(x, y, z, post || y == 3 ? p.log() : k.infill);
						}
					}
				}
				BlockState paper = named("white_stained_glass_pane");
				windows(s, k, w, d, paper != null ? paper : k.pane);
				s.hip(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab);
			}
			default -> {
				// a timber frame: logs at the corners and every few blocks, the infill between, a beam along the top
				for (int x = 0; x < w; x++) {
					for (int z = 0; z < d; z++) {
						boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
						s.set(x, 0, z, p.floor());
						if (!edge) {
							continue;
						}
						boolean post = (x == 0 || x == w - 1) && (z == 0 || z == d - 1) || (z == 0 || z == d - 1) && x % 4 == 0
							|| (x == 0 || x == w - 1) && z % 4 == 0;
						for (int y = 1; y <= 3; y++) {
							s.set(x, y, z, post || y == 3 ? p.log() : k.infill);
						}
					}
				}
				windows(s, k, w, d, k.pane);
				s.gable(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab, p.planks());
			}
		}
		if (region != Region.WET) {
			s.door(mid, 1, 0, Direction.NORTH, k.door);
		}
		// the cots along the side walls, heads to the wall
		BlockState cot = Healing.COT != null ? Healing.COT.defaultBlockState() : k.bed;
		int[] rows = big ? new int[] {3, 5} : new int[] {3};
		for (int z : rows) {
			s.bed(2, 1, z, Direction.WEST, cot);
			s.bed(w - 3, 1, z, Direction.EAST, cot);
		}
		// the back: a cauldron of water, the brewing stand, and between them a hearth in the cold, else a table of herbs
		s.set(mid - 2, 1, d - 2, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		s.set(mid + 2, 1, d - 2, Blocks.BREWING_STAND.defaultBlockState());
		if (region == Region.COLD) {
			s.set(mid, 1, d - 2, Blocks.CAMPFIRE.defaultBlockState());
			s.set(mid - 1, 1, d - 2, p.wall());
			s.set(mid + 1, 1, d - 2, p.wall());
			for (int z : rows) {
				s.set(mid, 1, z - 1, carpet("brown_carpet", k));
			}
		} else {
			s.set(mid, 1, d - 2, Buildings.Sketch.top(p.woodSlab()));
			s.set(mid, 2, d - 2, herbs(region, k));
			s.set(mid - 1, 1, d - 2, Blocks.BARREL.defaultBlockState());
		}
		if (big) {
			s.set(w - 2, 1, 1, Buildings.Sketch.facing(Blocks.LECTERN, Direction.WEST));
			s.set(1, 1, 1, Buildings.Sketch.facing(Blocks.CHEST, Direction.EAST));
		}
		// herbs by the door
		s.set(mid - 1, 1, 1, herbs(region, k));
		s.set(mid + 1, 1, 1, herbs(region, k));
		// the light: from a beam under the ridge, or the flat roof
		if (region == Region.DRY) {
			s.set(mid, 3, d / 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		} else {
			for (int z = 1; z < d - 1; z++) {
				s.set(mid, 4, z, Buildings.Sketch.lying(p.log(), Direction.Axis.Z));
			}
			s.set(mid, 3, d / 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		}
		return s.done();
	}

	// ---- the tanner's yard -------------------------------------------------------------------------------------------

	/**
	 * A tannery (7 x 7, {@link TownFitting} builds one in a town with no tanner's house): a shed open to the front for the
	 * smell, a back wall, two cauldrons of water to soak the hides with bark (Jaymo's Kitchen's tanning; the cauldron is the
	 * tanner's job site), a drying rack (Kitchen's where it is loaded, else a fence rail), Kitchen's tanning vat (else a
	 * barrel of bark), a hide on the floor. A kingdom or fiefdom plans one too ({@link Buildings}), downwind where it can. Its roof is the land's: flat in the dry, hipped in the wet and among the cherry trees, a gable elsewhere.
	 */
	static Blueprint tannery(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("tannery", 7, 7, 12);
		Palette p = k.p;
		Region region = Region.of(k);
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, p.floor());
				boolean corner = (x == 0 || x == 6) && (z == 0 || z == 6);
				if (corner) {
					for (int y = 1; y <= 3; y++) {
						s.set(x, y, z, p.log());
					}
				} else if (z == 6) {
					for (int y = 1; y <= 3; y++) {
						s.set(x, y, z, Buildings.Sketch.weathered(p, x, y, z, k.salt));
					}
				} else if (x == 0 || x == 6) {
					s.set(x, 1, z, p.fence());
				}
			}
		}
		switch (region) {
			case DRY -> s.flat(0, 6, 0, 6, 4, p.wall(), p.slab());
			case WET, BLOSSOM -> s.hip(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab);
			default -> s.gable(0, 6, 0, 6, 4, k.roofStairs, k.roofSlab, p.planks());
		}
		BlockState soak = Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3);
		s.set(2, 1, 5, soak);
		s.set(4, 1, 5, soak);
		// (Andy's leather picks) Kitchen's tanning vat in place of the bark barrel, where it's loaded
		BlockState vat = byId("jaymoskitchen:tanning_vat");
		s.set(1, 1, 5, vat != null ? vat : Blocks.BARREL.defaultBlockState());
		BlockState rack = byId("jaymoskitchen:drying_rack");
		if (rack != null) {
			s.set(5, 1, 3, rack);
			s.set(5, 1, 1, rack);
		} else {
			s.set(5, 2, 3, p.fence());
			s.set(5, 1, 3, p.fence());
		}
		BlockState hide = byId("jaymoskitchen:hide_rug");
		s.set(2, 1, 2, hide != null ? hide : carpet("brown_carpet", k));
		s.set(3, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		if (region != Region.DRY) {
			// (under a pitched roof the lantern hangs from a beam; the flat roof holds it itself)
			beam(s, k, 1, 5, 3);
		}
		return s.done();
	}

	/**
	 * A village schoolhouse (9 x 11, distinct from {@link #trainingHall}): a bell by the front door, rows of student
	 * desks and chairs down either side of a central aisle, bookshelves along the walls, and a slate blackboard behind
	 * the teacher's lectern at the far end. Regional roof and walls follow {@link Region#of}.
	 */
	static Blueprint schoolhouse(Buildings.Kit k) {
		Region region = Region.of(k);
		int w = 9, d = 11;
		Buildings.Sketch s = new Buildings.Sketch("schoolhouse", w, d, 12);
		Palette p = k.p;
		boolean stoneWalls = region == Region.COLD || region == Region.DRY;
		for (int x = 0; x < w; x++) {
			for (int z = 1; z < d; z++) {
				boolean edge = x == 0 || x == w - 1 || z == 1 || z == d - 1;
				boolean corner = (x == 0 || x == w - 1) && (z == 1 || z == d - 1);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					BlockState wall = corner ? p.log() : region == Region.BLOSSOM ? k.infill : stoneWalls ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks();
					s.set(x, y, z, wall);
				}
			}
		}
		// front porch stoop with the school bell beside the door
		for (int x = 2; x <= 6; x++) {
			s.set(x, 0, 0, k.road);
		}
		s.set(2, 1, 0, p.fence());
		s.set(2, 2, 0, p.fence());
		s.set(6, 1, 0, p.fence());
		s.set(6, 2, 0, p.fence());
		s.set(2, 3, 0, Buildings.Sketch.wallBell(Direction.SOUTH));
		s.set(6, 3, 0, Blocks.LANTERN.defaultBlockState());
		s.door(4, 1, 1, Direction.NORTH, k.door);
		// tall side windows for daytime reading
		for (int z : new int[] {3, 5, 7}) {
			s.set(0, 2, z, k.pane);
			s.set(w - 1, 2, z, k.pane);
		}
		s.set(2, 2, 1, k.pane);
		s.set(6, 2, 1, k.pane);
		// regional roof
		if (region == Region.DRY) {
			s.flat(0, w - 1, 1, d - 1, 4, p.wall(), p.slab());
		} else if (region == Region.WET) {
			s.hip(0, w - 1, 1, d - 1, 4, k.roofStairs, k.roofSlab);
		} else {
			s.gable(0, w - 1, 1, d - 1, 4, k.roofStairs, k.roofSlab, region == Region.BLOSSOM ? k.infill : stoneWalls ? p.wall() : p.planks());
		}
		// student desks (top slabs) and chairs (stairs facing the teacher at the south end), two columns of three
		for (int z : new int[] {3, 5, 7}) {
			for (int x : new int[] {2, 6}) {
				s.set(x, 1, z, Buildings.Sketch.stair(k.woodStairs, Direction.NORTH));
				s.set(x, 1, z + 1, Buildings.Sketch.top(p.woodSlab()));
			}
		}
		// central runner
		for (int z = 2; z <= 8; z++) {
			s.set(4, 1, z, k.carpet);
		}
		// teacher's lectern, supply chest, bookshelves and slate blackboard along the south wall
		s.set(4, 1, 9, Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH));
		s.set(1, 1, 9, Blocks.BOOKSHELF.defaultBlockState());
		s.set(1, 2, 9, Blocks.BOOKSHELF.defaultBlockState());
		s.set(7, 1, 9, Blocks.BOOKSHELF.defaultBlockState());
		s.set(7, 2, 9, Blocks.BOOKSHELF.defaultBlockState());
		s.set(1, 1, 2, Buildings.Sketch.facing(Blocks.CHEST, Direction.EAST));
		s.set(7, 1, 2, herbs(region, k));
		for (int x = 3; x <= 5; x++) {
			s.set(x, 2, d - 1, Blocks.DEEPSLATE_TILES.defaultBlockState());
		}
		if (region != Region.DRY) {
			beam(s, k, 1, w - 2, 4);
			beam(s, k, 1, w - 2, 8);
		}
		s.set(4, 3, 4, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.set(4, 3, 8, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	/**
	 * An outdoor archery range (9 x 15): a covered shooting pavilion at the north end with a fletching table, arrow
	 * storage and weapon rack, a fenced shooting yard with three clear lanes, and hay-backed target butts against a
	 * timber backstop at the south end.
	 */
	static Blueprint archeryRange(Buildings.Kit k) {
		int w = 9, d = 15;
		Buildings.Sketch s = new Buildings.Sketch("archery_range", w, d, 8);
		Palette p = k.p;
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < d; z++) {
				if (z <= 3) {
					s.set(x, 0, z, p.floor());
				} else if (z >= d - 2) {
					s.set(x, 0, z, k.road);
				} else {
					boolean lane = x == 2 || x == 4 || x == 6;
					s.set(x, 0, z, lane ? k.road : Blocks.GRASS_BLOCK.defaultBlockState());
				}
			}
		}
		// covered shooting pavilion (z = 0..3)
		for (int x : new int[] {0, 4, 8}) {
			for (int y = 1; y <= 3; y++) {
				s.set(x, y, 0, p.log());
				s.set(x, y, 3, p.log());
			}
		}
		for (int x = 0; x < w; x++) {
			for (int z = 0; z <= 3; z++) {
				s.set(x, 4, z, k.roofSlab);
			}
		}
		// firing line rail with gates into the yard
		for (int x = 1; x < w - 1; x++) {
			if (x == 4) {
				continue;
			}
			s.set(x, 1, 3, (x == 2 || x == 6) ? Buildings.Sketch.facing(k.gate, Direction.NORTH) : p.fence());
		}
		s.set(1, 1, 1, Blocks.FLETCHING_TABLE.defaultBlockState());
		s.set(7, 1, 1, Blocks.BARREL.defaultBlockState());
		s.set(7, 1, 2, Buildings.Sketch.facing(Blocks.CHEST, Direction.WEST));
		s.set(1, 3, 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.set(7, 3, 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		BlockState rack = Displays.rack(Direction.SOUTH);
		if (rack != null) {
			s.set(2, 2, 0, rack);
			s.set(6, 2, 0, rack);
		}
		// low side fences along the shooting lanes
		for (int z = 4; z < d - 1; z++) {
			s.set(0, 1, z, p.fence());
			s.set(w - 1, 1, z, p.fence());
			if (z == 8) {
				s.set(0, 2, z, k.light());
				s.set(w - 1, 2, z, k.light());
			}
		}
		// timber backstop behind three target lanes (x = 2, 4, 6)
		for (int x = 0; x < w; x++) {
			boolean post = x == 0 || x == w - 1;
			for (int y = 1; y <= 3; y++) {
				s.set(x, y, d - 1, post ? p.log() : p.planks());
			}
		}
		for (int x : new int[] {2, 4, 6}) {
			s.set(x, 1, d - 2, Blocks.HAY_BLOCK.defaultBlockState());
			s.set(x, 2, d - 2, Blocks.TARGET.defaultBlockState());
		}
		s.set(0, 4, d - 1, Blocks.LANTERN.defaultBlockState());
		s.set(w - 1, 4, d - 1, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}

	/**
	 * A dedicated town library / reading hall (11 x 11, distinct from {@link Library}, the masons' pattern-book
	 * catalogue): lined with bookshelves, reading tables, chairs and two lecterns wired into {@link Research}.
	 */
	static Blueprint townLibrary(Buildings.Kit k) {
		Region region = Region.of(k);
		int w = 11, d = 11;
		Buildings.Sketch s = new Buildings.Sketch("town_library", w, d, 13);
		Palette p = k.p;
		boolean stoneWalls = region == Region.COLD || region == Region.DRY;
		shell(s, k, w, d, stoneWalls);
		if (region == Region.BLOSSOM) {
			for (int x = 1; x < w - 1; x++) {
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, 0, k.infill);
					s.set(x, y, d - 1, k.infill);
				}
			}
			for (int z = 1; z < d - 1; z++) {
				for (int y = 1; y <= 3; y++) {
					s.set(0, y, z, k.infill);
					s.set(w - 1, y, z, k.infill);
				}
			}
		}
		s.door(5, 1, 0, Direction.NORTH, k.door);
		for (int x : new int[] {2, 8}) {
			s.set(x, 2, 0, k.pane);
			s.set(x, 2, d - 1, k.pane);
		}
		for (int z : new int[] {3, 7}) {
			s.set(0, 2, z, k.pane);
			s.set(w - 1, 2, z, k.pane);
		}
		if (region == Region.DRY) {
			s.flat(0, w - 1, 0, d - 1, 4, p.wall(), p.slab());
		} else if (region == Region.WET) {
			s.hip(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab);
		} else {
			s.gable(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofSlab, region == Region.BLOSSOM ? k.infill : stoneWalls ? p.wall() : p.planks());
		}
		// bookshelves along the side and back walls (well above Research.SHELVES)
		for (int z : new int[] {2, 4, 5, 6, 8}) {
			for (int y = 1; y <= 2; y++) {
				s.set(1, y, z, Blocks.BOOKSHELF.defaultBlockState());
				s.set(w - 2, y, z, Blocks.BOOKSHELF.defaultBlockState());
			}
		}
		for (int x : new int[] {2, 3, 4, 6, 7, 8}) {
			for (int y = 1; y <= 2; y++) {
				s.set(x, y, d - 2, Blocks.BOOKSHELF.defaultBlockState());
			}
		}
		// central carpet runner
		for (int z = 1; z <= d - 3; z++) {
			s.set(5, 1, z, k.carpet);
		}
		// two reading tables with chairs on either side
		for (int x : new int[] {3, 7}) {
			s.set(x, 1, 4, Buildings.Sketch.top(p.woodSlab()));
			s.set(x, 1, 5, Buildings.Sketch.top(p.woodSlab()));
			s.set(x, 1, 3, Buildings.Sketch.stair(k.woodStairs, Direction.SOUTH));
			s.set(x, 1, 6, Buildings.Sketch.stair(k.woodStairs, Direction.NORTH));
		}
		// two study lecterns + scroll storage
		s.set(5, 1, 8, Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH));
		s.set(3, 1, 8, Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH));
		s.set(7, 1, 8, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		s.set(1, 1, 1, Blocks.BARREL.defaultBlockState());
		s.set(w - 2, 1, 1, herbs(region, k));
		if (region != Region.DRY) {
			beam(s, k, 1, w - 2, 3);
			beam(s, k, 1, w - 2, 7);
		}
		s.set(5, 3, 3, Buildings.Sketch.hanging(Blocks.LANTERN));
		s.set(5, 3, 7, Buildings.Sketch.hanging(Blocks.LANTERN));
		return s.done();
	}

	/**
	 * A three-storey mage tower (9 x 9, height 18): reagent store on the ground floor, an amethyst-lit arcane study
	 * with an enchanting table and shelves on the second floor, and an open-windowed casting chamber under a spire at
	 * the top, serving {@link CourtWizards}, {@link Spellcraft} and {@link com.jaymoskingdoms.forms.WizardTrials}.
	 */
	static Blueprint mageTower(Buildings.Kit k) {
		Region region = Region.of(k);
		int w = 9, d = 9;
		Buildings.Sketch s = new Buildings.Sketch("mage_tower", w, d, 19);
		Palette p = k.p;
		// tower footprint sits inset by 1 block (x = 1..7, z = 1..7) with stone corner buttresses at y = 1..4
		for (int x = 1; x <= 7; x++) {
			for (int z = 1; z <= 7; z++) {
				boolean edge = x == 1 || x == 7 || z == 1 || z == 7;
				boolean corner = (x == 1 || x == 7) && (z == 1 || z == 7);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					s.set(x, 4, z, p.planks());
					s.set(x, 8, z, p.planks());
					continue;
				}
				for (int y = 1; y <= 12; y++) {
					BlockState wall = corner ? p.trim() : y <= 8 ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : region == Region.BLOSSOM ? k.infill : p.planks();
					s.set(x, y, z, wall);
				}
			}
		}
		// corner buttresses and front step
		for (int[] c : new int[][] {{0, 1}, {8, 1}, {0, 7}, {8, 7}, {1, 0}, {7, 0}, {1, 8}, {7, 8}}) {
			s.set(c[0], 0, c[1], p.wall());
			for (int y = 1; y <= 3; y++) {
				s.set(c[0], y, c[1], p.wall());
			}
			s.set(c[0], 4, c[1], p.slab());
		}
		s.set(4, 0, 0, k.road);
		s.door(4, 1, 1, Direction.NORTH, k.door);
		// interior ladder climbing all three floors on the east wall (leave openings in floors 4 and 8)
		for (int y = 1; y <= 10; y++) {
			s.set(6, y, 2, Buildings.Sketch.facing(Blocks.LADDER, Direction.WEST));
		}
		// narrow tower windows on every storey
		for (int y : new int[] {2, 6, 10}) {
			s.set(1, y, 4, k.pane);
			s.set(7, y, 4, k.pane);
			s.set(4, y, 7, k.pane);
			if (y > 2) {
				s.set(4, y, 1, k.pane);
			}
		}
		// ground floor: reagent storage and alchemy bench
		s.set(2, 1, 6, Blocks.BREWING_STAND.defaultBlockState());
		s.set(3, 1, 6, Blocks.CAULDRON.defaultBlockState());
		s.set(5, 1, 6, Blocks.BARREL.defaultBlockState());
		s.set(6, 1, 6, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		s.set(2, 1, 3, Blocks.BOOKSHELF.defaultBlockState());
		s.set(2, 2, 3, Blocks.BOOKSHELF.defaultBlockState());
		s.set(4, 3, 4, Buildings.Sketch.hanging(Blocks.LANTERN));
		BlockState rack = Displays.rack(Direction.EAST);
		if (rack != null) {
			s.set(2, 2, 5, rack);
		}
		// second floor: arcane study with enchanting table, shelves and amethyst focus
		s.set(4, 5, 4, Blocks.ENCHANTING_TABLE.defaultBlockState());
		for (int x : new int[] {2, 3, 5, 6}) {
			s.set(x, 5, 6, Blocks.BOOKSHELF.defaultBlockState());
			s.set(x, 6, 6, Blocks.BOOKSHELF.defaultBlockState());
		}
		s.set(2, 5, 2, Blocks.AMETHYST_BLOCK.defaultBlockState());
		s.set(4, 5, 6, Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH));
		s.set(4, 7, 4, Buildings.Sketch.hanging(Blocks.LANTERN));
		// third floor: casting chamber with purple/faction carpet and soul lantern focus
		for (int x = 3; x <= 5; x++) {
			for (int z = 3; z <= 5; z++) {
				s.set(x, 9, z, carpet("purple_carpet", k));
			}
		}
		s.set(4, 9, 4, Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH));
		s.set(2, 9, 6, Blocks.AMETHYST_BLOCK.defaultBlockState());
		s.set(6, 9, 6, Blocks.BARREL.defaultBlockState());
		s.set(4, 11, 4, Buildings.Sketch.hanging(Blocks.SOUL_LANTERN));
		// spire roof (or crenellated observatory roof in dry lands)
		if (region == Region.DRY) {
			s.flat(0, 8, 0, 8, 13, p.wall(), p.slab());
		} else {
			s.hip(0, 8, 0, 8, 13, k.roofStairs, k.roofSlab);
			s.set(4, 17, 4, p.fence());
			s.set(4, 18, 4, Blocks.SOUL_LANTERN.defaultBlockState());
		}
		return s.done();
	}

	/**
	 * A full ranch and livestock yard (15 x 13): upgrades the starter {@link Buildings#pen} with two divided fenced
	 * paddocks, double entrance gates, water troughs, and a gabled feed-and-tack barn at the back stocked with hay,
	 * barrels and rancher's gear.
	 */
	static Blueprint ranch(Buildings.Kit k) {
		int w = 15, d = 13;
		Buildings.Sketch s = new Buildings.Sketch("ranch", w, d, 11);
		Palette p = k.p;
		BlockState kerb = k.pick(p.log(), p.wall(), k.stripped);
		// paddock yard (z = 0..8)
		for (int x = 0; x < w; x++) {
			for (int z = 0; z <= 8; z++) {
				boolean edge = x == 0 || x == w - 1 || z == 0 || z == 8;
				s.set(x, 0, z, edge ? kerb : Blocks.GRASS_BLOCK.defaultBlockState());
				if (edge) {
					s.set(x, 1, z, p.fence());
				}
			}
		}
		// double entrance gates on the north fence and a divider fence with an inner gate between the two paddocks
		s.set(7, 0, 0, k.road);
		s.set(6, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
		s.set(7, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
		s.set(8, 1, 0, Buildings.Sketch.facing(k.gate, Direction.NORTH));
		for (int z = 1; z <= 7; z++) {
			s.set(7, 1, z, z == 4 ? Buildings.Sketch.facing(k.gate, Direction.EAST) : p.fence());
		}
		// water troughs and hay in both paddocks
		s.set(2, 0, 6, Blocks.WATER.defaultBlockState());
		s.set(3, 0, 6, Blocks.WATER.defaultBlockState());
		s.set(11, 0, 6, Blocks.WATER.defaultBlockState());
		s.set(12, 0, 6, Blocks.WATER.defaultBlockState());
		s.set(1, 1, 7, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(13, 1, 7, Blocks.HAY_BLOCK.defaultBlockState());
		// corner lantern posts
		for (int[] c : new int[][] {{0, 0}, {w - 1, 0}, {0, 8}, {w - 1, 8}}) {
			s.set(c[0], 2, c[1], p.fence());
			s.set(c[0], 3, c[1], k.light());
		}
		// feed & tack barn along the south back (x = 2..12, z = 8..12)
		for (int x = 2; x <= 12; x++) {
			for (int z = 8; z <= 12; z++) {
				boolean edge = x == 2 || x == 12 || z == 8 || z == 12;
				boolean corner = (x == 2 || x == 12) && (z == 8 || z == 12);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? p.log() : p.planks());
				}
			}
		}
		// barn doors opening into both paddocks
		s.door(4, 1, 8, Direction.NORTH, k.door);
		s.door(10, 1, 8, Direction.NORTH, k.door);
		s.set(7, 2, 8, k.pane);
		s.set(2, 2, 10, k.pane);
		s.set(12, 2, 10, k.pane);
		s.gableX(2, 12, 8, 12, 4, k.roofStairs, k.roofSlab, p.planks());
		// hayloft stacks, feed barrels, tack chest, composter and tool rack inside the barn
		for (int x = 3; x <= 5; x++) {
			s.set(x, 1, 11, Blocks.HAY_BLOCK.defaultBlockState());
			if (x != 4) {
				s.set(x, 2, 11, Blocks.HAY_BLOCK.defaultBlockState());
			}
		}
		s.set(7, 1, 11, Blocks.BARREL.defaultBlockState());
		s.set(8, 1, 11, Blocks.BARREL.defaultBlockState());
		s.set(9, 1, 11, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		s.set(11, 1, 11, Blocks.COMPOSTER.defaultBlockState());
		s.set(11, 1, 9, Blocks.CRAFTING_TABLE.defaultBlockState());
		s.set(7, 3, 10, Buildings.Sketch.hanging(Blocks.LANTERN));
		BlockState rack = Displays.rack(Direction.NORTH);
		if (rack != null) {
			s.set(7, 2, 11, rack);
		}
		return s.done();
	}

	/** Walls round {@code w} x {@code d} at y 1 to 3: logs at the corners, the stonework (weathered) or planks between; the floor inside. */
	static void shell(Buildings.Sketch s, Buildings.Kit k, int w, int d, boolean stone) {
		Palette p = k.p;
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < d; z++) {
				boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
				boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? p.log() : stone ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks());
				}
			}
		}
	}

	/** Windows at head height: one each side by every pair of cots, two in the back wall. */
	private static void windows(Buildings.Sketch s, Buildings.Kit k, int w, int d, BlockState pane) {
		for (int z = 3; z < d - 1; z += 2) {
			s.set(0, 2, z, pane);
			s.set(w - 1, 2, z, pane);
		}
		s.set(2, 2, d - 1, pane);
		s.set(w - 3, 2, d - 1, pane);
	}

	/** A log beam along x from {@code x0} to {@code x1} at y 4 over row {@code z}, to hang things from. */
	private static void beam(Buildings.Sketch s, Buildings.Kit k, int x0, int x1, int z) {
		for (int x = x0; x <= x1; x++) {
			s.set(x, 4, z, Buildings.Sketch.lying(k.p.log(), Direction.Axis.X));
		}
	}

	/** Herbs in a pot: ferns in the wet, a dead bush or cactus in the dry, flowers elsewhere. */
	private static BlockState herbs(Region region, Buildings.Kit k) {
		String pot = switch (region) {
			case WET -> "potted_fern";
			case DRY -> k.chance(0.5) ? "potted_cactus" : "potted_dead_bush";
			case COLD -> "potted_spruce_sapling";
			case BLOSSOM -> "potted_cherry_sapling";
			default -> null;
		};
		BlockState state = pot == null ? null : named(pot);
		return state != null ? state : k.flowerPot();
	}

	/** (0.7.483) Jaymo's Kitchen's meat hook where Kitchen is loaded (carcasses hang on it to bleed), else a chain. */
	static BlockState hook() {
		Block hook = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("jaymoskitchen:meat_hook"));
		return (hook == Blocks.AIR ? Blocks.IRON_CHAIN : hook).defaultBlockState();
	}

	/** A carpet by name, or the settlement's own. */
	static BlockState carpet(String name, Buildings.Kit k) {
		BlockState c = named(name);
		return c != null ? c : k.carpet;
	}

	/** Powers' training post, where Powers is loaded (the belt can be set at it), else a bale of hay. */
	static BlockState trainingPost() {
		Block post = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("jaymospowers:training_post"));
		return (post == Blocks.AIR ? Blocks.HAY_BLOCK : post).defaultBlockState();
	}

	/** Another mod's block by its full id, or null where it isn't loaded. */
	static @Nullable BlockState byId(String id) {
		Block b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(id));
		return b == Blocks.AIR ? null : b.defaultBlockState();
	}

	private static @Nullable BlockState named(String name) {
		Block b = Townscape.named(name);
		return b == null ? null : b.defaultBlockState();
	}
}
