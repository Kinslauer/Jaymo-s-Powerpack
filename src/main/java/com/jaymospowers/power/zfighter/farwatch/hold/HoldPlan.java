package com.jaymospowers.power.zfighter.farwatch.hold;

import java.lang.ref.SoftReference;

/**
 * The plan of the Farwatch's hold (Andy, 2026-12-30: "I want a very large facility like the TVA"; his picks: black stone, walnut and brass, a keep on
 * top and more hanging under, and nine rooms): what's where, as {@link Stuff}, with nothing of the game's in it. {@link HoldLand} lays it as blocks,
 * and whoever lives there asks it where their places are.
 * <p>
 * It's a rock with a keep standing out of it. A bay in the north end is open to the dark; behind it is the Long Hall, where they keep the papers;
 * then the Well, a round shaft with a ledge every {@link #STOREY} blocks and the round table on a platform in the middle of it. Off the Well:
 * <ul>
 * <li>west, the archive; east, the Patrol's hall, with their bunks; south, the hall of doors;</li>
 * <li>lower down, the cells and the hearing room, and at the bottom the Snuffers' floor;</li>
 * <li>higher up, the workshop, the sick bay, and the way to the garden.</li>
 * </ul>
 * Two stairs and two lifts beside the Well run from the training floor, under all of it, to the keep.
 * <p>
 * x is west to east, z north to south, y up; (0, 0, 0) is the floor under the middle of the table, and somebody standing on a floor at y has their feet
 * at y + 1.
 */
public final class HoldPlan {
	/** What a block is, before it's a block. Those with a way ({@link #way}) come in fours: north, east, south, west. */
	public enum Stuff {
		AIR, ROCK, WALL, PILLAR, FLOOR, RUNNER, CEILING, BRASS, LAMP, WINDOW, GLASS, RAIL, SHELF, DRAWERS, DESK, PLANKS, BARS, DOOR_GLASS, DOOR_LIGHT, CORE, CANDLE, CHAIN,
		LANTERN, HANGING, LEAVES, TRUNK, GRASS, FLOWER, STAR, STEP, POST, COUNTER, PAD, BARREL, BELL, FURNACE, SMOKER, ANVIL, SMITHING, CRAFTING, CAULDRON, MAT, TARGET, WATER_JAR,
		SEAT_N, SEAT_E, SEAT_S, SEAT_W, STAIR_N, STAIR_E, STAIR_S, STAIR_W, HEAD_N, HEAD_E, HEAD_S, HEAD_W, FOOT_N, FOOT_E, FOOT_S, FOOT_W, BOARD_N, BOARD_E, BOARD_S, BOARD_W,
		LECTERN_N, LECTERN_E, LECTERN_S, LECTERN_W;

		private static final Stuff[] ALL = values();

		static Stuff of(byte at) {
			return ALL[at];
		}

		/** The one of its four that goes {@code way} (0 north, 1 east, 2 south, 3 west). */
		Stuff turned(int way) {
			return ALL[this.ordinal() + (way & 3)];
		}

		/** Which way it goes, or -1 for what has none. */
		public int way() {
			return this.ordinal() < SEAT_N.ordinal() ? -1 : (this.ordinal() - SEAT_N.ordinal()) % 4;
		}
	}

	/** A place to stand: the middle of a floor, feet at {@code y}, looking {@code yaw} (degrees, as the game has them). */
	public record Spot(double x, double y, double z, float yaw) {
	}

	/** How far the plan reaches from the middle. */
	public static final int X = 134, LOW = -124, HIGH = 146, Z = 180;
	private static final int WIDE = X * 2 + 1, LONG = Z * 2 + 1, TALL = HIGH - LOW + 1;
	/** The rock's half width, half height and half length. */
	private static final double ROCK_X = 122.0, ROCK_Y = 74.0, ROCK_Z = 164.0;

	/** From one ledge of the Well to the next. */
	public static final int STOREY = 9;
	/** The Well: its half width, its floor, its highest ledge, and where its dome begins. */
	public static final int WELL = 32, WELL_FLOOR = -54, WELL_TOP = 36, DOME = 41;
	/** The training floor, at the foot of the stairs, and the keep's ground floor at the head of them. */
	public static final int TRAINING = -72, KEEP = 72, KEEP_ROOMS = 83, KEEP_OWN = 91, KEEP_LOOKOUT = 99;
	private static final int KEEP_WIDE = 21, SKIRT = 47;
	/** The Snuffers' lookout, in the undercroft. */
	public static final int UNDERCROFT = -90;
	/** How far off the middle the two lifts and the two stairs are, both ways. */
	public static final int LIFT = 26, STAIRS = 28;
	/** The bay, front to back, and its half width and height. */
	static final int BAY_FRONT = -178, BAY_BACK = -118, BAY_WIDE = 30, BAY_HIGH = 26;
	/** The Long Hall: its two ends, half the middle of it, and where its offices' fronts are. */
	static final int HALL_FRONT = -112, HALL_BACK = -34, HALL_WIDE = 15, OFFICES = 25;
	/** The archive: its west and east ends, half its width, its floor, and from one tier to the next. */
	static final int ARCHIVE_WEST = -108, ARCHIVE_EAST = -38, ARCHIVE_WIDE = 23, ARCHIVE_FLOOR = -9, TIER = 7;
	/** The Patrol's hall and the cells under it: both ends, and half their widths. */
	static final int PATROL_WEST = 38, PATROL_EAST = 106, PATROL_WIDE = 17, BUNK_ROOM = 7, CELLS_EAST = 102, CELLS_WIDE = 15, CELL = 6;
	public static final int CELLS_FLOOR = -36;
	/** The hall of doors: both ends, half its width, its height, and from one door to the next. */
	static final int DOORS_FRONT = 36, DOORS_BACK = 126, DOORS_WIDE = 11, DOORS_HIGH = 17, DOORS_FIRST = 44, DOORS_NEXT = 11;
	/** How many doors there are down each side of it. */
	public static final int DOORS_SIDE = 7;
	/** The hearing room: its middle, floor and half width. */
	public static final int HEARING_Z = -72, HEARING_FLOOR = -36;
	private static final int HEARING_WIDE = 21;
	/** The garden: its middle, floor and half width. */
	public static final int GARDEN_Z = 84, GARDEN_FLOOR = 54;
	private static final int GARDEN_WIDE = 27;
	/** The sick bay and the workshop, off the same ledge. */
	public static final int UPPER = 27;
	/** The case room, off the end of the Long Hall. */
	public static final int CASES_WEST = 33, CASES_EAST = 49, CASES_Z = -44, CASES_WIDE = 8;
	/** How many have a place at the table. */
	private static final double SEATS_OFF = 6.0, LAMPS_OFF = 10.8;

	static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
	private static SoftReference<HoldPlan> made = new SoftReference<>(null);
	private static int madeFor;

	private final byte[] what = new byte[WIDE * LONG * TALL];

	private HoldPlan() {
	}

	/** The plan, with {@code places} at the table. It takes a second or so to draw up the first time: not for the server's own thread. */
	public static synchronized HoldPlan of(int places) {
		HoldPlan plan = made.get();
		if (plan == null || madeFor != places) {
			plan = new HoldPlan();
			plan.draw(places);
			made = new SoftReference<>(plan);
			madeFor = places;
		}
		return plan;
	}

	public static boolean within(int x, int y, int z) {
		return x >= -X && x <= X && y >= LOW && y <= HIGH && z >= -Z && z <= Z;
	}

	private static int index(int x, int y, int z) {
		return ((y - LOW) * LONG + z + Z) * WIDE + x + X;
	}

	/** What's at (x, y, z). */
	public Stuff at(int x, int y, int z) {
		return within(x, y, z) ? Stuff.of(this.what[index(x, y, z)]) : Stuff.AIR;
	}

	// ---------------------------------------------------------------- places

	/** Where somebody let in comes out: at the back of the bay, looking up the Long Hall. */
	public static Spot door() {
		return new Spot(0.5, 1.0, -127.5, 0.0F);
	}

	/** The middle of the {@code i}th of the bay's four pads, on the floor. */
	public static Spot pad(int i) {
		return new Spot((i % 2 == 0 ? -17 : 17) + 0.5, 1.0, (i < 2 ? -138 : -158) + 0.5, 0.0F);
	}

	/** Which way the {@code i}th place of {@code places} looks out from the middle (radians, from north round by east); nobody sits square to a bridge. */
	public static double place(int i, int places) {
		return Math.PI * 2.0 * (i + 0.5) / places;
	}

	/** The seat of the {@code i}th place: {x, z}, on the table's floor. */
	public static int[] seat(int i, int places) {
		double a = place(i, places);
		return new int[] {(int) Math.round(Math.sin(a) * SEATS_OFF), (int) Math.round(-Math.cos(a) * SEATS_OFF)};
	}

	/** The post of the {@code i}th place's lamp: {x, z}; it's {@link #LAMP_UP} over the floor. */
	public static int[] lamp(int i, int places) {
		double a = place(i, places);
		int x = (int) Math.round(Math.sin(a) * LAMPS_OFF), z = (int) Math.round(-Math.cos(a) * LAMPS_OFF);
		// (clear of the bridges)
		if (Math.abs(x) <= 3) {
			x = x < 0 ? -4 : 4;
		}
		if (Math.abs(z) <= 3) {
			z = z < 0 ? -4 : 4;
		}
		return new int[] {x, z};
	}

	public static final int LAMP_UP = 5;

	/** The {@code i}th cell (from the door, on both sides, then a tier up): inside it, looking out. */
	public static Spot cell(int i) {
		int row = (CELLS_EAST - PATROL_WEST) / CELL - 1, at = i / 2 % row, tier = i / 2 / row % 3, side = i % 2 == 0 ? 1 : -1;
		return new Spot(PATROL_WEST + at * CELL + 3.5, CELLS_FLOOR + tier * TIER + 1.0, side * 11 + 0.5, side > 0 ? 180.0F : 0.0F);
	}

	/** How many cells there are. */
	public static int cells() {
		return ((CELLS_EAST - PATROL_WEST) / CELL - 1) * 6;
	}

	/** Beside the {@code i}th of four bunks in the room with the window on the sun, looking out of it. */
	public static Spot bunk(int i) {
		return new Spot(102.5 + i / 2, 1.0, (i % 2 == 0 ? 20 : 24) + 0.5, -90.0F);
	}

	/** The middle of that room. */
	public static Spot bunks() {
		return new Spot(103.0, 1.0, 22.5, -90.0F);
	}

	/** The {@code i}th door of the hall of doors (even ones on the west side): in front of it, looking at it. */
	public static Spot way(int i) {
		int side = i % 2 == 0 ? -1 : 1;
		return new Spot(side * (DOORS_WIDE - 2) + 0.5, 1.0, DOORS_FIRST + i / 2 * DOORS_NEXT + 0.5, side < 0 ? 90.0F : -90.0F);
	}

	/** The lamps in the Well's wall, one for every world: {x, y, z} each, round the ledge the table's bridges come to, then the ledges over it, then those under it. */
	public java.util.List<int[]> niches() {
		java.util.List<int[]> lamps = new java.util.ArrayList<>();
		for (int up = 0; up < WELL_TOP - WELL_FLOOR; up += STOREY) {
			int y = up <= WELL_TOP ? up : WELL_TOP - up;
			for (int i = 0; i < 60; i += 2) {
				int[] at = niche(i, y + 3);
				if (i % 5 != 0 && at(at[0], at[1], at[2]) == Stuff.LAMP) {
					lamps.add(at);
				}
			}
		}
		return java.util.List.copyOf(lamps);
	}

	/** The {@code i}th of sixty places round the Well's wall, at {@code y}. */
	private static int[] niche(int i, int y) {
		double a = Math.toRadians(i * 6);
		return new int[] {(int) Math.round(Math.sin(a) * (WELL + 0.6)), y, (int) Math.round(-Math.cos(a) * (WELL + 0.6))};
	}

	/** Where to stand to look at the lamp {@code niche}, on its ledge. */
	public static Spot before(int[] niche) {
		double d = Math.sqrt(niche[0] * niche[0] + niche[2] * niche[2]), in = (d - 2.6) / d;
		return new Spot(Math.floor(niche[0] * in) + 0.5, niche[1] - 2.0, Math.floor(niche[2] * in) + 0.5, (float) Math.toDegrees(Math.atan2(-niche[0], niche[2])));
	}

	/** Every floor the stairs and the lifts stop at, lowest first. */
	public static int[] floors() {
		int[] floors = new int[(WELL_TOP - WELL_FLOOR) / STOREY + 3];
		floors[0] = TRAINING;
		for (int i = 1; i < floors.length - 1; i++) {
			floors[i] = WELL_FLOOR + (i - 1) * STOREY;
		}
		floors[floors.length - 1] = KEEP;
		return floors;
	}

	/** The {@code i}th player's own room in the keep: just inside its door, looking in. */
	public static Spot own(int i) {
		int sx = i == 0 || i == 3 ? 1 : -1, sz = i < 2 ? -1 : 1;
		return new Spot(sx * 11 + 0.5, KEEP_ROOMS + 1.0, sz * 5 + 0.5, sz < 0 ? 180.0F : 0.0F);
	}

	// ---------------------------------------------------------------- drawing

	private void set(int x, int y, int z, Stuff stuff) {
		if (within(x, y, z)) {
			this.what[index(x, y, z)] = (byte) stuff.ordinal();
		}
	}

	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Stuff stuff) {
		for (int y = y0; y <= y1; y++) {
			for (int z = z0; z <= z1; z++) {
				for (int x = x0; x <= x1; x++) {
					set(x, y, z, stuff);
				}
			}
		}
	}

	/** Walls a block thick, a floor and a ceiling, round nothing. */
	private void room(int x0, int y0, int z0, int x1, int y1, int z1, Stuff floor) {
		fill(x0, y0, z0, x1, y1, z1, Stuff.WALL);
		fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, Stuff.AIR);
		fill(x0 + 1, y0, z0 + 1, x1 - 1, y0, z1 - 1, floor);
		fill(x0 + 1, y1, z0 + 1, x1 - 1, y1, z1 - 1, Stuff.CEILING);
	}

	/** A round lamp of half width {@code r}, brass round its edge, on a chain from {@code top}. */
	private void lamp(int x, int y, int z, int r, int top) {
		for (int i = -r; i <= r; i++) {
			for (int k = -r; k <= r; k++) {
				int q = i * i + k * k;
				if (q <= r * r + 1) {
					set(x + i, y, z + k, q >= (r - 1) * (r - 1) + 1 ? Stuff.BRASS : Stuff.LAMP);
				}
			}
		}
		for (int up = y + 1; up < top; up++) {
			set(x, up, z, Stuff.CHAIN);
		}
	}

	private static double round(int x, int z) {
		return Math.sqrt(x * x + z * z);
	}

	/** Degrees from north round by east, 0 to 360. */
	private static double bearing(int x, int z) {
		double a = Math.toDegrees(Math.atan2(x, -z));
		return a < 0.0 ? a + 360.0 : a;
	}

	private void draw(int places) {
		rock();
		towers();
		keep();
		undercroft();
		bay();
		longHall();
		caseRoom();
		well(places);
		archive();
		cells0();
		hearing();
		doors();
		patrol();
		upper();
		garden();
		stairs(-STAIRS, -STAIRS, 1);
		stairs(STAIRS, STAIRS, -1);
		lift(LIFT, -LIFT);
		lift(-LIFT, LIFT);
	}

	/** The rock, lumpy, with rows of lit windows where there's somebody behind them. */
	private void rock() {
		for (int y = -96; y <= 96; y++) {
			double up = y * y / (ROCK_Y * ROCK_Y);
			for (int z = -Z; z <= Z; z++) {
				double along = up + z * z / (ROCK_Z * ROCK_Z) + 0.08 * Math.sin(z * 0.085 - 0.6) + 0.048 * Math.sin(z * 0.23 + y * 0.19);
				if (along > 1.2) {
					continue;
				}
				for (int x = -X; x <= X; x++) {
					double here = along + x * x / (ROCK_X * ROCK_X);
					if (here > 1.25 || here > 0.7 && here + 0.072 * Math.sin(x * 0.11 + 1.3) + 0.072 * Math.sin(y * 0.16 + x * 0.05) + 0.04 * Math.sin(x * 0.31 + z * 0.17) >= 1.0) {
						continue;
					}
					set(x, y, z, Stuff.ROCK);
				}
			}
		}
		for (int band = -40; band <= 40; band += 10) {
			for (int a = 0; a < 720; a++) {
				if (a / 2 % 14 > 8 || Math.abs(Math.sin(a * 0.05 + band)) < 0.25) {
					continue;
				}
				double r = Math.toRadians(a / 2.0), sx = Math.sin(r), sz = -Math.cos(r);
				for (double d = 190.0; d > 40.0; d -= 0.5) {
					int x = (int) Math.round(sx * d), z = (int) Math.round(sz * d);
					if (at(x, band, z) == Stuff.ROCK) {
						if (z < -130 && Math.abs(x) < 36) {
							break;
						}
						for (int h = 0; h < 3; h++) {
							set(x, band + h, z, a % 6 < 1 ? Stuff.PILLAR : Stuff.WINDOW);
						}
						break;
					}
				}
			}
		}
	}

	/** A round tower at (x, z), {@code r} wide each way, from {@code from} up (or down) to {@code to}, and a pointed cap {@code cap} high. */
	private void tower(int x, int z, int r, int from, int to, int cap) {
		int step = to > from ? 1 : -1;
		for (int y = from; y != to; y += step) {
			boolean band = Math.floorMod(y, 14) == 0;
			for (int i = -r - 1; i <= r + 1; i++) {
				for (int k = -r - 1; k <= r + 1; k++) {
					double q = round(i, k);
					if (q > r + 0.4 && !(band && q <= r + 1.4)) {
						continue;
					}
					int a = (int) bearing(i, k), storey = Math.floorMod(y, 7);
					boolean pane = a / 18 % 2 == 0;
					set(x + i, y, z + k, band ? Stuff.BRASS : q > r - 0.8 && pane && storey >= 2 && storey <= 4 && Math.floorMod(a / 18 * 7 + Math.floorDiv(y, 7) * 31, 11) > 2 ? Stuff.WINDOW
						: pane ? Stuff.WALL : Stuff.PILLAR);
				}
			}
		}
		cap(x, to, z, r + 1, cap, step);
	}

	private void cap(int x, int y, int z, int r, int high, int step) {
		for (int j = 0; j < high; j++) {
			double w = r * (1.0 - j / (double) high);
			for (int i = -r; i <= r; i++) {
				for (int k = -r; k <= r; k++) {
					if (round(i, k) <= w) {
						set(x + i, y + step * j, z + k, j % 5 == 0 ? Stuff.BRASS : Stuff.WALL);
					}
				}
			}
		}
		set(x, y + step * high, z, Stuff.LAMP);
	}

	/** The towers nobody has the stairs to. */
	private void towers() {
		tower(-57, -8, 10, 30, 104, 20);
		tower(58, -4, 11, 30, 96, 18);
		tower(-26, -76, 9, 30, 92, 20);
		tower(33, -80, 8, 30, 78, 18);
		tower(-62, 34, 9, 20, 76, 18);
		tower(64, 38, 10, 20, 72, 16);
		tower(0, -112, 7, 32, 76, 16);
		tower(-42, -52, 8, -40, -80, 20);
		tower(44, -58, 9, -46, -74, 20);
		tower(40, 34, 7, -30, -80, 18);
		tower(-20, -100, 6, -20, -70, 16);
		tower(-44, 30, 6, -30, -74, 14);
	}

	/** A round shell from {@code y0} to {@code y1}, lit panes in it every storey, with {@code floor} for a floor, and nothing inside. */
	private void drum(int r, int y0, int y1, Stuff floor) {
		for (int y = y0; y <= y1; y++) {
			for (int x = -r - 1; x <= r + 1; x++) {
				for (int z = -r - 1; z <= r + 1; z++) {
					double q = round(x, z);
					if (q > r + 0.4) {
						if (q <= r + 1.4 && (y == y0 || y == y1)) {
							set(x, y, z, Stuff.BRASS);
						}
						continue;
					}
					if (q <= r - 0.8) {
						set(x, y, z, y == y0 ? floor : y == y1 ? Stuff.CEILING : Stuff.AIR);
						continue;
					}
					int a = (int) bearing(x, z);
					boolean pane = a / 18 % 2 == 0 && y - y0 >= 3 && y - y0 <= 5;
					set(x, y, z, y == y0 || y == y1 ? Stuff.BRASS : pane ? Stuff.GLASS : a / 18 % 2 == 0 ? Stuff.WALL : Stuff.PILLAR);
				}
			}
		}
	}

	/**
	 * The keep: a broad round foot the stairs come up into, and a tower on it. In the foot, a hall with a fire for whoever's off watch; over that
	 * four rooms for players ({@link #own}), then the Farwatch's own, then a lookout.
	 */
	private void keep() {
		// (what it stands on)
		for (int y = 56; y < KEEP; y++) {
			for (int x = -SKIRT; x <= SKIRT; x++) {
				for (int z = -SKIRT; z <= SKIRT; z++) {
					if (round(x, z) <= SKIRT && at(x, y, z) == Stuff.AIR) {
						set(x, y, z, Math.floorMod(y, 14) == 0 ? Stuff.BRASS : Stuff.WALL);
					}
				}
			}
		}
		drum(SKIRT, KEEP, KEEP_ROOMS - 1, Stuff.FLOOR);
		for (int x = -SKIRT - 1; x <= SKIRT + 1; x++) {
			for (int z = -SKIRT - 1; z <= SKIRT + 1; z++) {
				double q = round(x, z);
				if (q > SKIRT - 0.8 && q <= SKIRT + 0.4) {
					set(x, KEEP_ROOMS, z, Stuff.WALL);
					if ((int) bearing(x, z) / 6 % 2 == 0) {
						set(x, KEEP_ROOMS + 1, z, Stuff.WALL);
					}
				}
			}
		}
		drum(KEEP_WIDE, KEEP_ROOMS, KEEP_OWN - 1, Stuff.PLANKS);
		drum(KEEP_WIDE, KEEP_OWN, KEEP_LOOKOUT - 1, Stuff.PLANKS);
		drum(KEEP_WIDE, KEEP_LOOKOUT, 109, Stuff.FLOOR);
		cap(0, 110, 0, KEEP_WIDE + 2, 26, 1);
		commons();
		for (int i = 0; i < 4; i++) {
			own(i, KEEP_ROOMS);
			own(i, KEEP_OWN);
		}
		// (the lookout: a glass every eighth, and somewhere to sit)
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 4.0 * i + 0.4;
			int x = (int) Math.round(Math.sin(a) * 14.0), z = (int) Math.round(-Math.cos(a) * 14.0);
			set(x, KEEP_LOOKOUT + 1, z, Stuff.POST);
			set(x, KEEP_LOOKOUT + 2, z, Stuff.LANTERN);
		}
		spiral(KEEP, KEEP_ROOMS, 0);
		spiral(KEEP_ROOMS, KEEP_OWN, 0);
		spiral(KEEP_OWN, KEEP_LOOKOUT, 0);
	}

	/** The keep's ground floor: pillars round it, a table and shelves, a kitchen, and lamps. */
	private void commons() {
		int f = KEEP + 1, top = KEEP_ROOMS - 1;
		for (int i = 0; i < 16; i++) {
			double a = Math.PI / 8.0 * (i + 0.5);
			int x = (int) Math.round(Math.sin(a) * 21.0), z = (int) Math.round(-Math.cos(a) * 21.0);
			fill(x, f, z, x + 1, top - 1, z + 1, Stuff.PILLAR);
			lamp((int) Math.round(Math.sin(a) * 31.0), top - 4, (int) Math.round(-Math.cos(a) * 31.0), 1, top);
			for (double off : new double[] {-0.1, 0.1}) {
				lamp((int) Math.round(Math.sin(a + off) * 40.0), top - 4, (int) Math.round(-Math.cos(a + off) * 40.0), 1, top);
			}
			set((int) Math.round(Math.sin(a) * 17.0), top - 1, (int) Math.round(-Math.cos(a) * 17.0), Stuff.HANGING);
			set((int) Math.round(Math.sin(a) * 25.0), top - 1, (int) Math.round(-Math.cos(a) * 25.0), Stuff.HANGING);
			if (i % 2 == 0) {
				lamp((int) Math.round(Math.sin(a) * 13.0), top - 4, (int) Math.round(-Math.cos(a) * 13.0), 1, top);
			}
		}
		for (int s : new int[] {-1, 1}) {
			// long tables east and west, and shelves behind them
			for (int z = -8; z <= 8; z++) {
				set(s * 13, f, z, Stuff.DESK);
				if (z % 2 == 0) {
					set(s * 14, f, z, Stuff.SEAT_N.turned(s > 0 ? 1 : 3));
					set(s * 12, f, z, Stuff.SEAT_N.turned(s > 0 ? 3 : 1));
				}
				if (z % 4 == 0) {
					set(s * 13, f + 1, z, Stuff.CANDLE);
				}
				if (Math.abs(z) > 2) {
					for (int h = 0; h < 4; h++) {
						set(s * 37, f + h, z, Stuff.SHELF);
					}
				}
			}
		}
		for (int x = -4; x <= 4; x++) {
			set(x, f, 36, x % 4 == 0 ? Stuff.SMOKER : x % 2 == 0 ? Stuff.BARREL : Stuff.CRAFTING);
			set(x, f, 33, Stuff.DESK);
		}
		set(6, f, 36, Stuff.CAULDRON);
		for (int x = -8; x <= 8; x += 4) {
			for (int z = 24; z <= 29; z++) {
				set(x, KEEP, z, Stuff.PLANKS);
			}
		}
	}

	/** One of a floor of the keep's four rooms: walls between them and a landing in the middle, a bed, a desk, shelves, and a barrel for their things. */
	private void own(int i, int y) {
		int sx = i == 0 || i == 3 ? 1 : -1, sz = i < 2 ? -1 : 1, top = 7;
		for (int h = 1; h < top; h++) {
			for (int d = 3; d <= KEEP_WIDE - 1; d++) {
				// (each pair of walls leaves a way in from the stair, two wide each side of the middle)
				if (round(d, 3) < KEEP_WIDE - 0.8) {
					boolean door = (d == 11 || d == 12) && h <= 3;
					set(sx * d, y + h, sz * 3, d < 6 ? Stuff.AIR : door ? Stuff.AIR : h == top - 1 ? Stuff.BRASS : Stuff.WALL);
				}
			}
		}
		for (int h = 1; h < top; h++) {
			for (int d = 4; d <= KEEP_WIDE; d++) {
				if (round(6, d) < KEEP_WIDE - 0.8) {
					set(sx * 6, y + h, sz * d, Stuff.WALL);
				}
				if (d <= 6) {
					set(0, y + h, sz * d, Stuff.AIR);
				}
			}
			// (nobody's room is behind the stair, north and south: a window each)
			for (int x = 0; x <= 5; x++) {
				set(sx * x, y + h, sz * 6, h == top - 1 ? Stuff.BRASS : x <= 1 && h <= 3 ? Stuff.AIR : Stuff.WALL);
			}
		}
		int f = y + 1;
		set(sx * 8, f, sz * 11, Stuff.HEAD_N.turned(sx > 0 ? 3 : 1));
		set(sx * 9, f, sz * 11, Stuff.FOOT_N.turned(sx > 0 ? 3 : 1));
		set(sx * 7, f, sz * 9, Stuff.BARREL);
		set(sx * 7, f + 1, sz * 9, Stuff.LANTERN);
		set(sx * 7, f, sz * 13, Stuff.BARREL);
		for (int d = 7; d <= 10; d++) {
			for (int h = 0; h < 3; h++) {
				set(sx * d, f + h, sz * 15, Stuff.SHELF);
			}
		}
		set(sx * 14, f, sz * 9, Stuff.DESK);
		set(sx * 15, f, sz * 9, Stuff.DESK);
		set(sx * 15, f + 1, sz * 9, Stuff.CANDLE);
		set(sx * 14, f, sz * 8, Stuff.SEAT_N.turned(sz < 0 ? 2 : 0));
		for (int x = 10; x <= 13; x++) {
			for (int z = 6; z <= 9; z++) {
				set(sx * x, f, sz * z, Stuff.MAT);
			}
		}
		set(sx * 11, y + top - 1, sz * 9, Stuff.HANGING);
		set(sx * 8, y + top - 1, sz * 13, Stuff.HANGING);
		set(sx * 17, y + top - 1, sz * 5, Stuff.HANGING);
		set(sx * 9, y + top - 1, 0, Stuff.HANGING);
		set(sx * 17, y + top - 1, 0, Stuff.HANGING);
		set(0, y + top - 1, sz * 10, Stuff.HANGING);
		set(0, y + top - 1, sz * 17, Stuff.HANGING);
	}

	/** A stair round a post in the middle, from the floor at {@code y0} up to the one at {@code y1}, with a well for it cut in that floor. */
	private void spiral(int y0, int y1, int cx) {
		// (round a square two wide: up a step each block of the way)
		int[][] round = {{1, -2}, {2, -2}, {2, -1}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {-1, 2}, {-2, 2}, {-2, 1}, {-2, 0}, {-2, -1}, {-2, -2}, {-1, -2}, {0, -2}};
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				for (int y = y0 + 1; y <= y1; y++) {
					set(cx + x, y, z, Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Stuff.PILLAR : Stuff.AIR);
				}
			}
		}
		int rise = y1 - y0;
		for (int i = 0; i < rise; i++) {
			// (it comes out at the same corner on every floor)
			int[] at = round[Math.floorMod(i - rise, round.length)], was = round[Math.floorMod(i - rise - 1, round.length)];
			set(cx + at[0], y0 + 1 + i, at[1], Stuff.STAIR_N.turned(facing(at[0] - was[0], at[1] - was[1])));
		}
		for (int[] at : new int[][] {{1, -2}, {2, -2}, {2, -1}}) {
			set(cx + at[0], y1, at[1], Stuff.PLANKS);
		}
		// (a rail round the well of it: open where it comes out, and where the next one up begins)
		for (int i = -3; i <= 3; i++) {
			for (int k : new int[] {-3, 3}) {
				if (!(k < 0 && i > 0)) {
					set(cx + i, y1 + 1, k, k > 0 && i == -1 ? Stuff.AIR : Stuff.RAIL);
				}
				if (!(k > 0 && i < 0)) {
					set(cx + k, y1 + 1, i, Stuff.RAIL);
				}
			}
		}
		set(cx + 1, y0 + 3, 1, Stuff.LAMP);
		set(cx - 1, y0 + 6, -1, Stuff.LAMP);
	}

	/** Under everything: the training floor, and hanging below that a tower with a lookout at the bottom of it. */
	private void undercroft() {
		int r = 18;
		for (int y = TRAINING - 2; y <= TRAINING + 13; y++) {
			for (int x = -r - 2; x <= r + 2; x++) {
				for (int z = -r - 2; z <= r + 2; z++) {
					double q = round(x, z);
					if (q > r + 1.4) {
						continue;
					}
					boolean wall = q > r - 0.4;
					int a = (int) bearing(x, z);
					set(x, y, z, y <= TRAINING ? y == TRAINING && !wall ? round(x + 5, z) < 9.0 && round(x + 5, z) > 7.9 ? Stuff.BRASS : round(x + 5, z) < 8.0 ? Stuff.PLANKS : Stuff.FLOOR : Stuff.PILLAR : wall ? a / 15 % 2 == 0 ? Stuff.WALL : Stuff.PILLAR
						: y > TRAINING + 11 ? Stuff.CEILING : Stuff.AIR);
				}
			}
		}
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 4.0 * (i + 0.5);
			lamp((int) Math.round(Math.sin(a) * 12.0), TRAINING + 7, (int) Math.round(-Math.cos(a) * 12.0), 1, TRAINING + 12);
		}
		lamp(-5, TRAINING + 7, 0, 2, TRAINING + 12);
		for (int s : new int[] {-1, 1}) {
			for (int x : new int[] {-10, 0, 10}) {
				set(x, TRAINING + 5, s * 14, Stuff.HANGING);
				set(x, TRAINING + 6, s * 14, Stuff.BRASS);
			}
		}
		for (int x = -6; x <= 6; x += 3) {
			set(x, TRAINING + 1, -16, Stuff.POST);
			set(x, TRAINING + 2, -16, Stuff.TARGET);
		}
		for (int y = TRAINING - 2; y >= UNDERCROFT - 2; y--) {
			boolean band = y == UNDERCROFT - 2 || y == TRAINING - 2 || y == UNDERCROFT + 9;
			for (int x = -16; x <= 16; x++) {
				for (int z = -16; z <= 16; z++) {
					double q = round(x, z);
					if (q > 14.4 && !(band && q <= 15.4)) {
						continue;
					}
					int a = (int) bearing(x, z), up = y - UNDERCROFT;
					boolean room = up > 0 && up < 9;
					Stuff wall = band ? Stuff.BRASS : a / 18 % 2 == 0 && room && up >= 2 && up <= 5 ? Stuff.GLASS : a / 18 % 2 == 0 && !room && Math.floorMod(y, 7) >= 2 && Math.floorMod(y, 7) <= 4 ? Stuff.WINDOW
						: a / 18 % 2 == 0 ? Stuff.WALL : Stuff.PILLAR;
					// (a floor you can see down through, round the edge)
					set(x, y, z, q > 13.2 ? wall : room ? Stuff.AIR : up == 0 ? q > 9.0 ? Stuff.GLASS : Stuff.PLANKS : up < 0 ? q > 9.0 ? Stuff.AIR : Stuff.WALL : Stuff.WALL);
				}
			}
		}
		cap(0, UNDERCROFT - 3, 0, 9, 20, -1);
		spiral(UNDERCROFT, TRAINING, 10);
		for (int i = 0; i < 4; i++) {
			double a = Math.PI / 2.0 * (i + 0.5);
			int x = (int) Math.round(Math.sin(a) * 8.0), z = (int) Math.round(-Math.cos(a) * 8.0);
			set(x, UNDERCROFT + 1, z, Stuff.POST);
			set(x, UNDERCROFT + 2, z, Stuff.LANTERN);
		}
	}

	/** Where ships come in, open to the dark: four pads, and the way in at the back. */
	private void bay() {
		int w = BAY_WIDE, h = BAY_HIGH;
		for (int z = BAY_FRONT; z <= BAY_BACK; z++) {
			for (int x = -w - 2; x <= w + 2; x++) {
				for (int y = 1; y <= h + 2; y++) {
					double q = Math.pow(Math.abs(x) / (double) w, 4.0) + Math.pow(Math.max(0, y - 8) / (double) (h - 8), 4.0);
					if (q < 1.0) {
						set(x, y, z, Stuff.AIR);
					} else if (q < 1.4 && at(x, y, z) == Stuff.ROCK) {
						set(x, y, z, Math.floorMod(z, 10) == 0 ? Stuff.BRASS : Stuff.WALL);
					}
				}
			}
		}
		for (int z = -172; z <= BAY_BACK; z++) {
			for (int x = -w; x <= w; x++) {
				set(x, 0, z, Math.abs(x) <= 4 ? Stuff.RUNNER : Stuff.FLOOR);
				for (int down = 1; down <= (z < -160 ? 3 : 1); down++) {
					if (at(x, -down, z) != Stuff.ROCK) {
						set(x, -down, z, Stuff.WALL);
					}
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			Spot pad = pad(i);
			int px = (int) Math.floor(pad.x()), pz = (int) Math.floor(pad.z());
			for (int x = -7; x <= 7; x++) {
				for (int z = -7; z <= 7; z++) {
					int q = x * x + z * z;
					if (q <= 52) {
						set(px + x, 0, pz + z, q > 40 ? Stuff.LAMP : q > 30 ? Stuff.BRASS : Stuff.PAD);
					}
				}
			}
		}
		for (int z = -166; z <= -122; z += 6) {
			for (int s : new int[] {-1, 1}) {
				set(s * 5, 0, z, Stuff.LAMP);
			}
		}
		for (int z = -160; z <= -124; z += 12) {
			for (int s = -1; s <= 1; s++) {
				lamp(s * 14, h - (s == 0 ? 3 : 5), z, 2, h + 1);
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int z = -164; z <= -124; z += 8) {
				set(s * 28, 1, z, Stuff.POST);
				set(s * 28, 2, z, Stuff.LANTERN);
			}
		}
		for (int x = -w; x <= w; x++) {
			if (at(x, 1, -172) == Stuff.AIR) {
				set(x, 1, -172, Stuff.RAIL);
			}
		}
		fill(-w, 0, BAY_BACK, w, h, HALL_FRONT - 1, Stuff.WALL);
		for (int x = -w + 6; x < w; x += 6) {
			for (int y = 1; y <= h - 3; y++) {
				if (Math.abs(x) > 9 || y > 18) {
					set(x, y, BAY_BACK - 1, Stuff.PILLAR);
				}
			}
		}
		arch(0, BAY_BACK - 1, HALL_FRONT, 7, 9);
	}

	/** A round-topped way through, along z from {@code z0} to {@code z1}: {@code r} each side of x 0, straight up to {@code up}, brass round its north end. */
	private void arch(int y, int z0, int z1, int r, int up) {
		for (int h = 1; h <= up + r + 2; h++) {
			for (int x = -r - 2; x <= r + 2; x++) {
				double q = h <= up ? Math.abs(x) : Math.sqrt(x * x + (h - up) * (h - up));
				if (q <= r + 0.1) {
					for (int z = z0; z <= z1; z++) {
						set(x, y + h, z, Stuff.AIR);
					}
				} else if (q <= r + 1.6) {
					set(x, y + h, z0, Stuff.BRASS);
				}
			}
		}
		fill(-r, y, z0, r, y, z1, Stuff.RUNNER);
	}

	/** Rows of desks under a vault, and three storeys of offices down each side. */
	private void longHall() {
		int z0 = HALL_FRONT, z1 = HALL_BACK, n = HALL_WIDE, o = OFFICES, top = 32;
		fill(-o - 7, 0, z0, o + 7, 26, z1, Stuff.WALL);
		for (int z = z0 + 1; z < z1; z++) {
			for (int x = -o + 1; x < o; x++) {
				int ax = Math.abs(x);
				double arch = top - Math.pow(ax / (double) n, 2.4) * 7.0;
				for (int y = 0; y <= top + 2; y++) {
					if (ax <= n) {
						if (y == 0) {
							set(x, y, z, ax == 3 ? Stuff.BRASS : ax < 3 ? Stuff.RUNNER : Stuff.FLOOR);
						} else if (y < arch) {
							set(x, y, z, Stuff.AIR);
						} else if (y < arch + 2.0) {
							set(x, y, z, Math.floorMod(z, 8) == 0 ? Stuff.BRASS : Stuff.CEILING);
						}
					} else if (y < 24) {
						set(x, y, z, y == 0 ? Stuff.FLOOR : y % 8 == 0 ? Stuff.PLANKS : Stuff.AIR);
					}
				}
			}
		}
		for (int z = z0 + 1; z < z1; z++) {
			int bay = Math.floorMod(z, 8);
			for (int s : new int[] {-1, 1}) {
				for (int y = 1; y < 25; y++) {
					int t = y % 8;
					if (bay <= 1) {
						set(s * n, y, z, t == 0 ? Stuff.BRASS : Stuff.PILLAR);
						set(s * (n + 1), y, z, t == 0 ? Stuff.BRASS : Stuff.PILLAR);
					} else if (t == 0) {
						set(s * n, y, z, Stuff.BRASS);
					} else if (t == 1 && y > 8) {
						set(s * n, y, z, Stuff.RAIL);
					}
				}
				if (bay == 0) {
					for (int t = 0; t < 3; t++) {
						set(s * (n - 1), t * 8 + 6, z, Stuff.HANGING);
						set(s * (n - 1), t * 8 + 7, z, Stuff.BRASS);
					}
				}
				if (bay == 5) {
					for (int t = 0; t < 3; t++) {
						set(s * 20, t * 8 + 7, z, Stuff.HANGING);
					}
				}
			}
		}
		for (int first = Math.floorDiv(z0, 8) * 8 + 8; first + 7 < z1; first += 8) {
			for (int s : new int[] {-1, 1}) {
				for (int t = 0; t < 3; t++) {
					office(s, t * 8, first, (first / 8 + t * 3 + s & 3));
				}
			}
		}
		fill(-HALL_WIDE + 1, 1, z1, HALL_WIDE - 1, 26, z1, Stuff.WALL);
		arch(0, z0, z0, 7, 9);
		// the desks, two rows a side
		for (int z = z0 + 14; z <= z1 - 6; z += 4) {
			for (int s : new int[] {-1, 1}) {
				for (int x : new int[] {5, 10}) {
					for (int i = 0; i < 3; i++) {
						set(s * (x + i), 1, z, Stuff.DESK);
					}
					set(s * (x + (Math.floorDiv(z, 4) + x & 1) * 2), 2, z, Math.floorDiv(z, 4) % 2 == 0 ? Stuff.LANTERN : Stuff.CANDLE);
					set(s * (x + 1), 1, z + 1, Stuff.SEAT_S);
					if (Math.floorMod(z, 8) == 0) {
						set(s * (x + 2), 1, z + 1, Stuff.DRAWERS);
					}
				}
			}
		}
		// the desk you come to first
		for (int x = 2; x <= 7; x++) {
			for (int s : new int[] {-1, 1}) {
				set(s * x, 1, z0 + 8, Stuff.PLANKS);
				set(s * x, 2, z0 + 8, x == 2 || x == 7 ? Stuff.LANTERN : Stuff.COUNTER);
			}
		}
		for (int z = z0 + 6; z <= z1 - 4; z += 8) {
			lamp(0, 21, z, 3, 31);
		}
		for (int z = z0 + 10; z <= z1 - 4; z += 8) {
			for (int s : new int[] {-1, 1}) {
				lamp(s * 9, 16, z, 1, 29);
			}
		}
		// up to the galleries, at the front on both sides
		for (int s : new int[] {-1, 1}) {
			for (int f = 0; f < 2; f++) {
				int x = s > 0 ? f == 0 ? 18 : 21 : f == 0 ? -19 : -22;
				flight(x, f * 8, z0 + 2, 2, 8, 2, Stuff.PLANKS);
			}
		}
	}

	/**
	 * A flight of stairs two wide ({@code x} and x + 1, or z and z + 1), up {@code rise} from the floor at {@code y} beginning at {@code at}, going {@code way};
	 * the floor over it is cut away.
	 */
	private void flight(int x, int y, int z, int way, int rise, int wide, Stuff under) {
		for (int i = 0; i < rise; i++) {
			for (int w = 0; w < wide; w++) {
				int sx = x + DX[way] * i + (DX[way] == 0 ? w : 0), sz = z + DZ[way] * i + (DZ[way] == 0 ? w : 0);
				for (int h = 1; h <= i; h++) {
					set(sx, y + h, sz, under);
				}
				set(sx, y + 1 + i, sz, Stuff.STAIR_N.turned(way));
				for (int h = 1; h <= 3; h++) {
					set(sx, y + 1 + i + h, sz, Stuff.AIR);
				}
			}
		}
	}

	/** One of the hall's offices, behind a front with a way in and two panes, from z {@code first}. */
	private void office(int s, int y, int first, int kind) {
		int o = OFFICES;
		fill(Math.min(s * (o + 1), s * (o + 6)), y + 1, first + 2, Math.max(s * (o + 1), s * (o + 6)), y + 6, first + 7, Stuff.AIR);
		fill(Math.min(s * (o + 1), s * (o + 6)), y, first + 2, Math.max(s * (o + 1), s * (o + 6)), y, first + 7, Stuff.PLANKS);
		for (int z = first + 2; z <= first + 7; z++) {
			int f = z - first;
			for (int h = 1; h <= 6; h++) {
				set(s * o, y + h, z, (f == 4 || f == 5) && h <= 3 ? Stuff.AIR : f != 4 && f != 5 && h >= 3 && h <= 5 ? Stuff.GLASS : h == 4 && (f == 4 || f == 5) ? Stuff.BRASS : Stuff.WALL);
			}
			for (int h = 1; h <= 4; h++) {
				set(s * (o + 6), y + h, z, kind == 1 && h < 4 || f % 2 == 0 && h < 4 ? Stuff.SHELF : Stuff.WALL);
			}
		}
		int d = s * (o + 3);
		set(d, y + 1, first + 7, Stuff.DESK);
		set(d + s, y + 1, first + 7, Stuff.DESK);
		set(d, y + 1, first + 6, Stuff.SEAT_N);
		set(d + s, y + 2, first + 7, Stuff.CANDLE);
		set(s * (o + 5), y + 1, first + 2, kind == 2 ? Stuff.CRAFTING : Stuff.DRAWERS);
		set(s * (o + 3), y + 6, first + 4, Stuff.HANGING);
	}

	/** The case room: the board across its end wall, a table to lay things out on, and room for a desk each. */
	private void caseRoom() {
		int x0 = CASES_WEST, x1 = CASES_EAST, z0 = CASES_Z - CASES_WIDE, z1 = CASES_Z + CASES_WIDE;
		room(x0, 0, z0, x1, 9, z1, Stuff.PLANKS);
		// (its way in is through the last office but one)
		fill(OFFICES, 1, CASES_Z - 1, x0, 4, CASES_Z + 1, Stuff.AIR);
		fill(OFFICES, 0, CASES_Z - 1, x0, 0, CASES_Z + 1, Stuff.RUNNER);
		for (int h = 1; h <= 5; h++) {
			for (int s : new int[] {-1, 1}) {
				set(OFFICES, h, CASES_Z + s * 2, Stuff.BRASS);
				set(x0, h, CASES_Z + s * 2, Stuff.BRASS);
			}
		}
		for (int z = CASES_Z - 1; z <= CASES_Z + 1; z++) {
			set(OFFICES, 5, z, Stuff.BRASS);
			set(x0, 5, z, Stuff.BRASS);
		}
		for (int z = -5; z <= 5; z++) {
			set(x1 - 1, 1, CASES_Z + z, Stuff.SHELF);
			for (int h = 2; h <= 4; h++) {
				set(x1 - 1, h, CASES_Z + z, Math.abs(z) <= 3 ? Stuff.BOARD_W : Stuff.SHELF);
			}
		}
		for (int x = x0 + 6; x <= x0 + 9; x++) {
			for (int z = -1; z <= 1; z++) {
				set(x, 1, CASES_Z + z, Stuff.DESK);
			}
		}
		set(x0 + 7, 2, CASES_Z, Stuff.CANDLE);
		lamp(x0 + 8, 6, CASES_Z - 4, 1, 9);
		lamp(x0 + 8, 6, CASES_Z + 4, 1, 9);
	}

	/** The heart of it: the shaft, its ledges with a lamp to a niche, four bridges, and the table in the middle over nothing. */
	private void well(int places) {
		int r = WELL, lo = WELL_FLOOR;
		for (int y = lo - 2; y <= DOME + 26; y++) {
			double dome = y <= DOME ? r : Math.sqrt(Math.max(0.0, r * r - Math.pow((y - DOME) * 1.4, 2.0)));
			for (int x = -r - 3; x <= r + 3; x++) {
				for (int z = -r - 3; z <= r + 3; z++) {
					double d = round(x, z);
					if (d < dome && y > lo) {
						set(x, y, z, Stuff.AIR);
					} else if (d < dome + 2.2) {
						int a = (int) Math.round(bearing(x, z));
						set(x, y, z, y <= lo ? d < 9.0 || d > 23.0 && d < 24.5 ? Stuff.BRASS : Stuff.FLOOR : y > DOME ? a % 20 < 2 ? Stuff.BRASS : Stuff.CEILING : a % 30 < 2 ? Stuff.PILLAR : Stuff.WALL);
					}
				}
			}
		}
		for (int y = lo + STOREY; y <= WELL_TOP; y += STOREY) {
			for (int x = -r - 1; x <= r + 1; x++) {
				for (int z = -r - 1; z <= r + 1; z++) {
					double d = round(x, z);
					if (d > r + 0.2 || d < r - 5) {
						continue;
					}
					set(x, y, z, d < r - 4 ? Stuff.BRASS : Stuff.FLOOR);
					if (d < r - 4) {
						set(x, y + 1, z, Stuff.RAIL);
					}
				}
			}
			for (int i = 0; i < 60; i++) {
				double a = Math.toRadians(i * 6);
				int x = (int) Math.round(Math.sin(a) * (r + 0.6)), z = (int) Math.round(-Math.cos(a) * (r + 0.6));
				if (i % 5 == 0) {
					continue;
				}
				for (int h = 1; h <= 5; h++) {
					set(x, y + h, z, h == 3 && i % 2 == 0 ? Stuff.LAMP : i % 2 == 0 ? Stuff.BRASS : Stuff.SHELF);
				}
			}
		}
		for (int way = 0; way < 4; way++) {
			bridge(way);
		}
		platform(places);
		greatLamp();
		snufferFloor();
	}

	/** The bridge from the platform out {@code way}, and the door it comes to. */
	private void bridge(int way) {
		int ox = DX[way], oz = DZ[way], r = WELL;
		for (int d = 9; d <= r + 5; d++) {
			for (int w = -3; w <= 3; w++) {
				int x = ox * d + oz * w, z = oz * d + ox * w;
				set(x, 0, z, Math.abs(w) == 3 ? Stuff.BRASS : Stuff.RUNNER);
				boolean open = d > 11 && d < r - 3;
				set(x, 1, z, !open || Math.abs(w) < 3 ? Stuff.AIR : d % 8 == 0 ? Stuff.POST : Stuff.RAIL);
				if (open && Math.abs(w) == 3 && d % 8 == 0) {
					set(x, 2, z, Stuff.LANTERN);
				}
				if (Math.abs(w) <= 1) {
					double from = (d - 9) / 24.0 - 0.5;
					for (int h = 1; h <= 1 + (int) Math.round(10.0 * from * from); h++) {
						set(x, -h, z, Stuff.PILLAR);
					}
				}
			}
		}
		passage(way, 0, r + 6, 4);
	}

	/** A way out of the Well's wall at the ledge {@code y}, out to {@code far} from the middle, {@code half} wide each side, round at the top. */
	private void passage(int way, int y, int far, int half) {
		int ox = DX[way], oz = DZ[way], r = WELL;
		for (int d = r - 3; d <= far; d++) {
			for (int w = -half - 1; w <= half + 1; w++) {
				int x = ox * d + oz * w, z = oz * d + ox * w;
				for (int h = 1; h <= 5 + half; h++) {
					double q = h <= 4 ? Math.abs(w) : Math.sqrt(w * w + (h - 4) * (h - 4));
					if (q <= half) {
						if (d >= r - 1 || at(x, y + h, z) != Stuff.RAIL) {
							set(x, y + h, z, Stuff.AIR);
						}
					} else if (q <= half + 1.2 && d >= r) {
						set(x, y + h, z, d == r || d == r + 1 ? Stuff.BRASS : Stuff.WALL);
					}
				}
				if (w == 0 && d >= r + 2 && d % 7 == 1) {
					set(x, y + 4 + half, z, Stuff.HANGING);
				}
				if (Math.abs(w) <= half && d >= r) {
					set(x, y, z, Math.abs(w) == half ? Stuff.FLOOR : Stuff.RUNNER);
				}
			}
		}
	}

	private void platform(int places) {
		for (int x = -13; x <= 13; x++) {
			for (int z = -13; z <= 13; z++) {
				double d = round(x, z);
				if (d > 12.6) {
					continue;
				}
				set(x, 0, z, d > 11.4 ? Stuff.BRASS : d > 9.2 && d < 10.2 ? Stuff.STAR : Stuff.FLOOR);
				for (int h = 1; h <= 12; h++) {
					if (d < 11.6 - h * 1.05 + Math.max(0, h - 6) * 0.6) {
						set(x, -h, z, h % 4 == 0 ? Stuff.BRASS : Stuff.PILLAR);
					}
				}
				if (d > 11.4 && Math.abs(x) > 3 && Math.abs(z) > 3) {
					set(x, 1, z, Stuff.RAIL);
				}
				if (d <= 3.35) {
					set(x, y1(), z, Stuff.BRASS);
					for (int y = WELL_FLOOR; y <= -12; y++) {
						set(x, y, z, Math.floorMod(y, STOREY) == 0 ? Stuff.BRASS : Stuff.PILLAR);
					}
				}
				if (d <= 4.15) {
					set(x, 1, z, x == 0 && z == 0 ? Stuff.CORE : (x == 0 || z == 0) && d <= 3.0 ? Stuff.STAR : d >= 3.6 ? Stuff.BRASS : Stuff.PLANKS);
				}
			}
		}
		for (int i = 0; i < places; i++) {
			int[] seat = seat(i, places), lamp = lamp(i, places);
			set(seat[0], 1, seat[1], Stuff.SEAT_N.turned(facing(seat[0], seat[1])));
			for (int h = 1; h < LAMP_UP; h++) {
				set(lamp[0], h, lamp[1], Stuff.PILLAR);
			}
			set(lamp[0], LAMP_UP, lamp[1], Stuff.LAMP);
		}
	}

	private static int y1() {
		return -12;
	}

	/** Which of the four ways is nearest to out from the middle, at (x, z). */
	static int facing(int x, int z) {
		return Math.abs(x) > Math.abs(z) ? x > 0 ? 1 : 3 : z > 0 ? 2 : 0;
	}

	/** The great lamp, hung over the table in a cage of brass. */
	private void greatLamp() {
		for (int y = 14; y <= 30; y++) {
			double wide = 6.6 * Math.sin(Math.PI * (0.18 + 0.7 * (y - 14) / 16.0));
			for (int x = -8; x <= 8; x++) {
				for (int z = -8; z <= 8; z++) {
					double d = round(x, z);
					int a = Math.floorMod((int) Math.round(bearing(x, z)) + 22, 45);
					if (d * d + Math.pow((y - 22) * 0.8, 2.0) <= 11.0) {
						set(x, y, z, Stuff.LAMP);
					} else if ((y == 14 || y == 30) && d <= wide || d <= wide && d > wide - 1.05 && (a < 9 || y == 22)) {
						set(x, y, z, Stuff.BRASS);
					}
				}
			}
		}
		for (int y = 31; at(0, y, 0) == Stuff.AIR; y++) {
			set(0, y, 0, Stuff.CHAIN);
		}
	}

	/** The bottom of the Well, all candles: where the Snuffers are. */
	private void snufferFloor() {
		int f = WELL_FLOOR + 1;
		for (int i = 0; i < 48; i++) {
			double a = Math.PI * 2.0 * i / 48.0;
			set((int) Math.round(Math.sin(a) * 27.0), f, (int) Math.round(-Math.cos(a) * 27.0), Stuff.CANDLE);
			if (i % 2 == 0) {
				set((int) Math.round(Math.sin(a) * 20.0), f, (int) Math.round(-Math.cos(a) * 20.0), i % 4 == 0 ? Stuff.LANTERN : Stuff.CANDLE);
				set((int) Math.round(Math.sin(a) * 12.0), f, (int) Math.round(-Math.cos(a) * 12.0), Stuff.CANDLE);
			}
		}
		// (a table by the pillar to the north, and what they've put out on shelves to either side)
		for (int x = -4; x <= 4; x++) {
			set(x, f, -16, Stuff.DESK);
			if (x % 2 == 0) {
				set(x, f, -17, Stuff.SEAT_N);
				set(x, f, -15, Stuff.SEAT_S);
			}
			if (x % 4 == 0) {
				set(x, f + 1, -16, Stuff.CANDLE);
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int z = -5; z <= 5; z++) {
				for (int h = 0; h < 3; h++) {
					set(s * 24, f + h, z, z % 5 == 0 ? Stuff.PILLAR : Stuff.SHELF);
				}
			}
		}
	}

	/** Every case and every day there's been: four tiers of shelves, walks along them and bridges between. */
	private void archive() {
		int x0 = ARCHIVE_WEST, x1 = ARCHIVE_EAST, w = ARCHIVE_WIDE, lo = ARCHIVE_FLOOR, top = lo + TIER * 4 + 2;
		room(x0, lo, -w, x1, top, w, Stuff.FLOOR);
		for (int x = x0 + 1; x < x1; x++) {
			boolean open = x > x1 - 14;
			int bay = Math.floorMod(x, 8);
			for (int z = -w + 1; z < w; z++) {
				int az = Math.abs(z);
				if (az <= 2) {
					set(x, lo, z, Stuff.RUNNER);
				}
				boolean stack = az >= 5 && az <= 7 || az >= 14 && az <= 16 || az == w - 1, gap = bay == 0 && az != w - 1, rail = az == 3 || az == 9 || az == 12 || az == 18 || az == 20;
				boolean walk = rail || az == 4 || az == 8 || az == 13 || az == 17 || az == 19 + 2;
				boolean bridge = Math.floorMod(x, 24) <= 2;
				for (int y = lo + 1; y < top; y++) {
					int up = y - lo, tier = up / TIER, t = up % TIER;
					if (stack) {
						if (open && az != w - 1 || gap && t >= 1 && t <= 4 && tier < 4 || tier == 4 && t > 0) {
							// (a way through every eighth, and nothing over the top)
							if (gap && !open && t == 0) {
								set(x, y, z, Stuff.PLANKS);
							}
							continue;
						}
						set(x, y, z, t == 0 ? Stuff.BRASS : bay == 0 || bay == 7 ? Stuff.PILLAR : az == 6 || az == 15 ? Stuff.PILLAR : Math.floorMod(x * 31 + y * 17 + z, 7) == 0 ? Stuff.DRAWERS : Stuff.SHELF);
					} else if (!open && up >= TIER && tier < 4) {
						if (t == 0 && (walk || bridge)) {
							set(x, y, z, rail && !bridge ? Stuff.BRASS : Stuff.PLANKS);
						} else if (t == 1 && rail && !bridge) {
							set(x, y, z, Stuff.RAIL);
						} else if (t == 1 && walk && x == x1 - 14) {
							set(x, y, z, Stuff.RAIL);
						} else if (t == 1 && !walk && bridge && Math.floorMod(x, 24) != 1) {
							set(x, y, z, Stuff.RAIL);
						}
					}
				}
			}
			if (!open && bay == 4) {
				for (int tier = 0; tier < 4; tier++) {
					for (int s : new int[] {-1, 1}) {
						set(x, lo + tier * TIER + 5, s * 4, Stuff.HANGING);
						set(x, lo + tier * TIER + 6, s * 4, Stuff.BRASS);
						set(x, lo + tier * TIER + 5, s * 8, Stuff.HANGING);
						set(x, lo + tier * TIER + 6, s * 8, Stuff.BRASS);
						set(x, lo + tier * TIER + 5, s * 17, Stuff.HANGING);
						set(x, lo + tier * TIER + 6, s * 17, Stuff.BRASS);
					}
				}
				lamp(x, lo + TIER * 3 + 6, 0, 1, top);
			}
			if (!open && Math.floorMod(x, 16) == 4) {
				set(x, lo + 1, 0, Stuff.DESK);
				set(x, lo + 1, 1, Stuff.DESK);
				set(x, lo + 2, 1, Stuff.CANDLE);
				set(x + 1, lo + 1, 0, Stuff.SEAT_E);
			}
		}
		// up from tier to tier, between the stacks
		for (int s : new int[] {-1, 1}) {
			for (int t = 0; t < 3; t++) {
				flight(x0 + 3 + t * 9, lo + t * TIER, s > 0 ? 10 : -11, 1, TIER, 2, Stuff.PLANKS);
				for (int x = x0 + 3 + t * 9 + TIER; x < x0 + 12 + t * 9; x++) {
					for (int z = 9; z <= 12; z++) {
						set(x, lo + (t + 1) * TIER, s * z, Stuff.PLANKS);
						set(x, lo + (t + 1) * TIER + 1, s * z, Stuff.AIR);
					}
				}
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int z : new int[] {9, 15, 21}) {
				set(x1 - 12, lo + 1, s * z, Stuff.POST);
				set(x1 - 12, lo + 2, s * z, Stuff.LANTERN);
				set(x1 - 2, lo + 1, s * z, Stuff.POST);
				set(x1 - 2, lo + 2, s * z, Stuff.LANTERN);
			}
		}
		for (int z = -18; z <= 18; z += 12) {
			lamp(x1 - 4, lo + 14, z, 2, top);
			lamp(x1 - 10, lo + 8, z, 1, top);
		}
		// down to it from the bridge
		fill(x1, 1, -3, x1, 6, 3, Stuff.AIR);
		for (int i = 0; i < -lo; i++) {
			for (int z = -4; z <= 4; z++) {
				int x = x1 - 1 - i;
				boolean side = Math.abs(z) == 4;
				for (int y = lo + 1; y < -i; y++) {
					set(x, y, z, side ? Stuff.BRASS : Stuff.PILLAR);
				}
				set(x, -i, z, side ? Stuff.BRASS : Stuff.STAIR_E);
				if (side) {
					set(x, 1 - i, z, Stuff.RAIL);
				}
			}
		}
		fill(x1, 0, -3, x1, 0, 3, Stuff.RUNNER);
	}

	/** Three tiers of cells, off the ledge under the Patrol's hall. */
	private void cells0() {
		int x0 = PATROL_WEST, x1 = CELLS_EAST, lo = CELLS_FLOOR, w = CELLS_WIDE;
		room(x0, lo, -w, x1, lo + 24, w, Stuff.FLOOR);
		int last = x0 + ((x1 - x0) / CELL - 1) * CELL;
		for (int t = 0; t < 3; t++) {
			int y = lo + t * TIER;
			for (int s : new int[] {-1, 1}) {
				for (int x = x0 + 1; x < x1; x++) {
					int b = (x - x0) % CELL;
					boolean cell = x < last;
					for (int d = 8; d < w; d++) {
						if (t > 0) {
							set(x, y, s * d, cell ? Stuff.PILLAR : Stuff.PLANKS);
						}
						for (int h = 1; h < TIER; h++) {
							if (cell && b == 0 || x == last) {
								set(x, y + h, s * d, Stuff.WALL);
							}
						}
					}
					if (cell && b != 0) {
						for (int h = 1; h < TIER; h++) {
							set(x, y + h, s * 8, h == TIER - 1 ? Stuff.BRASS : Stuff.BARS);
						}
					} else if (x <= last) {
						fill(x, y + 1, s * 8, x, y + TIER - 1, s * 8, Stuff.PILLAR);
						set(x, y + 4, s * 7, Stuff.HANGING);
						set(x, y + 5, s * 7, Stuff.BRASS);
					}
					if (cell && b == 3) {
						set(x, y + TIER - 1, s * 11, Stuff.HANGING);
						set(x - 1, y + 1, s * 13, Stuff.HEAD_W);
						set(x, y + 1, s * 13, Stuff.FOOT_W);
					}
					if (t > 0) {
						for (int d = 5; d <= 7; d++) {
							set(x, y, s * d, d == 5 ? Stuff.BRASS : Stuff.PLANKS);
						}
						set(x, y + 1, s * 5, Stuff.RAIL);
					}
				}
			}
			if (t > 0) {
				// (across, by the door and in the middle, and all the far end)
				for (int z = -4; z <= 4; z++) {
					for (int x = x0 + 1; x <= x0 + 3; x++) {
						set(x, y, z, x == x0 + 3 ? Stuff.BRASS : Stuff.PLANKS);
					}
					set(x0 + 3, y + 1, z, Stuff.RAIL);
					for (int x = x0 + 25; x <= x0 + 28; x++) {
						boolean edge = x == x0 + 25 || x == x0 + 28;
						set(x, y, z, edge ? Stuff.BRASS : Stuff.PLANKS);
						if (edge) {
							set(x, y + 1, z, Stuff.RAIL);
						}
					}
					for (int x = last + 1; x < x1; x++) {
						set(x, y, z, x == last + 1 ? Stuff.BRASS : Stuff.PLANKS);
					}
					set(last + 1, y + 1, z, Stuff.RAIL);
				}
				for (int s : new int[] {-1, 1}) {
					for (int x : new int[] {x0 + 1, x0 + 2, x0 + 26, x0 + 27}) {
						set(x, y + 1, s * 5, Stuff.AIR);
					}
					for (int x = last + 2; x < x1; x++) {
						set(x, y + 1, s * 5, Stuff.AIR);
					}
				}
			}
		}
		for (int x = x0; x < x1; x++) {
			for (int z = -2; z <= 2; z++) {
				set(x, lo, z, Math.abs(z) == 2 ? Stuff.BRASS : Stuff.RUNNER);
			}
		}
		for (int x = x0 + 8; x < last; x += 10) {
			lamp(x, lo + 20, 0, 2, lo + 24);
		}
		// up, at the far end: north to the second tier and south to the third
		flight(last + 2, lo, -14, 1, TIER, 2, Stuff.PLANKS);
		flight(last + 2, lo + TIER, 13, 1, TIER, 2, Stuff.PLANKS);
		for (int s : new int[] {-1, 1}) {
			for (int x = last + 4; x <= last + 8; x++) {
				set(x, lo + TIER * (s < 0 ? 1 : 2) + 1, s * 12, Stuff.RAIL);
			}
			for (int t = 0; t < 3; t++) {
				set(x1 - 1, lo + t * TIER + 4, s * 9, Stuff.HANGING);
				set(x1 - 1, lo + t * TIER + 5, s * 9, Stuff.BRASS);
			}
		}
		passage(1, lo, x0, 3);
	}

	/** Where they hear you out: a high bench under a round window, seats all round, and one place to stand. */
	private void hearing() {
		int cz = HEARING_Z, lo = HEARING_FLOOR, r = HEARING_WIDE;
		for (int x = -r - 2; x <= r + 2; x++) {
			for (int z = -r - 2; z <= r + 2; z++) {
				double d = round(x, z), a = bearing(x, z), top = lo + 20 - Math.max(0.0, d - 12.0) * 0.5;
				if (d > r + 1.2) {
					continue;
				}
				double off = a > 180.0 ? 360.0 - a : a;
				for (int y = lo; y <= lo + 22; y++) {
					Stuff stuff;
					if (y == lo) {
						stuff = d < 7.0 ? Stuff.RUNNER : Stuff.FLOOR;
					} else if (y > top) {
						stuff = d > 9.0 && d < 10.5 ? Stuff.BRASS : Stuff.CEILING;
					} else if (d > r) {
						stuff = Math.round(a) % 24 < 3 ? Stuff.PILLAR : Stuff.WALL;
					} else {
						stuff = Stuff.AIR;
						int row = (int) ((d - 9.0) / 3.0);
						int out = Math.abs(x), step = (out - 9) / 3;
						if (Math.abs(z) <= 1 && out >= 9) {
							// (a stair up between them, east and west)
							stuff = y - lo < step || y - lo == step && (out - 9) % 3 != 0 ? Stuff.PLANKS : y - lo == step && step > 0 ? Stuff.STAIR_N.turned(x > 0 ? 1 : 3) : Stuff.AIR;
						} else if (d > 9.0 && off > 42.0 && off < 162.0 && y - lo <= row + 1) {
							boolean back = (d - 9.0) % 3.0 >= 1.8;
							stuff = y - lo == row + 1 ? back ? Stuff.COUNTER : Stuff.AIR : Stuff.PLANKS;
						}
					}
					set(x, y, cz + z, stuff);
				}
			}
		}
		// the bench, and their seven chairs
		for (int x = -11; x <= 11; x++) {
			for (int h = 1; h <= 4; h++) {
				set(x, lo + h, cz - 16, Stuff.PLANKS);
			}
			set(x, lo + 5, cz - 16, x % 4 == 0 ? Stuff.LANTERN : Stuff.COUNTER);
			for (int z = -20; z <= -17; z++) {
				for (int h = 1; h <= 3 && round(x, z) < HEARING_WIDE; h++) {
					set(x, lo + h, cz + z, Stuff.PLANKS);
				}
			}
			if (x % 3 == 0 && Math.abs(x) <= 9) {
				set(x, lo + 4, cz - 17, Stuff.SEAT_N);
			}
		}
		for (int i = 0; i < 3; i++) {
			// (up to it from either end)
			for (int s : new int[] {-1, 1}) {
				set(s * (14 - i), lo + 1 + i, cz - 14, Stuff.STAIR_N.turned(s > 0 ? 3 : 1));
				for (int h = 1; h <= i; h++) {
					set(s * (14 - i), lo + h, cz - 14, Stuff.PLANKS);
				}
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int z = -16; z <= -14; z++) {
				for (int h = 1; h <= 3; h++) {
					set(s * 11, lo + h, cz + z, Stuff.PLANKS);
				}
				for (int h = 4; h <= 6; h++) {
					set(s * 11, lo + h, cz + z, Stuff.AIR);
				}
			}
		}
		for (int x = -5; x <= 5; x++) {
			for (int y = 6; y <= 16; y++) {
				double d = Math.sqrt(x * x + (y - 11) * (y - 11));
				if (d < 4.4) {
					set(x, lo + y, cz - r + 1, d > 2.6 ? Stuff.BRASS : Stuff.LAMP);
				}
			}
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				if (x * x + z * z <= 5) {
					set(x, lo + 1, cz + z, Stuff.STEP);
				}
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int z : new int[] {-6, 6}) {
				set(s * 6, lo + 1, cz + z, Stuff.POST);
				set(s * 6, lo + 2, cz + z, Stuff.LANTERN);
			}
			for (int i = 0; i < 9; i++) {
				double a = Math.toRadians(48.0 + i * 13.0);
				int x = (int) Math.round(Math.sin(a) * 20.0) * s, z = (int) Math.round(-Math.cos(a) * 20.0);
				set(x, lo + 8, cz + z, Stuff.HANGING);
				set(x, lo + 9, cz + z, Stuff.BRASS);
			}
		}
		lamp(0, lo + 14, cz, 3, lo + 21);
		// in from the ledge
		for (int z = cz + r - 3; z <= -WELL + 1; z++) {
			for (int x = -4; x <= 4; x++) {
				for (int h = 0; h <= 7; h++) {
					boolean edge = Math.abs(x) == 4 || h == 7;
					set(x, lo + h, z, h == 0 ? Math.abs(x) < 3 ? Stuff.RUNNER : Stuff.FLOOR : edge ? z % 6 == 0 ? Stuff.PILLAR : Stuff.WALL : Stuff.AIR);
				}
				if (x == 0 && z % 6 == 0) {
					set(x, lo + 6, z, Stuff.HANGING);
				}
			}
		}
		for (int h = 1; h <= 6; h++) {
			for (int x = -3; x <= 3; x++) {
				set(x, lo + h, -WELL, Stuff.AIR);
				set(x, lo + h, -WELL - 1, Stuff.AIR);
			}
		}
	}

	/** A row of round doors down each side, and one at the end. What's through each is for whoever stands them up to say. */
	private void doors() {
		int z0 = DOORS_FRONT, z1 = DOORS_BACK, w = DOORS_WIDE, h = DOORS_HIGH;
		room(-w - 1, 0, z0, w + 1, h + 1, z1, Stuff.FLOOR);
		fill(-4, 1, z0, 4, 7, z0, Stuff.AIR);
		for (int z = z0; z < z1; z++) {
			for (int x = -3; x <= 3; x++) {
				set(x, 0, z, Math.abs(x) == 3 ? Stuff.BRASS : Stuff.RUNNER);
			}
		}
		for (int i = 0; i < DOORS_SIDE; i++) {
			int z = DOORS_FIRST + i * DOORS_NEXT;
			for (int s : new int[] {-1, 1}) {
				ring(s, z);
				for (int y = 1; y <= h; y++) {
					set(s * w, y, z + 6, Stuff.PILLAR);
					if (y > 12) {
						set(s * (w - 1), y, z + 6, Stuff.PILLAR);
					}
				}
				set(s * (w - 1), 7, z + 6, Stuff.HANGING);
				set(s * (w - 1), 8, z + 6, Stuff.BRASS);
				set(s * (w - 1), 1, z + 6, Stuff.DRAWERS);
				set(s * (w - 1), 2, z + 6, Stuff.CANDLE);
			}
			for (int x = -w; x <= w; x++) {
				set(x, h, z + 6, Stuff.BRASS);
			}
			set(-4, 0, z + 6, Stuff.LAMP);
			set(4, 0, z + 6, Stuff.LAMP);
			lamp(0, 13, z, 2, h + 1);
		}
		for (int x = -8; x <= 8; x++) {
			for (int y = 1; y <= 16; y++) {
				double d = Math.sqrt(x * x + (y - 8) * (y - 8));
				if (d <= 6.3) {
					set(x, y, z1, Stuff.DOOR_GLASS);
					set(x, y, z1 + 1, Stuff.DOOR_LIGHT);
				} else if (d <= 8.0) {
					set(x, y, z1, d > 7.0 ? Stuff.BRASS : Stuff.STAR);
					set(x, y, z1 - 1, Stuff.BRASS);
				}
			}
		}
	}

	/** One round door in the wall on side {@code s} at {@code z}. */
	private void ring(int s, int z) {
		int x = s * (DOORS_WIDE + 1);
		for (int k = -5; k <= 5; k++) {
			for (int y = 1; y <= 11; y++) {
				double d = Math.sqrt(k * k + (y - 5.5) * (y - 5.5));
				if (d <= 3.9) {
					set(x, y, z + k, Stuff.DOOR_GLASS);
					set(x + s, y, z + k, Stuff.DOOR_LIGHT);
				} else if (d <= 5.2) {
					set(x, y, z + k, Stuff.BRASS);
					if (d > 4.4) {
						set(x - s, y, z + k, Stuff.BRASS);
					}
				}
			}
		}
	}

	/** The Patrol's hall: long tables, two storeys of bunk rooms down each side, their desk by the door, and a window on the sun at the end. */
	private void patrol() {
		int x0 = PATROL_WEST, x1 = PATROL_EAST, w = PATROL_WIDE, b = BUNK_ROOM;
		room(x0, 0, -w, x1, 18, w, Stuff.FLOOR);
		fill(x0, 1, -3, x0, 6, 3, Stuff.AIR);
		for (int x = x0; x < x1; x++) {
			for (int z = -2; z <= 2; z++) {
				set(x, 0, z, Math.abs(z) == 2 ? Stuff.BRASS : Stuff.RUNNER);
			}
		}
		int rooms = (x1 - x0) / b;
		for (int i = 0; i < rooms; i++) {
			for (int s : new int[] {-1, 1}) {
				for (int t = 0; t < 2; t++) {
					bunkRoom(x0 + 5 + i * b, s, t * 9);
				}
			}
		}
		for (int s : new int[] {-1, 1}) {
			for (int x = x0 + 1; x < x1; x++) {
				int at = Math.floorMod(x - x0 - 3, b);
				for (int d = 13; d < w; d++) {
					set(x, 9, s * d, d == 13 ? Stuff.BRASS : Stuff.PLANKS);
				}
				set(x, 10, s * 13, Stuff.RAIL);
				if (at == 1) {
					for (int y = 1; y < 18; y++) {
						set(x, y, s * 13, y == 9 ? Stuff.BRASS : Stuff.PILLAR);
					}
					for (int y : new int[] {5, 14}) {
						set(x, y, s * 12, Stuff.HANGING);
						set(x, y + 1, s * 12, Stuff.BRASS);
					}
				}
				if (at == 4) {
					set(x, 8, s * 15, Stuff.HANGING);
					set(x, 17, s * 15, Stuff.HANGING);
				}
			}
			// the tables
			for (int x = x0 + 16; x <= x1 - 10; x++) {
				if (Math.floorMod(x, 13) >= 9) {
					continue;
				}
				set(x, 1, s * 5, Stuff.DESK);
				set(x, 1, s * 6, Stuff.DESK);
				if (x % 2 == 0) {
					set(x, 1, s * 4, Stuff.SEAT_N.turned(s > 0 ? 0 : 2));
					set(x, 1, s * 7, Stuff.SEAT_N.turned(s > 0 ? 2 : 0));
				}
				if (x % 4 == 0) {
					set(x, 2, s * 5, Stuff.CANDLE);
				}
			}
			for (int x = x0 + 9; x < x1; x += 11) {
				lamp(x, 12, s * 5, 1, 18);
			}
		}
		// their desk, to the right of the door as you come in, with the board behind it; and to the left what's for dinner
		for (int x = x0 + 5; x <= x0 + 11; x++) {
			set(x, 1, 8, x == x0 + 8 ? Stuff.LECTERN_N : Stuff.PLANKS);
			if (x == x0 + 5 || x == x0 + 11) {
				set(x, 2, 8, Stuff.LANTERN);
			}
			if (Math.abs(x - x0 - 8) <= 2) {
				for (int h = 2; h <= 4; h++) {
					set(x, h, 12, Stuff.BOARD_N);
				}
			}
			for (int h = 1; h <= 5; h++) {
				set(x, h, 13, h == 5 ? Stuff.BRASS : Stuff.WALL);
			}
			set(x, 1, -9, Stuff.DESK);
			set(x, 1, -12, x % 3 == 0 ? Stuff.SMOKER : x % 3 == 1 ? Stuff.BARREL : Stuff.CAULDRON);
			for (int h = 1; h <= 5; h++) {
				set(x, h, -13, h == 5 ? Stuff.BRASS : Stuff.WALL);
			}
		}
		// up to the gallery
		for (int s : new int[] {-1, 1}) {
			flight(x1 - 12, 0, s > 0 ? 11 : -12, 1, 9, 2, Stuff.PLANKS);
			fill(x1 - 3, 9, s > 0 ? 11 : -12, x1 - 1, 9, s > 0 ? 12 : -11, Stuff.PLANKS);
			for (int x = x1 - 3; x < x1; x++) {
				set(x, 10, s * 13, Stuff.AIR);
				set(x, 10, s * 11, Stuff.RAIL);
				set(x, 5, s * 12, Stuff.AIR);
				set(x, 6, s * 12, Stuff.AIR);
			}
		}
		for (int s : new int[] {-1, 1}) {
			set(x1 - 2, 1, s * 7, Stuff.POST);
			set(x1 - 2, 2, s * 7, Stuff.LANTERN);
			set(x0 + 2, 1, s * 6, Stuff.POST);
			set(x0 + 2, 2, s * 6, Stuff.LANTERN);
		}
		for (int z = -10; z <= 10; z++) {
			for (int y = 2; y <= 16; y++) {
				double q = z * z / 81.0 + (y - 9) * (y - 9) / 49.0;
				if (q < 1.0) {
					for (int x = x1; x <= X; x++) {
						set(x, y, z, x == x1 ? z % 4 == 0 || y == 9 ? Stuff.BRASS : Stuff.GLASS : Stuff.AIR);
					}
				} else if (q < 1.35) {
					set(x1, y, z, Stuff.BRASS);
				}
			}
		}
		// and one in the last bunk room
		fill(105, 1, 22, 105, 2, 22, Stuff.AIR);
		for (int z = 19; z <= 25; z++) {
			for (int x = 106; x <= X; x++) {
				// (wider as it goes, up to where the sun is)
				for (int y = 2; y <= 5 + (x - 106) / 3; y++) {
					set(x, y, z, x == 106 ? Stuff.GLASS : Stuff.AIR);
				}
			}
		}
	}

	/** Four bunks behind the wall on side {@code s}, in the room that begins at {@code x}. */
	private void bunkRoom(int x, int s, int y) {
		int near = PATROL_WIDE, far = near + 10;
		for (int i = 0; i <= BUNK_ROOM; i++) {
			for (int d = near; d <= far; d++) {
				boolean edge = i == 0 || i == BUNK_ROOM || d == near || d == far;
				for (int h = 0; h <= 7; h++) {
					set(x + i, y + h, s * d, h == 0 ? Stuff.PLANKS : h == 7 ? Stuff.CEILING : edge ? Stuff.WALL : Stuff.AIR);
				}
			}
		}
		for (int h = 1; h <= 4; h++) {
			set(x + 3, y + h, s * near, h == 4 ? Stuff.BRASS : Stuff.AIR);
			set(x + 4, y + h, s * near, h == 4 ? Stuff.BRASS : Stuff.AIR);
			if (h >= 3) {
				set(x + 1, y + h, s * near, Stuff.GLASS);
				set(x + 6, y + h, s * near, Stuff.GLASS);
			}
		}
		for (int k = 0; k < 2; k++) {
			int d = near + 3 + k * 4;
			set(x + 1, y + 1, s * d, Stuff.HEAD_W);
			set(x + 2, y + 1, s * d, Stuff.FOOT_W);
			set(x + 6, y + 1, s * d, Stuff.HEAD_E);
			set(x + 5, y + 1, s * d, Stuff.FOOT_E);
		}
		set(x + 1, y + 1, s * (near + 5), Stuff.BARREL);
		set(x + 6, y + 1, s * (near + 5), Stuff.DRAWERS);
		set(x + 6, y + 2, s * (near + 5), Stuff.LANTERN);
		set(x + 3, y + 6, s * (near + 5), Stuff.HANGING);
	}

	/** Off the ledge at {@link #UPPER}: the sick bay to the east, and to the west the workshop. */
	private void upper() {
		int y = UPPER;
		room(38, y, -11, 74, y + 9, 11, Stuff.FLOOR);
		passage(1, y, 38, 3);
		for (int x = 38; x < 74; x++) {
			for (int z = -1; z <= 1; z++) {
				set(x, y, z, Stuff.RUNNER);
			}
			for (int s : new int[] {-1, 1}) {
				int at = (x - 38) % 5;
				if (at == 3) {
					set(x, y + 1, s * 10, Stuff.HEAD_N.turned(s > 0 ? 2 : 0));
					set(x, y + 1, s * 9, Stuff.FOOT_N.turned(s > 0 ? 2 : 0));
				} else if (at == 1 && x > 40) {
					set(x, y + 1, s * 10, Stuff.DRAWERS);
					set(x, y + 2, s * 10, Stuff.LANTERN);
				} else if (at == 0 && x > 40) {
					fill(x, y + 1, Math.min(s * 8, s * 10), x, y + 3, Math.max(s * 8, s * 10), Stuff.POST);
				}
			}
		}
		for (int x = 46; x < 74; x += 9) {
			lamp(x, y + 6, 0, 1, y + 9);
		}
		for (int z = -5; z <= 5; z++) {
			set(73, y + 1, z, Math.abs(z) < 2 ? Stuff.CAULDRON : Stuff.WATER_JAR);
			set(73, y + 2, z, Math.abs(z) < 2 ? Stuff.AIR : Stuff.SHELF);
		}
		room(-70, y, -11, -38, y + 9, 11, Stuff.FLOOR);
		passage(3, y, 38, 3);
		for (int x = -68; x <= -42; x++) {
			for (int s : new int[] {-1, 1}) {
				int at = Math.floorMod(x, 6);
				set(x, y + 1, s * 10, s < 0 ? at == 0 ? Stuff.FURNACE : at == 3 ? Stuff.CAULDRON : Stuff.DESK : at < 4 ? Stuff.SHELF : Stuff.DRAWERS);
				if (s > 0) {
					set(x, y + 2, s * 10, Stuff.SHELF);
				} else if (at == 1 || at == 5) {
					set(x, y + 2, s * 10, Stuff.LANTERN);
				}
			}
			if (Math.floorMod(x, 9) < 5) {
				set(x, y + 1, -3, Math.floorMod(x, 9) == 2 ? Stuff.SMITHING : Stuff.DESK);
				set(x, y + 1, 4, Math.floorMod(x, 9) == 1 ? Stuff.CRAFTING : Math.floorMod(x, 9) == 3 ? Stuff.ANVIL : Stuff.DESK);
				if (Math.floorMod(x, 9) == 4) {
					set(x, y + 2, -3, Stuff.CANDLE);
				}
			}
		}
		for (int x = -64; x < -38; x += 9) {
			lamp(x, y + 6, 0, 1, y + 9);
			lamp(x, y + 6, 8, 1, y + 9);
			lamp(x, y + 6, -8, 1, y + 9);
		}
	}

	/** Something green, under glass on top of the rock, up a stair from the highest ledge. */
	private void garden() {
		int cz = GARDEN_Z, cy = GARDEN_FLOOR, r = GARDEN_WIDE;
		for (int x = -r - 14; x <= r + 14; x++) {
			for (int z = -r - 14; z <= r + 14; z++) {
				double d = round(x, z);
				for (int y = cy - 4; y <= cy + 42; y++) {
					double q = Math.sqrt(x * x + z * z + (y - cy) * (y - cy) * 1.15);
					if (y <= cy) {
						if (d < r + 2.0) {
							set(x, y, cz + z, d > r - 0.5 ? Stuff.PILLAR : y < cy ? Stuff.ROCK : d < 3.0 ? Stuff.RUNNER : Math.abs(x) <= 1 || Math.abs(z) <= 1 || Math.abs(d - 14.0) < 1.0 ? Stuff.FLOOR : Stuff.GRASS);
						}
					} else if (q < r - 0.5) {
						set(x, y, cz + z, Stuff.AIR);
					} else if (q < r + 0.6) {
						set(x, y, cz + z, Math.round(bearing(x, z)) % 30 < 3 || y == cy + 1 || y == cy + 13 ? Stuff.BRASS : Stuff.GLASS);
					} else if (q < r + 14.0 && y > cy + 2 && at(x, y, cz + z) == Stuff.ROCK) {
						set(x, y, cz + z, Stuff.AIR);
					}
				}
			}
		}
		java.util.Random random = new java.util.Random(5L);
		for (int i = 0; i < 64; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = 5.0 + random.nextDouble() * 18.0;
			int x = (int) (Math.sin(a) * d), z = (int) (Math.cos(a) * d), high = 5 + random.nextInt(4);
			if (at(x, cy, cz + z) != Stuff.GRASS || at(x, cy + 1, cz + z) != Stuff.AIR) {
				continue;
			}
			if (i % 5 != 0 || d > 17.0) {
				set(x, cy + 1, cz + z, i % 3 == 0 ? Stuff.LEAVES : Stuff.FLOWER);
				continue;
			}
			for (int y = 1; y <= high; y++) {
				set(x, cy + y, cz + z, Stuff.TRUNK);
			}
			for (int p = -3; p <= 3; p++) {
				for (int q = -3; q <= 3; q++) {
					for (int y = -2; y <= 2; y++) {
						if (p * p + q * q + y * y * 2 <= 10 && at(x + p, cy + high + y, cz + z + q) == Stuff.AIR) {
							set(x + p, cy + high + y, cz + z + q, Stuff.LEAVES);
						}
					}
				}
			}
		}
		for (int i = 0; i < 12; i++) {
			double a = Math.PI / 6.0 * i + 0.26;
			for (double d : new double[] {12.0, 23.0}) {
				int x = (int) Math.round(Math.sin(a) * d), z = (int) Math.round(Math.cos(a) * d);
				set(x, cy + 1, cz + z, Stuff.POST);
				set(x, cy + 2, cz + z, Stuff.LANTERN);
			}
		}
		set(0, cy + 1, cz, Stuff.BELL);
		// up from the ledge
		int y0 = WELL_TOP, rise = cy - y0, from = WELL + 4;
		for (int z = WELL; z <= cz - r + 2; z++) {
			int up = Math.max(0, Math.min(rise, z - from + 1));
			for (int x = -4; x <= 4; x++) {
				for (int h = -1; h <= 7; h++) {
					int y = y0 + up + h;
					boolean edge = Math.abs(x) == 4 || h == 7;
					if (h <= 0) {
						set(x, y, z, h == 0 && up > 0 && z - from + 1 <= rise && Math.abs(x) < 4 ? Stuff.STAIR_S : h == 0 && Math.abs(x) < 4 ? Stuff.RUNNER : Stuff.PILLAR);
					} else if (!edge) {
						set(x, y, z, Stuff.AIR);
					} else if (z <= cz - r - 1 && at(x, y, z) != Stuff.GLASS) {
						set(x, y, z, Math.floorMod(z, 6) == 0 ? Stuff.BRASS : Stuff.WALL);
					}
				}
			}
			if (Math.floorMod(z, 6) == 3 && z < cz - r - 1) {
				set(3, y0 + up + 5, z, Stuff.HANGING);
				set(3, y0 + up + 6, z, Stuff.BRASS);
				set(-3, y0 + up + 5, z, Stuff.HANGING);
				set(-3, y0 + up + 6, z, Stuff.BRASS);
			}
		}
		for (int h = 1; h <= 6; h++) {
			for (int x = -3; x <= 3; x++) {
				for (int z = WELL - 1; z <= WELL + 2; z++) {
					set(x, y0 + h, z, Stuff.AIR);
				}
			}
		}
	}

	/** A square stair beside the Well at (cx, cz), {@code in} the way back to the middle (1 or -1 both ways): from the training floor to the keep, out on every ledge. */
	private void stairs(int cx, int cz, int in) {
		shell(in, in, TRAINING, STAIRS - 3, 12);
		for (int y = TRAINING; y <= KEEP + 7; y++) {
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) {
					int ax = Math.abs(x), az = Math.abs(z);
					boolean wall = ax == 4 || az == 4, post = ax <= 1 && az <= 1;
					if (y > KEEP && !post) {
						continue;
					}
					set(cx + x, y, cz + z, y == TRAINING || wall && y <= KEEP ? Stuff.WALL : post ? Math.floorMod(y, STOREY) == 5 ? Stuff.LAMP : Stuff.PILLAR : Stuff.AIR);
				}
			}
		}
		// round from the corner nearest the Well: up three on each of three sides, and level along the fourth
		int[][] corner = {{2, 2}, {2, -3}, {-3, -3}, {-3, 2}};
		for (int y = TRAINING; y < KEEP; y += STOREY) {
			for (int side = 0; side < 3; side++) {
				for (int i = 0; i < 3; i++) {
					for (int w = 2; w <= 3; w++) {
						int x = side == 0 ? w : side == 1 ? 1 - i : -w, z = side == 0 ? 1 - i : side == 1 ? -w : i - 1, up = side * 3 + i;
						// (climbing north, west, then south; turned right round for the other stair)
						int way = side == 0 ? 0 : side == 1 ? 3 : 2;
						set(cx + in * x, y + up + 1, cz + in * z, Stuff.STAIR_N.turned(in > 0 ? way : way + 2));
						set(cx + in * x, y + up, cz + in * z, Stuff.PLANKS);
					}
				}
				for (int a = 0; a < 2; a++) {
					for (int b = 0; b < 2; b++) {
						set(cx + in * (corner[side + 1][0] + a), y + side * 3 + 3, cz + in * (corner[side + 1][1] + b), Stuff.PLANKS);
					}
				}
			}
			level(cx, cz, in, y);
		}
		level(cx, cz, in, KEEP);
		for (int i = -4; i <= 4; i++) {
			for (int k : new int[] {-4, 4}) {
				set(cx + i, KEEP + 1, cz + k, Stuff.RAIL);
				set(cx + k, KEEP + 1, cz + i, Stuff.RAIL);
			}
			if (Math.abs(i) < 4) {
				// (and between the level side and the drop)
				set(cx + in * i, KEEP + 1, cz + in, i >= 2 ? Stuff.RAIL : at(cx + in * i, KEEP + 1, cz + in));
			}
		}
		for (int floor : floors()) {
			wayIn(cx, cz, in, in, floor, STAIRS - 3);
		}
	}

	/** The level side of a stair, and the corner by the Well, at {@code y}. */
	private void level(int cx, int cz, int in, int y) {
		for (int x = -3; x <= 3; x++) {
			for (int z = 2; z <= 3; z++) {
				set(cx + in * x, y, cz + in * z, Stuff.PLANKS);
			}
		}
	}

	/** Three wide, from the corner of a stair or a lift at {@code near} off the middle both ways, to whatever's inside of it on {@code floor}. */
	private void wayIn(int cx, int cz, int inX, int inZ, int floor, int near) {
		int to = floor == TRAINING ? 12 : floor == KEEP ? 23 : 22;
		if (floor != KEEP) {
			set(-inX * 24, floor + 4, -inZ * 24, Stuff.LAMP);
		}
		for (int d = near + 1; d >= to; d--) {
			for (int w = -1; w <= 1; w++) {
				for (int v = 0; v < 2; v++) {
					int x = -inX * d + inX * (w > 0 ? w : 0) + v * inX * 0, z = -inZ * d + inZ * (w < 0 ? -w : 0);
					x = -inX * (d - (w > 0 ? 1 : 0) - (v > 0 && w >= 0 ? 1 : 0));
					z = -inZ * (d - (w < 0 ? 1 : 0) - (v > 0 && w < 0 ? 1 : 0));
					for (int h = 1; h <= 3; h++) {
						set(x, floor + h, z, Stuff.AIR);
					}
					if (at(x, floor, z) != Stuff.RUNNER && at(x, floor, z) != Stuff.PLANKS) {
						set(x, floor, z, Stuff.BRASS);
					}
				}
			}
		}
	}

	/** Walls round a way that would be out in the open, and lamps over it. */
	private void shell(int inX, int inZ, int floor, int near, int to) {
		for (int d = 15; d < near - 1; d += 4) {
			set(-inX * d, floor + 4, -inZ * d, Stuff.LAMP);
		}
		for (int d = to; d <= near + 1; d++) {
			for (int i = -3; i <= 3; i++) {
				for (int k = -3; k <= 3; k++) {
					int x = -inX * d + i, z = -inZ * d + k;
					for (int h = -1; h <= 4; h++) {
						if (at(x, floor + h, z) == Stuff.AIR && round(x, z) > 19.4 && !walked(x, floor, h, z, inX, inZ, near)) {
							set(x, floor + h, z, Stuff.WALL);
						}
					}
				}
			}
		}
	}

	private static boolean walked(int x, int floor, int h, int z, int inX, int inZ, int near) {
		int a = -inX * x, b = -inZ * z;
		return h >= 1 && h <= 3 && Math.abs(a - b) <= 2 && a <= near + 1 && b <= near + 1 && a + b >= 22;
	}

	/** A lift at (cx, cz): somewhere three wide to stand in, on every floor. */
	private void lift(int cx, int cz) {
		int inX = cx > 0 ? -1 : 1, inZ = cz > 0 ? -1 : 1;
		shell(inX, inZ, TRAINING, LIFT - 1, 12);
		for (int floor : floors()) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2, corner = Math.abs(x) == 2 && Math.abs(z) == 2;
					for (int h = 0; h <= 5; h++) {
						set(cx + x, floor + h, cz + z, h == 0 || h == 5 ? x == 0 && z == 0 ? Stuff.LAMP : Stuff.BRASS : corner ? Stuff.BRASS : !wall ? Stuff.AIR : floor == KEEP ? h == 1 || h == 4 ? Stuff.RAIL : Stuff.GLASS : Stuff.WALL);
					}
				}
			}
		}
		for (int floor : floors()) {
			wayIn(cx, cz, inX, inZ, floor, LIFT - 1);
		}
	}
}
