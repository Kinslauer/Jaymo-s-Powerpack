package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Towns plan their own streets (Villager Legion pick p2, Andy's note: "the npcs should be able to plan and build proper
 * streets too"). A kingdom, fiefdom or village whose builders site its buildings ({@link Planner}) lays out its street
 * network itself before it sites much more, all of it laid by its builders as a lord's street is ({@link Streets}):
 * <ul>
 * <li><b>Main streets</b> out from its seat: to each gate of a walled town's newest ring ({@link WalledTowns}: its gates
 * stand in front, to the right, behind and to the left, where its own gate-to-gate roads run), else to where each King's
 * Road that comes to it begins past the town ({@link Roads#TOWN_CLEAR}), else (no road yet) one high street across it.
 * Five blocks wide in a kingdom or fiefdom, three in a village.</li>
 * <li><b>Side streets</b> off its laid main streets as it grows: one for every {@link #BUILDINGS_PER_SIDE} buildings its
 * builders have put up, at most {@link #MOST_SIDES}, each {@link #SIDE_LENGTH} blocks out square to a main street, spaced
 * along it and kept inside its land (and inside a walled town's wall).</li>
 * <li>Once a street is laid, the town's buildings near it are joined to it by a footpath from their door
 * ({@link Streets#footpath}).</li>
 * </ul>
 * Each street finds its way as a drawn one does ({@link StreetRoutes}): never across a building or what a player placed,
 * following the ground. A street the town found no way for is kept (unshown) so it isn't tried again; it tries at most
 * {@link #MOST_TRIES} of its own. A town whose lords draw or remove streets on its plan ({@link Streets.Plan#lords}) leaves
 * its streets to them. Looked at every {@link #ROUND_TICKS} for each town, a town at a time spread over the round, only
 * where its seat is loaded and only one street of a town routed at a time.
 */
final class TownStreets {
	/** Each town's turn comes round this often (ticks); towns are looked at every {@link #STEP_TICKS}, spread over the round. */
	static final int ROUND_TICKS = 600, STEP_TICKS = 20;
	/** Side streets: one for every this many of the town's buildings, at most this many, this long, this far apart along a main street. */
	static final int BUILDINGS_PER_SIDE = 4, MOST_SIDES = 8, SIDE_LENGTH = 28, SIDE_SPACING = 16;
	/** A side street's start this far along its main street at least, and this far short of its end. */
	static final int SIDE_FROM = 14, SIDE_SHORT = 8;
	/** Its own streets tried, at most; main streets out, at most. */
	static final int MOST_TRIES = 20, MOST_EXITS = 4;
	/** Two exits this close in bearing (degrees) are one. */
	static final double EXIT_APART = 35.0;
	/** With no road out: the high street's half length, at most and at least. */
	static final int HIGH_STREET_MOST = 40, HIGH_STREET_LEAST = 18;
	/** A main street ending within this of an exit (blocks) is that exit's; a side street starting within this of another's is the same. */
	static final int SAME_END = 12, SAME_SIDE = 10;
	/** A building's door this near a street is joined to it; at most this many joined when a street is laid. */
	static final int JOIN_REACH = 14, JOIN_MOST = 24;
	/** Kept off a walled town's wall by this much. */
	static final int WALL_KEEP = 4;

	private TownStreets() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			long now = server.getTickCount();
			if (now % STEP_TICKS != 0) {
				return;
			}
			int rounds = ROUND_TICKS / STEP_TICKS;
			long step = now / STEP_TICKS;
			for (Faction f : Factions.all(server)) {
				if (Math.floorMod(step + f.id(), rounds) == 0) {
					plan(server, f);
				}
			}
		});
	}

	/** The kinds of settlement that plan their own streets. */
	private static boolean plans(Faction f) {
		return f.type() == FactionType.KINGDOM || f.type() == FactionType.FIEFDOM || f.type() == FactionType.VILLAGE;
	}

	/** {@code f}'s turn: its next street of its own, if it wants one and has none being routed. */
	private static void plan(MinecraftServer server, Faction f) {
		if (f.fallen() || !plans(f) || Blueprint.catalogue(f.type()).isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (!level.isPositionEntityTicking(f.seat()) || StreetRoutes.busy(f.id())) {
			return;
		}
		Streets.Plan plan = Streets.plan(server, f.id());
		if (plan.lords() || plan.tries() >= MOST_TRIES) {
			return;
		}
		for (Streets.Street s : plan.streets()) {
			if (s.state() == Streets.ROUTING) {
				return;
			}
		}
		int width = f.type().isRealm() ? Streets.WIDE : Streets.NARROW;
		// main streets out first
		List<Streets.Street> mains = new ArrayList<>();
		for (Streets.Street s : plan.streets()) {
			if (s.kind() == Streets.MAIN) {
				mains.add(s);
			}
		}
		for (int[] exit : exits(level, f)) {
			if (taken(mains, exit)) {
				continue;
			}
			BlockPos seat = f.seat();
			double dx = exit[0] - seat.getX(), dz = exit[1] - seat.getZ(), len = Math.max(1.0, Math.hypot(dx, dz));
			int out = Planner.SEAT_CLEAR + 2;
			int sx = seat.getX() + (int)Math.round(dx / len * out), sz = seat.getZ() + (int)Math.round(dz / len * out);
			start(level, f, Streets.MAIN, width, List.of(sx, sz, exit[0], exit[1]));
			return;
		}
		// then, once they're laid (or found no way), side streets as it grows
		boolean laid = false;
		for (Streets.Street s : mains) {
			if (s.state() == Streets.WAITING) {
				return;
			}
			laid |= s.state() == Streets.LAID;
		}
		if (!laid) {
			return;
		}
		int sides = 0;
		List<BlockPos> starts = new ArrayList<>();
		for (Streets.Street s : plan.streets()) {
			if (s.kind() == Streets.SIDE) {
				sides++;
				if (s.via().size() >= 2) {
					starts.add(new BlockPos(s.via().get(0), 0, s.via().get(1)));
				}
			}
		}
		int built = 0;
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (b.ruined() == 0 && !Enclosure.piece(b.entry())) {
				built++;
			}
		}
		if (sides >= Math.min(MOST_SIDES, built / BUILDINGS_PER_SIDE)) {
			return;
		}
		int[] side = side(level, f, mains, starts);
		if (side != null) {
			start(level, f, Streets.SIDE, Streets.NARROW, List.of(side[0], side[1], side[2], side[3]));
		}
	}

	/** A street of {@code f}'s own through {@code via} (x, z pairs), set to be routed; one more tried. */
	private static void start(ServerLevel level, Faction f, int kind, int width, List<Integer> via) {
		MinecraftServer server = level.getServer();
		Streets.Plan plan = Streets.plan(server, f.id());
		if (plan.streets().size() >= Streets.MOST_STREETS) {
			return;
		}
		Streets.Street street = Streets.Street.drawn(plan.nextId(), kind, width, via);
		Streets.update(server, f.id(), p -> p.with(street).tried());
		StreetRoutes.queue(level, f, street, false);
		JaymosKingdoms.LOGGER.debug("{} plans its own {} street {} from {},{} to {},{}", f.name(), kind == Streets.MAIN ? "main" : "side", street.id(),
			via.get(0), via.get(1), via.get(2), via.get(3));
	}

	/** A main street already runs (or tried to run) to {@code exit}. */
	private static boolean taken(List<Streets.Street> mains, int[] exit) {
		for (Streets.Street s : mains) {
			int n = s.via().size();
			if (n >= 2 && Math.hypot(s.via().get(n - 2) - exit[0], s.via().get(n - 1) - exit[1]) <= SAME_END) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Where {@code f}'s main streets run out to (x, z): its newest wall's gates, else where each King's Road to it begins past
	 * the town, else both ends of a high street across it; at most {@link #MOST_EXITS}, none two close in bearing.
	 */
	static List<int[]> exits(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		BlockPos seat = f.seat();
		List<int[]> out = new ArrayList<>();
		if (WalledTowns.walled(server, f)) {
			int r = WalledTowns.radius(level, f);
			if (r > 0) {
				// (through each gate, just past it)
				CampBuildings.Placer frame = new CampBuildings.Placer(seat, WalledTowns.frontOf(server, f), 0);
				for (int[] o : new int[][] {{0, -(r + 3)}, {r + 3, 0}, {0, r + 3}, {-(r + 3), 0}}) {
					BlockPos at = frame.at(o[0], 0, o[1]);
					out.add(new int[] {at.getX(), at.getZ()});
				}
				return out;
			}
		}
		for (Roads.Road road : Roads.network(server).roads()) {
			if (road.a() != f.id() && road.b() != f.id() || road.points().size() < 2) {
				continue;
			}
			List<Long> pts = road.points();
			boolean fromA = road.a() == f.id();
			for (int k = 0; k < pts.size(); k++) {
				long p = pts.get(fromA ? k : pts.size() - 1 - k);
				int x = BlockPos.getX(p), z = BlockPos.getZ(p);
				if (Math.hypot(x - seat.getX(), z - seat.getZ()) >= Roads.TOWN_CLEAR + 2) {
					if (apart(out, seat, x, z) && out.size() < MOST_EXITS) {
						out.add(new int[] {x, z});
					}
					break;
				}
			}
		}
		if (out.isEmpty()) {
			// no road yet: one high street through the town
			int half = Mth.clamp(Planner.landRadius(f) - 6, HIGH_STREET_LEAST, HIGH_STREET_MOST);
			double a = (f.id() * 0.618) % 1.0 * Math.PI;
			int dx = (int)Math.round(Math.cos(a) * half), dz = (int)Math.round(Math.sin(a) * half);
			out.add(new int[] {seat.getX() + dx, seat.getZ() + dz});
			out.add(new int[] {seat.getX() - dx, seat.getZ() - dz});
		}
		return out;
	}

	/** ({@code x}, {@code z}) bears more than {@link #EXIT_APART} from every exit in {@code out}, seen from {@code seat}. */
	private static boolean apart(List<int[]> out, BlockPos seat, int x, int z) {
		double a = Math.atan2(z - seat.getZ(), x - seat.getX());
		for (int[] o : out) {
			double b = Math.atan2(o[1] - seat.getZ(), o[0] - seat.getX());
			double d = Math.abs(Mth.wrapDegrees(Math.toDegrees(a - b)));
			if (d < EXIT_APART) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The next side street off one of {@code mains} (laid ones), {start x, start z, end x, end z}: from beside a main street
	 * every {@link #SIDE_SPACING} blocks along it, by turns to its left and right, {@link #SIDE_LENGTH} out square to it
	 * (shorter where the land or a walled town's wall ends), not where one starts already; null if there's no place left.
	 */
	private static int @Nullable [] side(ServerLevel level, Faction f, List<Streets.Street> mains, List<BlockPos> starts) {
		MinecraftServer server = level.getServer();
		boolean walled = WalledTowns.walled(server, f);
		double reach = walled ? WalledTowns.radius(level, f) - WALL_KEEP : Planner.landRadius(f);
		BlockPos seat = f.seat();
		for (int i = SIDE_FROM; ; i += SIDE_SPACING) {
			boolean any = false;
			for (Streets.Street main : mains) {
				List<Long> c = main.centre();
				if (main.state() != Streets.LAID || i >= c.size() - SIDE_SHORT) {
					continue;
				}
				any = true;
				int half = main.width() / 2;
				for (int side : new int[] {1, -1}) {
					BlockPos from = Streets.beside(c, i, side * (half + 1));
					BlockPos away = Streets.beside(c, i, side * (half + 1 + SIDE_LENGTH));
					if (near(starts, from)) {
						continue;
					}
					// (shortened to stay inside its land, or its wall)
					double dx = away.getX() - from.getX(), dz = away.getZ() - from.getZ();
					int length = SIDE_LENGTH;
					while (length > SIDE_LENGTH / 2
						&& Math.hypot(from.getX() + dx * length / SIDE_LENGTH - seat.getX(), from.getZ() + dz * length / SIDE_LENGTH - seat.getZ()) > reach) {
						length -= 2;
					}
					int ex = from.getX() + (int)Math.round(dx * length / SIDE_LENGTH), ez = from.getZ() + (int)Math.round(dz * length / SIDE_LENGTH);
					if (Math.hypot(ex - seat.getX(), ez - seat.getZ()) > reach || !Streets.onLand(f, from.getX(), from.getZ()) && !walled) {
						continue;
					}
					return new int[] {from.getX(), from.getZ(), ex, ez};
				}
			}
			if (!any) {
				return null;
			}
		}
	}

	private static boolean near(List<BlockPos> starts, BlockPos at) {
		for (BlockPos s : starts) {
			if (Math.hypot(s.getX() - at.getX(), s.getZ() - at.getZ()) <= SAME_SIDE) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Street {@code s} of {@code f} is laid ({@link Streets#laid}): each of its buildings whose door is within
	 * {@link #JOIN_REACH} of a street, and not on it already, gets a footpath to it.
	 */
	static void laid(ServerLevel level, Faction f, Streets.Street s) {
		MinecraftServer server = level.getServer();
		int joined = 0;
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (joined >= JOIN_MOST) {
				break;
			}
			if (b.ruined() != 0 || Enclosure.piece(b.entry()) || Wings.ID.equals(b.entry()) || "gatehouse".equals(b.entry())) {
				continue;
			}
			int mx = (b.min().getX() + b.max().getX()) / 2, mz = (b.min().getZ() + b.max().getZ()) / 2;
			BlockPos near = Streets.nearest(server, f, mx, mz, JOIN_REACH + Math.max(b.max().getX() - b.min().getX(), b.max().getZ() - b.min().getZ()));
			if (near == null) {
				continue;
			}
			// its door: the middle of its front, as it was turned; else the side facing the street
			Direction front = b.rotation().map(r -> r.rotate(Direction.NORTH))
				.orElse(Direction.getApproximateNearest(near.getX() - mx, 0, near.getZ() - mz));
			BlockPos door = Streets.door(b.min(), b.max(), front);
			BlockPos to = Streets.nearest(server, f, door.getX(), door.getZ(), JOIN_REACH);
			if (to == null || Math.abs(to.getX() - door.getX()) + Math.abs(to.getZ() - door.getZ()) <= 1) {
				continue;
			}
			if (Streets.footpath(level, door, to) > 0) {
				joined++;
			}
		}
		if (joined > 0) {
			JaymosKingdoms.LOGGER.debug("{} joined {} buildings to its street {}", f.name(), joined, s.id());
		}
	}
}
