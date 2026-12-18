package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The board: one way of travelling unseen for everyone on the roads (Andy's A-Life picks b1-b7, 2026-12-18, after
 * STALKER's A-Life: "they operate the world with or without you").
 * <p>Whoever is on the road out of every player's sight (a caravan, a courier, an envoy, an elder, a family moving
 * house, a camp's hunting party or raiders, and the {@link Bands} of the board's own) is a record on paper, and the
 * board moves every one of them the same way:
 * <ul>
 * <li><b>Moving on</b> ({@link #move}): along a {@link Roads King's Road} where one runs their way, else straight
 * across the land, at their own pace.</li>
 * <li><b>Coming into sight</b> (b6, {@link #walkIn}): only with a player within {@link #APPEAR} blocks, on ground that is
 * loaded, and never where a player is looking: if the spot is in plain view they're put down further back along the way
 * they came, out of sight, and walk in from the edge; if every spot back is in plain view they wait there until the
 * player looks away. Back on paper once no player is within {@link #LEAVE}.</li>
 * <li><b>A budget</b> (b7): at most {@link #BUDGET} records are moved a tick, each one at most every {@link #NEAR_EVERY}
 * ticks with a player within {@link #NEAR} of it, every {@link #FAR_EVERY} ticks otherwise (moved the more each time, so
 * the pace is the same). One {@code [board]} line a game day in the log with the counts.</li>
 * </ul>
 * Each kind of traveller keeps its own record and its own business on arrival ({@link Traveller}); the board only moves
 * them, says when they come into sight, and knows where everyone is ({@link #unseen}), for those who meet on the road.
 * Cost: one list of the unseen rebuilt every {@link #REFRESH} ticks, and {@link #BUDGET} steps a tick at most.
 */
public final class Board {
	/** Into the world with a player this near (blocks); back on paper with none this near. */
	static final double APPEAR = 96.0, LEAVE = 128.0;
	/** Records moved a tick at most. */
	static final int BUDGET = 24;
	/** How often a record is moved (ticks): with a player this near it, and further off. */
	static final int NEAR_EVERY = 20, FAR_EVERY = 100;
	static final double NEAR = 512.0;
	/** The list of the unseen is rebuilt this often (ticks). */
	static final int REFRESH = 40;
	/** The most one step makes up for (ticks), so a record isn't thrown far after a long pause. */
	static final int MOST_DT = 600;
	/** Putting someone down out of sight: tried this far back along the way they came at each try (blocks), this many tries. */
	static final double BACK_STEP = 12.0;
	static final int BACK_TRIES = 5;
	/** A spot counts as in plain view to a player facing within this of it (cosine), with nothing in the way; always this near. */
	static final double FACING = 0.25, ALWAYS_SEEN = 8.0;
	/** Seen, a walker makes for a point this far ahead along the road. */
	static final double WAYPOINT = 16.0;
	/** Paces (blocks a tick, unseen): on foot, and the slower walk of old folk. */
	static final double FOOT = 0.12, SLOW_FOOT = 0.1;
	/** Two on the road this near each other, both going the same way, go together ({@link #company}). */
	static final double COMPANY = 32.0;
	static final long DAY = 24000L;

	/** One kind of traveller the board moves. */
	interface Traveller {
		/** Its name in the log. */
		String kind();

		/** Each of its records on the road out of the world now. */
		void each(MinecraftServer server, Consumer<Unseen> out);

		/** Record {@code id} moves on by {@code dt} ticks' worth: on along the way, into the world, or arrived. */
		void step(ServerLevel level, String id, int dt);
	}

	/**
	 * A traveller whose people can fight on paper ({@link Meetings}): who they are, and what's left of those who fall.
	 */
	interface Fights extends Traveller {
		/** Record {@code id}'s people, in a fixed order for this tick. */
		List<Fighter> fighters(ServerLevel level, String id);

		/** Those at {@code which} (indexes into {@link #fighters}) fall: taken out of the record, and what's left of them. */
		List<Fallen> fall(ServerLevel level, String id, List<Integer> which);

		/** Record {@code id} won a fight: its people grow (Andy's m1: "winners' fight skill grows"). */
		default void won(ServerLevel level, String id) {
		}

		/** Record {@code id} lost a fight and some of it got away: off it goes (a band makes for home). */
		default void fled(ServerLevel level, String id) {
		}

		/** Record {@code id} was beaten by robbers but some got away: what they carried that's taken. */
		default List<net.minecraft.world.item.ItemStack> robbed(ServerLevel level, String id) {
			return List.of();
		}
	}

	/** One who fights on paper: what they are, how strong ({@link Meetings#power}, at least 1), and their home faction (-1: none). */
	record Fighter(String kind, int power, int home) {
	}

	/**
	 * One who fell on paper: what they are, their home, their saved self (empty: only a name on paper, made when found), and
	 * what they carried (a carter's load, a courier's parcel).
	 */
	record Fallen(String kind, int home, net.minecraft.nbt.CompoundTag body, List<net.minecraft.world.item.ItemStack> goods) {
	}

	/**
	 * One record on paper: whose, its id among theirs, where it is and where it's going, its side ({@code "f:<id>"} for a
	 * faction's, {@code "camp:<id>"}, {@code "wild"} and so on), and how many it is.
	 */
	public record Unseen(Traveller by, String id, BlockPos at, BlockPos goal, String side, int size) {
		String key() {
			return this.by.kind() + ":" + this.id;
		}

		/** Its way across the land, flat (zero when it's not going anywhere). */
		Vec3 heading() {
			Vec3 way = new Vec3(this.goal.getX() - this.at.getX(), 0.0, this.goal.getZ() - this.at.getZ());
			return way.lengthSqr() < 1.0 ? Vec3.ZERO : way.normalize();
		}
	}

	private static final List<Traveller> TRAVELLERS = new ArrayList<>();
	private static List<Unseen> unseen = List.of();
	private static Map<String, Unseen> byKey = Map.of();
	private static final ArrayDeque<String> QUEUE = new ArrayDeque<>();
	private static final Map<String, Long> LAST = new HashMap<>();
	/** Today's counts for the daily line: steps made, come into sight, back on paper. */
	private static int steps, appeared, held;
	private static long lastDay = -1L;

	private Board() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Board::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			unseen = List.of();
			byKey = Map.of();
			QUEUE.clear();
			LAST.clear();
			steps = appeared = held = 0;
			lastDay = -1L;
			BoardPlaces.clear();
		});
	}

	/** {@code t} travels on the board from now on. */
	static void join(Traveller t) {
		TRAVELLERS.add(t);
	}

	/** Everyone on the road out of sight, as of the last look. */
	public static List<Unseen> unseen() {
		return unseen;
	}

	// ---- the tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % REFRESH == 0 || QUEUE.isEmpty() && !TRAVELLERS.isEmpty() && now % NEAR_EVERY == 0) {
			rebuild(server, now);
		}
		int done = 0, looked = 0, size = QUEUE.size();
		while (done < BUDGET && looked < size && !QUEUE.isEmpty()) {
			looked++;
			String key = QUEUE.poll();
			Unseen u = byKey.get(key);
			if (u == null) {
				continue;
			}
			QUEUE.add(key);
			long last = LAST.computeIfAbsent(key, k -> now);
			int every = near(level, Vec3.atBottomCenterOf(u.at()), NEAR) ? NEAR_EVERY : FAR_EVERY;
			if (now - last < every) {
				continue;
			}
			LAST.put(key, now);
			done++;
			steps++;
			try {
				u.by().step(level, u.id(), (int)Math.min(MOST_DT, now - last));
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[board] a {} on the road couldn't be moved", u.by().kind(), e);
			}
		}
		long day = now / DAY;
		if (day != lastDay) {
			if (lastDay >= 0) {
				log(server);
			}
			lastDay = day;
		}
	}

	private static void rebuild(MinecraftServer server, long now) {
		List<Unseen> all = new ArrayList<>();
		for (Traveller t : TRAVELLERS) {
			try {
				t.each(server, all::add);
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[board] the {} couldn't be listed", t.kind(), e);
			}
		}
		Map<String, Unseen> keys = new HashMap<>();
		for (Unseen u : all) {
			keys.put(u.key(), u);
			if (!byKey.containsKey(u.key())) {
				QUEUE.add(u.key());
				LAST.putIfAbsent(u.key(), now);
			}
		}
		unseen = List.copyOf(all);
		byKey = Map.copyOf(keys);
		QUEUE.removeIf(k -> !keys.containsKey(k));
		LAST.keySet().removeIf(k -> !keys.containsKey(k));
	}

	private static void log(MinecraftServer server) {
		Map<String, Integer> kinds = new TreeMap<>();
		for (Unseen u : unseen) {
			kinds.merge(u.by().kind(), 1, Integer::sum);
		}
		JaymosKingdoms.LOGGER.info("[board] places {} {}; on the road unseen {} {}; bands {}; {} steps, {} came into sight, {} waits out of sight today; met: {}; leavings waiting {}",
			BoardPlaces.all(server).size(), BoardPlaces.counts(server), unseen.size(), kinds, Bands.count(server), steps, appeared, held, Meetings.today(),
			Aftermaths.all(server).size());
		steps = appeared = held = 0;
	}

	// ---- the shared ways ------------------------------------------------------------------------------------------------

	/** Whether a player (not spectating) is within {@code range} of {@code at}, across the land. */
	static boolean near(ServerLevel level, Vec3 at, double range) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && Math.hypot(p.getX() - at.x, p.getZ() - at.z) < range) {
				return true;
			}
		}
		return false;
	}

	/** Someone in the world at {@code at} goes back on paper: no player within {@link #LEAVE}. */
	static boolean gone(ServerLevel level, Vec3 at) {
		return !near(level, at, LEAVE);
	}

	/**
	 * Where a record at {@code at}, bound for {@code goal}, comes into the world now (b6): the ground at {@code at}, or
	 * further back the way it came, loaded and out of every player's plain view. Null if no player is near enough
	 * ({@link #shouldHold} says whether it waits instead of moving on).
	 */
	static @Nullable BlockPos walkIn(ServerLevel level, BlockPos at, BlockPos goal) {
		Vec3 here = Vec3.atBottomCenterOf(at);
		if (!near(level, here, APPEAR)) {
			return null;
		}
		Vec3 back = new Vec3(at.getX() - goal.getX(), 0.0, at.getZ() - goal.getZ());
		if (back.lengthSqr() < 1.0) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			back = new Vec3(Math.cos(a), 0.0, Math.sin(a));
		}
		back = back.normalize();
		for (int i = 0; i < BACK_TRIES; i++) {
			BlockPos column = BlockPos.containing(here.add(back.scale(i * BACK_STEP)));
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!inPlainView(level, ground)) {
				appeared++;
				return ground;
			}
		}
		return null;
	}

	/**
	 * A record with a player near and no spot out of sight to come in at waits where it is (true), so it never walks
	 * through anyone unseen; one whose ground isn't loaded at all moves on (false).
	 */
	static boolean shouldHold(ServerLevel level, BlockPos at, BlockPos goal) {
		Vec3 here = Vec3.atBottomCenterOf(at);
		if (!near(level, here, APPEAR)) {
			return false;
		}
		Vec3 back = new Vec3(at.getX() - goal.getX(), 0.0, at.getZ() - goal.getZ());
		back = back.lengthSqr() < 1.0 ? Vec3.ZERO : back.normalize();
		for (int i = 0; i < BACK_TRIES; i++) {
			if (level.isPositionEntityTicking(BlockPos.containing(here.add(back.scale(i * BACK_STEP))))) {
				held++;
				return true;
			}
		}
		return false;
	}

	/** Whether a player could see someone standing on {@code ground}: facing it, nothing in the way; or right by it. */
	static boolean inPlainView(ServerLevel level, BlockPos ground) {
		Vec3 spot = Vec3.atBottomCenterOf(ground).add(0.0, 1.2, 0.0);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			Vec3 eye = p.getEyePosition();
			Vec3 to = spot.subtract(eye);
			double d = to.length();
			if (d > APPEAR + 16.0) {
				continue;
			}
			if (d < ALWAYS_SEEN) {
				return true;
			}
			if (p.getLookAngle().dot(to.scale(1.0 / d)) < FACING) {
				continue;
			}
			if (level.clip(new ClipContext(eye, spot, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** On from {@code at} toward {@code goal} by {@code step} blocks: along a King's Road where one runs that way, else straight. */
	static Vec3 move(ServerLevel level, Vec3 at, BlockPos goal, double step) {
		Vec3 to = Vec3.atBottomCenterOf(goal);
		double d = Math.hypot(at.x - to.x, at.z - to.z);
		if (d <= 1.0E-3) {
			return at;
		}
		Vec3 road = Roads.ahead(level, at, goal, step);
		return road != null ? road : at.add(to.subtract(at).multiply(1.0, 0.0, 1.0).scale(Math.min(1.0, step / d)));
	}

	/** The flat distance between two spots. */
	static double flat(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	/**
	 * (b1, the travellers joined up) Someone bigger on the road near {@code me} going the same way: a caravan, a band; a
	 * lone walker keeps their company, at their pace. Null if none. Of these only those that pass {@code with}.
	 */
	static @Nullable Unseen company(Unseen me, java.util.function.Predicate<Unseen> with) {
		Vec3 mine = me.heading();
		if (mine == Vec3.ZERO) {
			return null;
		}
		Unseen best = null;
		double bestD = COMPANY;
		for (Unseen u : unseen) {
			if (u.key().equals(me.key()) || u.size() <= me.size() || !with.test(u)) {
				continue;
			}
			double d = flat(u.at(), me.at());
			// (going their way: heading within about 35 degrees, and their goal no further from mine than the trip left)
			if (d < bestD && u.heading().dot(mine) > 0.82 && flat(u.goal(), me.goal()) < flat(me.at(), me.goal())) {
				best = u;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * On from {@code at} toward {@code goal} by {@code step}, for record {@code id} of {@code kind}: a lone walker
	 * ({@code lone}) who has company on the road ({@link #company}: a caravan, a band of travellers, not bandits nor beasts)
	 * keeps with it, catching up if behind; anyone else goes their own way ({@link #move}).
	 */
	static Vec3 onward(ServerLevel level, String kind, String id, Vec3 at, BlockPos goal, double step, boolean lone) {
		Unseen me = lone ? get(kind, id) : null;
		Unseen with = me == null ? null : company(me, u -> friendly(u.side()));
		if (with != null) {
			Vec3 there = Vec3.atBottomCenterOf(with.at());
			Vec3 way = there.subtract(at).multiply(1.0, 0.0, 1.0);
			double d = way.length();
			return d <= step * 2.0 ? there : at.add(way.scale(step * 1.5 / d));
		}
		return move(level, at, goal, step);
	}

	/** Travellers a lone walker would keep company with: not a camp's, not the wild's. */
	static boolean friendly(String side) {
		return !side.startsWith("camp:") && !side.equals("wild");
	}

	/** The record {@code key} ({@link Unseen#key}) as of the last look, or null. */
	static @Nullable Unseen get(String kind, String id) {
		return byKey.get(kind + ":" + id);
	}
}
