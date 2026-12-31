package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-20, a clip of an empty throne room): "why is the throneroom empty?"
 * <p>
 * A realm's guards are posted two to its throne room and three at its gate ({@code KingdomEvents.guardPost}). The folk
 * guards were held to those posts by their home; now a realm's guards are MCA villagers, and MCA's brain
 * pays no heed to a home, so its hall and gate guards wandered off with MCA's town patrol and nothing ever brought them
 * back: the throne room had nobody at all once the ruler left it. Now a guard posted in the hall or at the gate is held
 * there while on duty ({@link #step}): strayed off, they walk back; at the post, they stand their watch.
 * <p>
 * And the night watch: those posted guards keep it from dusk to dawn ({@link #nightWatch}), so the throne room and the
 * gate are never left empty at night. Their hours among their people (their shift off by day, and the evening) stay
 * as they were; the town's other guards still have the night off.
 * <p>
 * Two watches (Andy's picks n4 to n6, 2026-12-22): the first from dusk to midnight, the second from midnight to dawn. Half
 * the posted guards take each, the other half sleeping, in the barracks' beds or at home ({@link NightRest}). Each watch
 * keeps every post if it has the guards: the gate first, then one in the hall (never none), the rest of the gate, the
 * door of the ruler's bedchamber, the rest of the hall ({@link #posts}). At midnight the relief comes to each post; the
 * two have a word, and the one relieved goes to bed. A guard is woken for the second watch.
 */
public final class HallWatch {
	/** How far from their post a hall guard, and a gate guard, may be before they walk back to it (blocks). */
	static final double HALL_LEASH = 2.5, GATE_LEASH = 3.5;
	/** A guard is the hall's when their home is this near its middle, and with at most this home radius; the gate's likewise. */
	static final double HALL_NEAR = 6.0, GATE_NEAR = 4.0;
	static final int HALL_RADIUS = 5, GATE_RADIUS = 8;
	/** The night watch, by the time of day: from dusk until dawn, the second watch from midnight. */
	static final long WATCH_FROM = 12000L, MIDNIGHT = 18000L, WATCH_TO = Royals.DAWN;
	/** The first watch keeps its post past midnight until its relief comes, at most this long (ticks). */
	static final long RELIEF_WAIT = 600L;
	/** A guard counts on the roster while seen at their post's step within this long (ticks); the roster is made again this often. */
	static final long SEEN_FOR = 400L, ROSTER_EVERY = 20L;
	/** How far the relief's word carries; lines each (lang {@code watch.jaymoskingdoms.relief.N}, {@code .relieved.N}). */
	static final double WORD_RANGE = 12.0;
	static final int LINES = 4;
	/** How fast they go back to their post. */
	static final double RETURN_SPEED = 0.7;
	/** At their post, they watch a player this near. */
	static final double LOOK_RANGE = 8.0;
	/**
	 * The way back to their post is asked for at most this often (ticks), and with no way there (their post walled off, or
	 * out past the land loaded) not again for {@link #NO_WAY_WAIT}: a search that finds no way is the dearest there is, and
	 * a failed one leaves the navigation done, which asked again on the very next tick.
	 */
	static final int ASK_EVERY = 20, NO_WAY_WAIT = 200;
	/** When each guard may next ask the way back to their post (game time). */
	private static final Map<PathfinderMob, Long> NEXT_ASK = new WeakHashMap<>();
	/** Each realm's posted guards lately seen: their own post (home), whether it's the hall's, and when. */
	private record Seen(BlockPos home, boolean hall, long at) {
	}

	private static final Map<Integer, Map<UUID, Seen>> SEEN = new HashMap<>();

	/** A realm's night roster: its posted guards in order, and the posts each watch keeps, in order. */
	private record Roster(List<UUID> guards, List<BlockPos> posts, long at) {
	}

	private static final Map<Integer, Roster> ROSTERS = new HashMap<>();
	/** Who's been relieved this night (until dawn, game time). */
	private static final Map<UUID, Long> RELIEVED = new HashMap<>();

	/** A guard's night: their watch (0 the first, 1 the second), their place in it, and the post they keep. */
	record Duty(int watch, int index, BlockPos post) {
	}

	private HallWatch() {
	}

	/** The post {@code guard} keeps in their realm's keep (its hall's or its gate's), or null if they're a town guard. */
	public static @Nullable BlockPos post(ServerLevel level, PathfinderMob guard, Worker w) {
		if (w.role() != Folk.GUARD || w.factionId() < 0 || !guard.hasHome()) {
			return null;
		}
		Castle.Keep keep = Factions.keep(level.getServer(), w.factionId());
		if (keep == null) {
			return null;
		}
		BlockPos home = guard.getHomePosition();
		int radius = guard.getHomeRadius();
		if (radius <= HALL_RADIUS && home.closerThan(keep.hall(), HALL_NEAR) || radius <= GATE_RADIUS && home.closerThan(keep.gate(), GATE_NEAR)) {
			return home;
		}
		return null;
	}

	/** Which watch time of day {@code t} is in: 0 the first, 1 the second, -1 by day. */
	static int watchAt(long t) {
		if (t >= WATCH_FROM && t < MIDNIGHT) {
			return 0;
		}
		return t >= MIDNIGHT || t < WATCH_TO ? 1 : -1;
	}

	/**
	 * {@code guard} keeps the night watch at {@code t}: posted in the hall or at the gate, it's night, and it's their watch
	 * (or it was, and their relief hasn't come yet).
	 */
	static boolean nightWatch(PathfinderMob guard, Worker w, long t) {
		int watch = watchAt(t);
		if (watch < 0 || !(guard.level() instanceof ServerLevel level) || post(level, guard, w) == null) {
			return false;
		}
		Duty d = duty(level, guard, w);
		if (d == null || d.watch() == watch) {
			return true;
		}
		// (the first watch at midnight: kept until relieved, or the relief long overdue)
		return d.watch() == 0 && watch == 1 && t < MIDNIGHT + RELIEF_WAIT && !relieved(level, guard, w, d);
	}

	/** {@code guard}'s night ({@link Duty}), or null if they aren't on their realm's roster yet. */
	static @Nullable Duty duty(ServerLevel level, PathfinderMob guard, Worker w) {
		BlockPos home = post(level, guard, w);
		if (home == null) {
			return null;
		}
		long now = level.getGameTime();
		Map<UUID, Seen> seen = SEEN.computeIfAbsent(w.factionId(), k -> new HashMap<>());
		Castle.Keep keep = Factions.keep(level.getServer(), w.factionId());
		boolean hall = keep != null && guard.getHomeRadius() <= HALL_RADIUS && home.closerThan(keep.hall(), HALL_NEAR);
		Seen before = seen.put(guard.getUUID(), new Seen(home, hall, now));
		Roster roster = ROSTERS.get(w.factionId());
		if (roster == null || now - roster.at() >= ROSTER_EVERY || before == null || !before.home().equals(home)) {
			roster = roster(level, w.factionId(), seen, now);
			ROSTERS.put(w.factionId(), roster);
		}
		int i = roster.guards().indexOf(guard.getUUID());
		if (i < 0) {
			return null;
		}
		int index = i / 2;
		return new Duty(i % 2, index, index < roster.posts().size() ? roster.posts().get(index) : home);
	}

	/** A realm's roster now: its guards seen lately (by who they are), and its posts in the order they're kept. */
	private static Roster roster(ServerLevel level, int faction, Map<UUID, Seen> seen, long now) {
		seen.values().removeIf(s -> now - s.at() > SEEN_FOR);
		List<UUID> guards = new ArrayList<>(seen.keySet());
		guards.sort(Comparator.naturalOrder());
		List<BlockPos> gates = new ArrayList<>(), halls = new ArrayList<>();
		for (Seen s : seen.values()) {
			List<BlockPos> to = s.hall() ? halls : gates;
			if (!to.contains(s.home())) {
				to.add(s.home());
			}
		}
		gates.sort(Comparator.comparingLong(BlockPos::asLong));
		halls.sort(Comparator.comparingLong(BlockPos::asLong));
		List<BlockPos> posts = new ArrayList<>();
		// (the gate first, then one in the hall, never none; the rest of the gate; the bedchamber's door; the rest of the hall)
		if (!gates.isEmpty()) {
			posts.add(gates.get(0));
		}
		if (!halls.isEmpty()) {
			posts.add(halls.get(0));
		}
		for (int i = 1; i < gates.size(); i++) {
			posts.add(gates.get(i));
		}
		Faction f = Factions.get(level.getServer(), faction);
		BlockPos door = f == null ? null : NightRest.plan(level, f).door();
		if (door != null) {
			posts.add(door);
		}
		for (int i = 1; i < halls.size(); i++) {
			posts.add(halls.get(i));
		}
		return new Roster(List.copyOf(guards), List.copyOf(posts), now);
	}

	/** Whether the first watch's {@code guard} at {@code d}'s post has been relieved: their relief is at the post (or there's none). */
	private static boolean relieved(ServerLevel level, PathfinderMob guard, Worker w, Duty d) {
		long now = level.getGameTime();
		if (RELIEVED.getOrDefault(guard.getUUID(), Long.MIN_VALUE) > now) {
			return true;
		}
		Roster roster = ROSTERS.get(w.factionId());
		int at = roster == null ? -1 : d.index() * 2 + 1;
		if (roster == null || at >= roster.guards().size()) {
			// (no one to relieve them: they keep it until the relief's long overdue)
			return false;
		}
		if (!(level.getEntity(roster.guards().get(at)) instanceof PathfinderMob relief) || !relief.isAlive()) {
			return false;
		}
		Vec3 post = Vec3.atBottomCenterOf(d.post());
		if (relief.position().distanceToSqr(post) > (GATE_LEASH + 1.0) * (GATE_LEASH + 1.0) || guard.position().distanceToSqr(post) > 36.0) {
			return false;
		}
		// the relief's come: a word between them, and the one relieved goes to bed
		RELIEVED.put(guard.getUUID(), NightRest.next(level, WATCH_TO));
		relief.getLookControl().setLookAt(guard, 30.0F, 30.0F);
		guard.getLookControl().setLookAt(relief, 30.0F, 30.0F);
		Speech.say(level, relief, Component.translatable("watch.jaymoskingdoms.relief." + level.getRandom().nextInt(LINES)), Speech.WHITE, WORD_RANGE);
		Speech.say(level, guard, Component.translatable("watch.jaymoskingdoms.relieved." + level.getRandom().nextInt(LINES)), Speech.WHITE, WORD_RANGE);
		return true;
	}

	/** Off watch at night: the bed {@code guard} sleeps in (a barracks bed in the seat, else their own at home), or null. */
	private static @Nullable BlockPos bed(ServerLevel level, PathfinderMob guard, Worker w) {
		Faction f = Factions.get(level.getServer(), w.factionId());
		Roster roster = ROSTERS.get(w.factionId());
		if (f != null && roster != null) {
			List<BlockPos> barracks = NightRest.plan(level, f).barracks();
			int i = roster.guards().indexOf(guard.getUUID());
			if (!barracks.isEmpty() && i >= 0) {
				// (the two who keep one post's watches share a bed: one in it while the other's up)
				return barracks.get(i / 2 % barracks.size());
			}
		}
		if (guard instanceof net.minecraft.world.entity.npc.villager.Villager v) {
			return McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(net.minecraft.core.GlobalPos::pos).orElse(null);
		}
		return null;
	}

	/**
	 * A villager guard's step ({@code Workers.step}, when nothing of their ruler's has them): true while they keep their
	 * post in the hall or at the gate (in place of their brain), false to live as their brain and their day would have it.
	 */
	static boolean step(ServerLevel level, Enlisted w) {
		PathfinderMob guard = w.mob();
		if (guard instanceof Folk || guard.isPassenger() || McaCompat.busy(guard) || Downed.isDowned(guard) || Arrests.busy(guard)
			|| Rulers.target(guard) != null || guard.tickCount % 10 == 0 && Rulers.foeNear(level, guard)) {
			return false;
		}
		BlockPos post = post(level, guard, w);
		long t = Royals.timeOfDay(level);
		if (post == null) {
			return false;
		}
		int watch = watchAt(t);
		Duty duty = watch >= 0 ? duty(level, guard, w) : null;
		if (Rulers.offDuty(guard, w, t)) {
			if (duty != null) {
				// off watch at night: to bed, until their watch (the second's, at midnight) or dawn
				BlockPos bed = bed(level, guard, w);
				long until = duty.watch() == 1 && watch == 0 ? NightRest.next(level, MIDNIGHT) : NightRest.next(level, WATCH_TO);
				return bed != null && NightRest.toBed(level, guard, bed, until);
			}
			return false;
		}
		if (guard.isSleeping()) {
			if (!nightWatch(guard, w, t)) {
				// (on duty by the clock, but abed before dawn: MCA wakes them)
				return false;
			}
			// their turn on the night watch: up
			NightRest.up(guard);
			guard.stopSleeping();
		}
		if (duty != null) {
			// on the night watch: the post their watch keeps
			post = duty.post();
		}
		// (the hall's post, or the bedchamber's door: anywhere but the gate)
		Castle.Keep seat = Factions.keep(level.getServer(), w.factionId());
		boolean hall = seat == null || !post.closerThan(seat.gate(), GATE_NEAR);
		double leash = hall ? HALL_LEASH : GATE_LEASH;
		Vec3 at = Vec3.atBottomCenterOf(post);
		if (guard.position().distanceToSqr(at) > leash * leash) {
			long now = level.getGameTime();
			Long next = NEXT_ASK.get(guard);
			// (never asked in the air: no path is made off the ground, and asking would drop the one they're walking)
			if ((next == null || now >= next) && (guard.onGround() || guard.isInLiquid())) {
				boolean going = guard.getNavigation().moveTo(at.x, at.y, at.z, RETURN_SPEED);
				Path path = guard.getNavigation().getPath();
				// no way: no path, or one that ends where they stand; a leg that goes part of the way is walked and asked again
				boolean noWay = !going || path == null || !path.canReach() && path.getEndNode() != null
					&& path.getEndNode().asBlockPos().distManhattan(guard.blockPosition()) <= 1;
				NEXT_ASK.put(guard, now + (noWay ? NO_WAY_WAIT : ASK_EVERY));
			}
			return true;
		}
		guard.getNavigation().stop();
		Player near = level.getNearestPlayer(guard, LOOK_RANGE);
		if (near != null && !near.isSpectator()) {
			guard.getLookControl().setLookAt(near, 30.0F, 30.0F);
		} else if (!hall && Factions.keep(level.getServer(), w.factionId()) instanceof Castle.Keep keep) {
			// ((w3) Andy's pace picks, 2026-12-15: "anyone standing guard does it at a real post (a gate, a door), facing out":
			// at the gate, away from the keep)
			Vec3 out = at.subtract(Vec3.atCenterOf(keep.hall())).multiply(1, 0, 1);
			if (out.lengthSqr() > 0.01) {
				Vec3 look = at.add(out.normalize().scale(8.0));
				guard.getLookControl().setLookAt(look.x, guard.getEyeY(), look.z, 10.0F, 30.0F);
			}
		}
		return true;
	}
}
