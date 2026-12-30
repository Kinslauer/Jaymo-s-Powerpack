package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Spot;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Stuff;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.jspecify.annotations.Nullable;

/**
 * The way from anywhere in the Farwatch's hold to anywhere else on foot, going by its {@link HoldPlan}: up and down its stairs, keeping off the walls
 * and the ledges' edges where there's room, and by the lifts when that's shorter. There's nothing of the game in here; a long way takes some tens of milliseconds,
 * so not on the server's own thread.
 */
public final class HoldWays {
	/** What a step by a wall costs over a step in the open, what a lift costs, and how many places are looked at before it gives up. */
	private static final double BY_WALL = 0.6, RIDE = 14.0;
	private static final int MOST = 120000;
	private static final int WIDE = HoldPlan.X * 2 + 1, LONG = HoldPlan.Z * 2 + 1;
	/** The four ways first, then the corners. */
	private static final int[][] AROUND = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	/** A place on the way: whose block the feet are in, and how high they are. */
	public record Step(int x, double y, int z) {
		public double off(double px, double py, double pz) {
			double dx = this.x + 0.5 - px, dy = this.y - py, dz = this.z + 0.5 - pz;
			return dx * dx + dy * dy + dz * dz;
		}
	}

	private record Reached(int at, double far) {
	}

	private HoldWays() {
	}

	// ---------------------------------------------------------------- where somebody can stand

	/** How something is to walk into: 0 nothing there, 1 a whole block, 2 half of one (a stair, a seat, a bed), 3 whole but not to be stood on. */
	private static int kind(Stuff stuff) {
		return switch (stuff) {
			case AIR, CANDLE, CHAIN, HANGING, LANTERN, MAT, BOARD_N, BOARD_E, BOARD_S, BOARD_W -> 0;
			case STEP -> 2;
			case RAIL, BARS, POST, FLOWER -> 3;
			default -> stuff.way() >= 0 && stuff.ordinal() < Stuff.BOARD_N.ordinal() ? 2 : 1;
		};
	}

	private static int kind(HoldPlan plan, int x, int y, int z) {
		return kind(plan.at(x, y, z));
	}

	private static boolean stair(HoldPlan plan, int x, int y, int z) {
		Stuff stuff = plan.at(x, y, z);
		return stuff.ordinal() >= Stuff.STAIR_N.ordinal() && stuff.ordinal() <= Stuff.STAIR_W.ordinal();
	}

	/** Whether somebody can stand with their feet in (x, y, z): on stairs or a whole floor, not on the furniture. */
	static boolean stands(HoldPlan plan, int x, int y, int z) {
		if (stair(plan, x, y, z) || plan.at(x, y, z) == Stuff.STEP) {
			return kind(plan, x, y + 1, z) == 0 && kind(plan, x, y + 2, z) == 0;
		}
		return kind(plan, x, y, z) == 0 && kind(plan, x, y + 1, z) == 0 && kind(plan, x, y - 1, z) == 1 && !furniture(plan.at(x, y - 1, z));
	}

	private static boolean furniture(Stuff stuff) {
		return switch (stuff) {
			case DESK, COUNTER, BARREL, BELL, FURNACE, SMOKER, ANVIL, SMITHING, CRAFTING, CAULDRON, WATER_JAR, CORE, LEAVES -> true;
			default -> false;
		};
	}

	/** Twice how high somebody's feet are there. */
	private static int high(HoldPlan plan, int x, int y, int z) {
		return kind(plan, x, y, z) == 2 ? 2 * y + 1 : 2 * y;
	}

	private static int index(int x, int y, int z) {
		return ((y - HoldPlan.LOW) * LONG + z + HoldPlan.Z) * WIDE + x + HoldPlan.X;
	}

	private static int x(int at) {
		return at % WIDE - HoldPlan.X;
	}

	private static int y(int at) {
		return at / WIDE / LONG + HoldPlan.LOW;
	}

	private static int z(int at) {
		return at / WIDE % LONG - HoldPlan.Z;
	}

	/** The nearest place to {@code spot} that can be stood in, or -1. */
	static int near(HoldPlan plan, Spot spot) {
		int cx = (int) Math.floor(spot.x()), cy = (int) Math.floor(spot.y() + 0.01), cz = (int) Math.floor(spot.z()), best = -1, least = Integer.MAX_VALUE;
		for (int x = cx - 3; x <= cx + 3; x++) {
			for (int y = cy - 3; y <= cy + 1; y++) {
				for (int z = cz - 3; z <= cz + 3; z++) {
					int off = (x - cx) * (x - cx) + (y - cy) * (y - cy) * 2 + (z - cz) * (z - cz);
					if (off < least && HoldPlan.within(x, y, z) && y - 1 >= HoldPlan.LOW && stands(plan, x, y, z)) {
						least = off;
						best = index(x, y, z);
					}
				}
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- the way

	/** Whether there's a step from (x, y, z) to (x + dx, to, z + dz). */
	private static boolean steps(HoldPlan plan, int x, int y, int z, int nx, int ny, int nz) {
		if (!HoldPlan.within(nx, ny, nz) || !stands(plan, nx, ny, nz)) {
			return false;
		}
		int up = high(plan, nx, ny, nz) - high(plan, x, y, z);
		if (Math.abs(up) > 2) {
			return false;
		}
		if (Math.abs(up) == 2 && !stair(plan, x, y, z) && !stair(plan, nx, ny, nz) && !stair(plan, x, y - 1, z) && !stair(plan, nx, ny - 1, nz)) {
			return false;
		}
		return ny <= y || kind(plan, x, y + 2, z) == 0;
	}

	/** From {@code from} to {@code to}, both ends counted; by the lifts too, if {@code lifts}. Empty when there's no way. */
	public static List<Step> way(HoldPlan plan, Spot from, Spot to, boolean lifts) {
		int start = near(plan, from), end = near(plan, to);
		if (start < 0 || end < 0) {
			return List.of();
		}
		int ex = x(end), ey = y(end), ez = z(end);
		Map<Integer, Double> far = new HashMap<>();
		Map<Integer, Integer> before = new HashMap<>();
		PriorityQueue<Reached> open = new PriorityQueue<>((a, b) -> Double.compare(a.far, b.far));
		far.put(start, 0.0);
		open.add(new Reached(start, 0.0));
		int looked = 0;
		while (!open.isEmpty() && looked++ < MOST) {
			int at = open.poll().at;
			if (at == end) {
				return back(plan, before, end);
			}
			int x = x(at), y = y(at), z = z(at);
			double now = far.get(at);
			for (int i = 0; i < AROUND.length; i++) {
				int nx = x + AROUND[i][0], nz = z + AROUND[i][1];
				for (int ny = y - 1; ny <= y + 1; ny++) {
					if (!steps(plan, x, y, z, nx, ny, nz)) {
						continue;
					}
					if (i >= 4 && (ny != y || !stands(plan, nx, y, z) || !stands(plan, x, y, nz))) {
						// (no cutting a corner, nor going slantwise on a stair)
						continue;
					}
					double cost = now + (i < 4 ? 1.0 : 1.42) + (open(plan, nx, ny, nz) ? 0.0 : BY_WALL);
					reach(open, far, before, at, index(nx, ny, nz), cost, left(nx, ny, nz, ex, ey, ez, lifts));
				}
			}
			int lift = lifts ? lift(x, z) : -1, floor = lift < 0 ? -1 : floor(y - 1);
			if (floor >= 0 && Math.abs(x) == HoldPlan.LIFT && Math.abs(z) == HoldPlan.LIFT) {
				for (int other : HoldPlan.floors()) {
					if (other != y - 1) {
						reach(open, far, before, at, index(x, other + 1, z), now + RIDE, left(x, other + 1, z, ex, ey, ez, true));
					}
				}
			}
		}
		return List.of();
	}

	private static void reach(PriorityQueue<Reached> open, Map<Integer, Double> far, Map<Integer, Integer> before, int from, int to, double cost, double left) {
		Double was = far.get(to);
		if (was == null || cost < was - 1.0E-9) {
			far.put(to, cost);
			before.put(to, from);
			open.add(new Reached(to, cost + left));
		}
	}

	/** At least so far still to go. */
	private static double left(int x, int y, int z, int ex, int ey, int ez, boolean lifts) {
		double flat = Math.sqrt((x - ex) * (x - ex) + (z - ez) * (z - ez));
		return lifts ? flat : Math.max(flat, Math.abs(y - ey));
	}

	/** Whether there's room to stand all round. */
	private static boolean open(HoldPlan plan, int x, int y, int z) {
		for (int i = 0; i < 4; i++) {
			int nx = x + AROUND[i][0], nz = z + AROUND[i][1];
			if (!stands(plan, nx, y, nz) && !stands(plan, nx, y - 1, nz) && !stands(plan, nx, y + 1, nz)) {
				return false;
			}
		}
		return true;
	}

	private static List<Step> back(HoldPlan plan, Map<Integer, Integer> before, int end) {
		List<Step> way = new ArrayList<>();
		for (Integer at = end; at != null; at = before.get(at)) {
			int x = x(at), y = y(at), z = z(at);
			way.add(new Step(x, high(plan, x, y, z) / 2.0, z));
		}
		return List.copyOf(way.reversed());
	}

	// ---------------------------------------------------------------- the lifts

	/** Which of the two lifts (x, z) is in, whatever floor it's on, or -1. */
	public static int lift(int x, int z) {
		return Math.abs(x - HoldPlan.LIFT) <= 1 && Math.abs(z + HoldPlan.LIFT) <= 1 ? 0 : Math.abs(x + HoldPlan.LIFT) <= 1 && Math.abs(z - HoldPlan.LIFT) <= 1 ? 1 : -1;
	}

	/** The middle of lift {@code lift} on the floor at {@code y}, looking out. */
	public static Spot booth(int lift, int y) {
		int s = lift == 0 ? 1 : -1;
		return new Spot(s * HoldPlan.LIFT + 0.5, y + 1.0, -s * HoldPlan.LIFT + 0.5, lift == 0 ? 45.0F : -135.0F);
	}

	/** Which of {@link HoldPlan#floors} is at {@code y}, or -1. */
	public static int floor(int y) {
		int[] floors = HoldPlan.floors();
		for (int i = 0; i < floors.length; i++) {
			if (floors[i] == y) {
				return i;
			}
		}
		return -1;
	}

	/** Somewhere to go, for whoever asks at the front desk. */
	public enum Place {
		BAY, CASES, TABLE, ARCHIVE, PATROL, DOORS, CELLS, HEARING, SNUFFERS, SICK_BAY, WORKSHOP, GARDEN, TRAINING, ROOMS, LOOKOUT, FINDS, WATCH, WARRANTS, FILES;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		public Spot spot() {
			return switch (this) {
				case BAY -> HoldPlan.door();
				case CASES -> new Spot(36.5, 1.0, HoldPlan.CASES_Z + 0.5, -90.0F);
				case TABLE -> new Spot(0.5, 1.0, -11.5, 0.0F);
				case ARCHIVE -> new Spot(-50.5, HoldPlan.ARCHIVE_FLOOR + 1.0, 0.5, 90.0F);
				case PATROL -> new Spot(46.5, 1.0, 5.5, 0.0F);
				case DOORS -> new Spot(0.5, 1.0, 42.5, 0.0F);
				case CELLS -> new Spot(43.5, HoldPlan.CELLS_FLOOR + 1.0, 0.5, -90.0F);
				case HEARING -> new Spot(0.5, HoldPlan.HEARING_FLOOR + 1.0, HoldPlan.HEARING_Z + 14.5, 180.0F);
				case SNUFFERS -> new Spot(0.5, HoldPlan.WELL_FLOOR + 1.0, -21.5, 0.0F);
				case SICK_BAY -> new Spot(44.5, HoldPlan.UPPER + 1.0, 0.5, -90.0F);
				case WORKSHOP -> new Spot(-42.5, HoldPlan.UPPER + 1.0, 0.5, 90.0F);
				case GARDEN -> new Spot(0.5, HoldPlan.GARDEN_FLOOR + 1.0, HoldPlan.GARDEN_Z - 20.5, 0.0F);
				case TRAINING -> new Spot(0.5, HoldPlan.TRAINING + 1.0, 12.5, 180.0F);
				// (whoever asks is shown their own: HoldGuide)
				case ROOMS -> HoldPlan.own(0);
				case FINDS -> new Spot(6.5, 1.0, HoldPlan.HALL_FRONT + 12.5, 0.0F);
				case WATCH -> new Spot(-5.5, 1.0, HoldPlan.HALL_FRONT + 12.5, 0.0F);
				case WARRANTS -> new Spot(11.5, 1.0, HoldPlan.HALL_FRONT + 12.5, 0.0F);
				case FILES -> new Spot(-61.5, HoldPlan.ARCHIVE_FLOOR + 1.0, 0.5, -90.0F);
				case LOOKOUT -> new Spot(0.5, HoldPlan.KEEP_LOOKOUT + 1.0, 10.5, 0.0F);
			};
		}

		static @Nullable Place of(int i) {
			return i >= 0 && i < values().length ? values()[i] : null;
		}
	}
}
