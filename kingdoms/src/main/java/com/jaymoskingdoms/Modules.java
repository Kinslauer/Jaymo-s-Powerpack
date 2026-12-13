package com.jaymoskingdoms;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Buildings drawn by the 5x5 method (Dege, 2026-12-13, from a video on it: "mentally divide your building's footprint into
 * sections of 5x5 blocks", "I put down pillars ... the general outline of my house first", stacking "5x5 cubes on top of each
 * other and next to each other", and "I can easily add extensions on the side"). A building is a grid of cells, a post every
 * {@link #STEP} blocks (so a cell is 5 across counting its posts, and neighbours share a wall line), a storey every
 * {@link #STOREY} blocks (5 tall counting floor and ceiling). It's drawn in the video's order: floors, the posts and beams
 * of the outline, the walls between the posts (windows outside, doorways between rooms), the roof, then each cell's
 * furnishings with the {@link Spots} its people use.
 * <p>
 * Cells of one <em>space</em> are one room (no wall between them, no post in the middle of it); a wall with a doorway in its
 * middle stands between two spaces. A wing (an extension) is cells on the ground with none above: it gets a flat roof of its
 * own. The main roof is a gable over the top storey, its ridge along the longer side.
 */
final class Modules {
	/** Post to post (blocks), and floor to floor. */
	static final int STEP = 4, STOREY = 4;

	/** What a cell holds. */
	enum Room {
		/** Nothing but a lamp: a way in, a landing, a passage. */
		OPEN,
		/** A table and its two stools at the middle. */
		TABLES,
		/** A fire against the outer wall, places to sit by it. */
		HEARTH,
		/** A smoker against the outer wall, a counter and a barrel beside it, the cook's spot before it. */
		KITCHEN,
		/** Barrels along the outer wall, the barkeep's row, the bar with a way round its end. */
		BAR,
		/** The bard's floor: a rug. */
		STAGE,
		/** The chopping block against the outer wall, the smoker and a barrel either side, hooks on chains. */
		BUTCHERY,
		/** A counter toward the rest of its room, the shopkeeper (a butcher) behind it. */
		SHOP,
		/** A bed against the outer wall, a chest beside it. */
		BEDROOM,
		/** A ladder in the corner by the outer wall, up through the floor above. */
		STAIR,
		/** A store room: barrels and a chest. */
		STORE
	}

	/** A building on the grid: each cell's space and room, by storey ({@code null}: no cell). */
	static final class Plan {
		final int cw, cd, storeys;
		private final int[][][] space;
		private final Room[][][] room;
		/** The front door's cell (on the front row, the ground storey). */
		int door;

		Plan(int cw, int cd, int storeys) {
			this.cw = cw;
			this.cd = cd;
			this.storeys = storeys;
			this.space = new int[storeys][cw][cd];
			this.room = new Room[storeys][cw][cd];
		}

		/** Cell {@code cx, cz} of storey {@code st}: in {@code space}, holding {@code r}. */
		Plan cell(int st, int cx, int cz, int space, Room r) {
			this.space[st][cx][cz] = space;
			this.room[st][cx][cz] = r;
			return this;
		}

		Plan door(int cx) {
			this.door = cx;
			return this;
		}

		boolean has(int st, int cx, int cz) {
			return st >= 0 && st < this.storeys && cx >= 0 && cx < this.cw && cz >= 0 && cz < this.cd && this.room[st][cx][cz] != null;
		}

		@Nullable Room room(int st, int cx, int cz) {
			return this.has(st, cx, cz) ? this.room[st][cx][cz] : null;
		}

		int space(int st, int cx, int cz) {
			return this.has(st, cx, cz) ? this.space[st][cx][cz] : -1;
		}

		/** The highest storey with a cell at {@code cx, cz}, or -1. */
		int top(int cx, int cz) {
			for (int st = this.storeys - 1; st >= 0; st--) {
				if (this.has(st, cx, cz)) {
					return st;
				}
			}
			return -1;
		}
	}

	private Modules() {
	}

	/** Draws {@code plan} as building {@code id} in kit {@code k}'s materials, its door facing north. */
	static Blueprint draw(String id, Buildings.Kit k, Plan plan) {
		int w = plan.cw * STEP + 1, d = plan.cd * STEP + 1;
		Buildings.Sketch s = new Buildings.Sketch(id, w, d, plan.storeys * STOREY + Math.max(w, d) / 2 + 4);
		Palette p = k.p;
		// the floors, every storey's
		for (int st = 0; st < plan.storeys; st++) {
			for (int cx = 0; cx < plan.cw; cx++) {
				for (int cz = 0; cz < plan.cd; cz++) {
					if (!plan.has(st, cx, cz)) {
						continue;
					}
					for (int x = cx * STEP; x <= cx * STEP + STEP; x++) {
						for (int z = cz * STEP; z <= cz * STEP + STEP; z++) {
							s.set(x, st * STOREY, z, st == 0 ? p.floor() : p.planks());
						}
					}
				}
			}
		}
		for (int st = 0; st < plan.storeys; st++) {
			int y0 = st * STOREY;
			BlockState outer = st == 0 ? p.wall() : k.infill;
			// the outline first: a post wherever two spaces meet or the outside does
			for (int gx = 0; gx <= plan.cw; gx++) {
				for (int gz = 0; gz <= plan.cd; gz++) {
					if (post(plan, st, gx, gz)) {
						for (int y = y0 + 1; y <= y0 + STOREY - 1; y++) {
							s.set(gx * STEP, y, gz * STEP, p.log());
						}
					}
				}
			}
			// the walls between the posts: outside, windows (and beams along the top); between spaces, a doorway
			for (int cx = 0; cx < plan.cw; cx++) {
				for (int cz = 0; cz < plan.cd; cz++) {
					if (!plan.has(st, cx, cz)) {
						continue;
					}
					for (Direction side : Direction.Plane.HORIZONTAL) {
						int nx = cx + side.getStepX(), nz = cz + side.getStepZ();
						boolean outside = !plan.has(st, nx, nz);
						if (!outside && plan.space(st, nx, nz) == plan.space(st, cx, cz) || !outside && side.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
							// (one room; or between two rooms, drawn once, from the cell to the north or west)
							continue;
						}
						boolean door = st == 0 && side == Direction.NORTH && cz == 0 && cx == plan.door;
						edge(s, k, cx, cz, side, y0, outside ? outer : p.planks(), outside, door);
					}
				}
			}
		}
		// the roofs: a gable over the top storey; a flat roof over a wing
		roofs(s, k, plan);
		// the rooms
		for (int st = 0; st < plan.storeys; st++) {
			for (int cx = 0; cx < plan.cw; cx++) {
				for (int cz = 0; cz < plan.cd; cz++) {
					Room r = plan.room(st, cx, cz);
					if (r != null) {
						furnish(s, k, plan, st, cx, cz, r);
					}
				}
			}
		}
		// the front door last, so nothing stands in it
		s.door(plan.door * STEP + 2, 1, 0, Direction.NORTH, k.door);
		return s.done();
	}

	/** A post at grid point {@code gx, gz} of storey {@code st}: where the cells round it aren't all one space. */
	private static boolean post(Plan plan, int st, int gx, int gz) {
		int first = Integer.MIN_VALUE;
		boolean any = false, mixed = false;
		for (int dx = -1; dx <= 0; dx++) {
			for (int dz = -1; dz <= 0; dz++) {
				int sp = plan.space(st, gx + dx, gz + dz);
				any |= sp >= 0;
				if (first == Integer.MIN_VALUE) {
					first = sp;
				} else if (sp != first) {
					mixed = true;
				}
			}
		}
		return any && mixed;
	}

	/** The wall on side {@code side} of cell {@code cx, cz}, storey floor {@code y0}: three blocks between its posts. */
	private static void edge(Buildings.Sketch s, Buildings.Kit k, int cx, int cz, Direction side, int y0, BlockState wall, boolean outside, boolean door) {
		int mx = cx * STEP + 2, mz = cz * STEP + 2;
		int ex = mx + side.getStepX() * 2, ez = mz + side.getStepZ() * 2;
		Direction along = side.getClockWise();
		for (int i = -1; i <= 1; i++) {
			int x = ex + along.getStepX() * i, z = ez + along.getStepZ() * i;
			for (int y = y0 + 1; y <= y0 + STOREY - 1; y++) {
				boolean middle = i == 0;
				if (middle && (door || !outside) && y <= y0 + 2) {
					// (a doorway: the front door goes in last; between rooms, an open way through)
					continue;
				}
				s.set(x, y, z, middle && outside && y == y0 + 2 ? k.pane : wall);
			}
			if (outside) {
				// (the beam along the top of the outline)
				s.set(x, y0 + STOREY, z, Buildings.Sketch.lying(k.p.log(), along.getAxis()));
			}
		}
	}

	private static void roofs(Buildings.Sketch s, Buildings.Kit k, Plan plan) {
		int top = plan.storeys - 1;
		int x0 = Integer.MAX_VALUE, x1 = -1, z0 = Integer.MAX_VALUE, z1 = -1;
		for (int cx = 0; cx < plan.cw; cx++) {
			for (int cz = 0; cz < plan.cd; cz++) {
				if (plan.has(top, cx, cz)) {
					x0 = Math.min(x0, cx * STEP);
					x1 = Math.max(x1, cx * STEP + STEP);
					z0 = Math.min(z0, cz * STEP);
					z1 = Math.max(z1, cz * STEP + STEP);
				}
			}
		}
		int y = (top + 1) * STOREY;
		if (x1 >= 0) {
			if (x1 - x0 >= z1 - z0) {
				s.gableX(x0, x1, z0, z1, y, k.roofStairs, k.roofSlab, k.infill);
			} else {
				s.gable(x0, x1, z0, z1, y, k.roofStairs, k.roofSlab, k.infill);
			}
		}
		// a wing: its own flat roof over its top
		for (int cx = 0; cx < plan.cw; cx++) {
			for (int cz = 0; cz < plan.cd; cz++) {
				int st = plan.top(cx, cz);
				if (st < 0 || st == top) {
					continue;
				}
				int yr = (st + 1) * STOREY;
				for (int x = cx * STEP; x <= cx * STEP + STEP; x++) {
					for (int z = cz * STEP; z <= cz * STEP + STEP; z++) {
						boolean rim = x == cx * STEP || x == cx * STEP + STEP || z == cz * STEP || z == cz * STEP + STEP;
						if (!rim) {
							s.set(x, yr, z, k.roofSlab);
						}
					}
				}
			}
		}
	}

	/** The side of cell {@code cx, cz} its furnishings go against: an outside wall, not the front door's; null if it has none. */
	private static @Nullable Direction backWall(Plan plan, int st, int cx, int cz) {
		Direction best = null;
		for (Direction side : new Direction[] {Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.NORTH}) {
			boolean outside = !plan.has(st, cx + side.getStepX(), cz + side.getStepZ());
			boolean doorway = st == 0 && side == Direction.NORTH && cz == 0 && cx == plan.door;
			if (outside && !doorway) {
				best = side;
				break;
			}
		}
		return best;
	}

	/** The side toward the rest of its own room (where a shop's customers stand), else null. */
	private static @Nullable Direction intoRoom(Plan plan, int st, int cx, int cz) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (plan.space(st, cx + side.getStepX(), cz + side.getStepZ()) == plan.space(st, cx, cz)) {
				return side;
			}
		}
		return null;
	}

	private static void furnish(Buildings.Sketch s, Buildings.Kit k, Plan plan, int st, int cx, int cz, Room r) {
		int y0 = st * STOREY, y = y0 + 1, mx = cx * STEP + 2, mz = cz * STEP + 2;
		boolean topStorey = plan.top(cx, cz) == st && st == plan.storeys - 1;
		boolean wing = plan.top(cx, cz) == st && st < plan.storeys - 1;
		if (topStorey) {
			// (under the gable there's no ceiling: a tie beam across to hang the lamp and the hooks from)
			for (int x = mx - 1; x <= mx + 1; x++) {
				s.set(x, y0 + STOREY, mz, Buildings.Sketch.lying(k.p.log(), Direction.Axis.X));
			}
		}
		Direction back = backWall(plan, st, cx, cz);
		if (back == null) {
			back = Direction.SOUTH;
		}
		Direction across = back.getClockWise();
		int bx = mx + back.getStepX(), bz = mz + back.getStepZ();
		int ax = across.getStepX(), az = across.getStepZ();
		switch (r) {
			case TABLES -> {
				// (the stools on the axis that has no doorway into the cell)
				boolean ew = !(open(plan, st, cx, cz, Direction.EAST) || open(plan, st, cx, cz, Direction.WEST));
				Buildings.table(s, k, mx, y0 + 1, mz, ew);
			}
			case HEARTH -> {
				s.set(bx, y, bz, Blocks.CAMPFIRE.defaultBlockState());
				s.set(bx + ax, y, bz + az, k.p.wall());
				s.set(bx - ax, y, bz - az, k.p.wall());
				s.set(bx, y + 1, bz, k.p.wall());
				for (int i = -1; i <= 1; i++) {
					s.spot(mx + ax * i, y, mz + az * i, "hearth", back);
				}
			}
			case KITCHEN -> {
				s.set(bx, y, bz, Buildings.Sketch.facing(Blocks.SMOKER, back.getOpposite()));
				s.set(bx + ax, y, bz + az, Blocks.BARREL.defaultBlockState());
				s.set(bx - ax, y, bz - az, Buildings.Sketch.top(k.p.woodSlab()));
				s.spot(mx, y, mz, "cook", back);
			}
			case BAR -> {
				for (int i = -1; i <= 1; i++) {
					s.set(bx + ax * i, y, bz + az * i, Blocks.BARREL.defaultBlockState());
				}
				// (the bar a row in from the barkeep's, open at one end to get behind it)
				int fx = mx - back.getStepX(), fz = mz - back.getStepZ();
				for (int i = -1; i <= 0; i++) {
					s.set(fx + ax * i, y, fz + az * i, Buildings.Sketch.top(k.p.woodSlab()));
				}
				s.spot(mx, y, mz, "barkeep", back.getOpposite());
			}
			case STAGE -> {
				for (int i = -1; i <= 1; i++) {
					s.set(mx + ax * i, y, mz + az * i, k.carpet);
				}
				s.spot(mx, y, mz, "bard", back.getOpposite());
			}
			case BUTCHERY -> {
				s.set(bx, y, bz, k.stripped);
				s.set(bx + ax, y, bz + az, Buildings.Sketch.facing(Blocks.SMOKER, back.getOpposite()));
				s.set(bx - ax, y, bz - az, Blocks.BARREL.defaultBlockState());
				if (topStorey || !wing) {
					s.set(mx + ax, y0 + STOREY - 1, mz + az, JobHalls.hook());
					s.set(mx - ax, y0 + STOREY - 1, mz - az, JobHalls.hook());
				}
				s.spot(mx, y, mz, "butcher", back);
			}
			case SHOP -> {
				// (the counter across the side toward the customers, its far end open to get behind it)
				Direction toThem = intoRoom(plan, st, cx, cz);
				if (toThem == null) {
					toThem = back.getOpposite();
				}
				Direction along = toThem.getClockWise();
				int cxl = mx + toThem.getStepX(), czl = mz + toThem.getStepZ();
				for (int i = -1; i <= 0; i++) {
					s.set(cxl + along.getStepX() * i, y, czl + along.getStepZ() * i, Buildings.Sketch.top(k.p.woodSlab()));
				}
				s.spot(mx, y, mz, "butcher", toThem);
			}
			case BEDROOM -> {
				s.bed(mx, y, mz, back, k.bed);
				s.set(bx + ax, y, bz + az, Buildings.Sketch.facing(Blocks.CHEST, back.getOpposite()));
			}
			case STAIR -> {
				if (plan.has(st + 1, cx, cz)) {
					int lx = bx + ax, lz = bz + az;
					for (int yy = y; yy <= y0 + STOREY; yy++) {
						s.set(lx, yy, lz, Buildings.Sketch.facing(Blocks.LADDER, back.getOpposite()));
					}
				}
			}
			case STORE -> {
				for (int i = -1; i <= 1; i++) {
					s.set(bx + ax * i, y, bz + az * i, Blocks.BARREL.defaultBlockState());
				}
				s.set(bx + ax, y + 1, bz + az, Blocks.BARREL.defaultBlockState());
			}
			case OPEN -> {
			}
		}
		// a lamp in every room, hung from the ceiling (or the tie beam)
		if (r != Room.STAIR) {
			s.set(mx, y0 + STOREY - 1, mz, Buildings.Sketch.hanging(Blocks.LANTERN));
		}
	}

	/** Whether side {@code side} of the cell is open to a neighbour (one room, or a doorway between two). */
	private static boolean open(Plan plan, int st, int cx, int cz, Direction side) {
		boolean door = st == 0 && side == Direction.NORTH && cz == 0 && cx == plan.door;
		return door || plan.has(st, cx + side.getStepX(), cz + side.getStepZ());
	}

	// ---- the buildings ----------------------------------------------------------------------------------------------------

	/**
	 * A tavern by the 5x5 method (13 x 13, two storeys): the taproom across the front and down the middle (tables either side
	 * of the door, the hearth and the bard's floor), the bar and the kitchen behind it, a ladder up to the rooms; upstairs, a
	 * hall with a table and the stores, five bedrooms off it. Sometimes a store-room wing on the east side, under its own roof.
	 */
	static Blueprint tavern(Buildings.Kit k) {
		boolean wing = k.chance(0.5);
		Plan plan = new Plan(wing ? 4 : 3, 3, 2).door(1);
		// the ground storey: space 1 the taproom, 2 the kitchen, 3 the store
		plan.cell(0, 0, 0, 1, Room.TABLES).cell(0, 1, 0, 1, Room.OPEN).cell(0, 2, 0, 1, Room.TABLES);
		plan.cell(0, 0, 1, 1, Room.HEARTH).cell(0, 1, 1, 1, Room.STAGE).cell(0, 2, 1, 1, Room.TABLES);
		plan.cell(0, 0, 2, 2, Room.KITCHEN).cell(0, 1, 2, 1, Room.BAR).cell(0, 2, 2, 1, Room.STAIR);
		// upstairs: a hall down the middle (a table, the stores, the landing over the ladder), a bedroom either side of it
		plan.cell(1, 1, 0, 20, Room.OPEN).cell(1, 1, 1, 20, Room.TABLES).cell(1, 1, 2, 20, Room.STORE).cell(1, 2, 2, 20, Room.OPEN);
		plan.cell(1, 0, 0, 10, Room.BEDROOM).cell(1, 0, 1, 11, Room.BEDROOM).cell(1, 0, 2, 12, Room.BEDROOM);
		plan.cell(1, 2, 0, 13, Room.BEDROOM).cell(1, 2, 1, 14, Room.BEDROOM);
		if (wing) {
			plan.cell(0, 3, 1, 3, Room.STORE).cell(0, 3, 2, 3, Room.STORE);
		}
		return draw("tavern", k, plan);
	}

	/**
	 * A butcher's house by the 5x5 method (9 x 9): the shop at the front (the counter, the door), the butchery behind it (the
	 * block, the smoker, hooks), the butcher's bedroom. Sometimes a smoke-room wing on the east side.
	 */
	static Blueprint butcher(Buildings.Kit k) {
		boolean wing = k.chance(0.5);
		Plan plan = new Plan(wing ? 3 : 2, 2, 2).door(1);
		// the ground storey: space 1 the shop and the stair, 2 the butchery, 3 the smoke room
		plan.cell(0, 0, 0, 1, Room.SHOP).cell(0, 1, 0, 1, Room.OPEN);
		plan.cell(0, 0, 1, 2, Room.BUTCHERY).cell(0, 1, 1, 1, Room.STAIR);
		// upstairs: the butcher's bedroom and a store, the landing over the ladder
		plan.cell(1, 0, 0, 10, Room.BEDROOM).cell(1, 1, 0, 11, Room.STORE);
		plan.cell(1, 0, 1, 12, Room.BEDROOM).cell(1, 1, 1, 13, Room.OPEN);
		if (wing) {
			plan.cell(0, 2, 1, 3, Room.KITCHEN);
		}
		return draw("butcher", k, plan);
	}

	// ---- in the catalogue -------------------------------------------------------------------------------------------------

	/** A variant marked for a 5x5 building (its top bits, like {@link CtovHalls#MARK}). */
	static final long MARK = 0x5A5AL << 48;
	/** One try in this many of an entry here is drawn by the 5x5 method (the rest stay as they were). */
	static final int SHARE = 2;
	/** The catalogue entries the 5x5 method draws (alongside the older designs, Dege: "mix both"). */
	static final Map<String, Buildings.Design> DESIGNS = Map.of("tavern", Modules::tavern, "butcher", Modules::butcher);

	/** {@code variant} marked for the 5x5 method one try in {@link #SHARE}, if {@code entry} is one it draws and nobody else marked it. */
	static long tag(String entry, long variant, int attempt) {
		if (!DESIGNS.containsKey(entry) || CtovHalls.marked(variant) || DntBuildings.marked(variant) || Library.marked(variant)) {
			return variant;
		}
		long mix = variant ^ variant >>> 27 ^ (long)attempt * 0xD6E8FEB86659FD93L;
		return Math.floorMod(mix ^ mix >>> 31, SHARE) == 0 ? variant & ~CtovHalls.MARK_BITS | MARK : variant;
	}

	static boolean marked(long variant) {
		return (variant & CtovHalls.MARK_BITS) == MARK;
	}

	/** {@code entry} drawn by the 5x5 method if {@code variant} is marked for it, else null. */
	static @Nullable Blueprint draw(ServerLevel level, Faction f, long variant, String entry) {
		Buildings.Design design = DESIGNS.get(entry);
		if (design == null || !marked(variant)) {
			return null;
		}
		Buildings.Kit k = Buildings.Kit.of(level, f, variant, variant);
		// (among the cherry trees the tavern stays a tea house)
		return k.blossom && !k.classic ? null : design.draw(k);
	}
}
