package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Grounded;
import com.jaymoskingdoms.fight.pathing.OffRoofs;
import com.jaymoskingdoms.player.faith.Services;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Townsfolk sitting about (Andy, 2026-12-21: "I'd like to see them sitting in common areas, and cooking and speaking with
 * one another as idle actions, right now they are often idling about"; his picks the same day). From morning to bedtime
 * about a third of a town's free grown folk, its off-duty guards with them, sit on the benches, chairs, steps and tables
 * of the square, the cookhouse and the tavern ({@link SitDownTalks#common}), by someone who's sitting there already where
 * they can. They sit a while, then get up and go about their errands ({@link Routines}). Whoever sits near someone gets
 * talking to them ({@link SitDownTalks#strikeUp}), whichever system sat them down.
 * <p>
 * Anyone with a trade takes one short break a day, each at their own time ({@link #onBreak}), sat near their work.
 * <p>
 * They get up for a fight, a fright, a hurt, a player's word, a meal, a festival, work and bed.
 */
public final class SeatLife {
	// ---- tuning ----
	static final int EVERY = 20;
	/** A player this near a town's seat for its folk to be seen sitting; folk looked for this far round it. */
	static final double WATCHED = 96.0;
	/** The share of the free folk sitting at once: one in this many (and always at least {@link #LEAST}). */
	static final int SHARE = 3, LEAST = 2;
	/** From this time of day till bedtime. */
	static final long FROM = 500L;
	/** How long they sit (ticks, least and up to so much more); after it, how long before they sit down again. */
	static final int STAY_MIN = 900, STAY_MORE = 1100, REST = 1200;
	/** A seat is sought this near them; a break's this near their work; at home and such, by {@link #sitNear}'s own reach. */
	static final double REACH = 40.0, BREAK_REACH = 20.0;
	/** A seat with company is worth walking this much further for (blocks). */
	static final double COMPANY = 14.0;
	/** The walk there given up after this long (ticks); at the seat within this (blocks). */
	static final long WALK_TICKS = 700L;
	static final double AT = 1.9;
	static final float WALK = 0.5F;
	/** Those this near each other, sitting, get talking; the chance of it each think that there's room for another talk. */
	static final double TOGETHER = 4.5;
	static final float TALK_CHANCE = 0.4F;
	/** A trade's break (ticks, about a minute), and when it may start: one of these two spells of the working day, for so long. */
	static final int BREAK_TICKS = 1200;
	static final long MORNING_BREAK = 2600L, AFTERNOON_BREAK = 7100L;
	static final int MORNING_SPREAD = 1200, AFTERNOON_SPREAD = 700;

	private static final class Sitting {
		final Villager v;
		final int faction;
		final SitDownTalks.Seat seat;
		final BlockPos focus;
		final long started;
		final int stay;
		final boolean onBreak;
		long until;
		boolean down;

		Sitting(Villager v, int faction, SitDownTalks.Seat seat, BlockPos focus, long started, int stay, boolean onBreak) {
			this.v = v;
			this.faction = faction;
			this.seat = seat;
			this.focus = focus;
			this.started = started;
			this.stay = stay;
			this.onBreak = onBreak;
		}
	}

	/** A free seat, and what one on it faces. */
	record Found(SitDownTalks.Seat seat, BlockPos focus) {
	}

	private static final Map<UUID, Sitting> SITTING = new HashMap<>();
	/** Who has had their sit, and till when they're about other things. */
	private static final Map<UUID, Long> RESTED = new HashMap<>();
	/** Seats kept for someone (sitting there, or on the way), till when. */
	private static final Map<BlockPos, Long> TAKEN = new HashMap<>();
	/** Folk of a town with as many sitting as should be. */
	private static final Set<UUID> FULL = new HashSet<>();

	private SeatLife() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SeatLife::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SITTING.clear();
			RESTED.clear();
			TAKEN.clear();
			FULL.clear();
		});
	}

	/** {@code v} is sitting about, or on the way to a seat. */
	public static boolean busy(Villager v) {
		return SITTING.containsKey(v.getUUID());
	}

	/** {@code v}'s town has as many people sitting about as it should: nobody else sits down for the sake of it. */
	static boolean full(Villager v) {
		return FULL.contains(v.getUUID());
	}

	/** The seat at {@code pos} is kept for someone. */
	static boolean taken(BlockPos pos, long now) {
		return TAKEN.getOrDefault(pos, 0L) > now;
	}

	/** The seat at {@code pos} is kept for whoever's asking, a few seconds more. */
	static void keep(BlockPos pos, long now) {
		TAKEN.put(pos.immutable(), now + EVERY * 3L);
	}

	/** {@code v} gets up and is about other things a while (their talk broken off, say). */
	static void leave(Villager v) {
		TownFiresides.release(v);
		Sitting s = SITTING.remove(v.getUUID());
		if (s != null) {
			rise(s, v.level().getGameTime());
		}
	}

	// ---- breaks from work ---------------------------------------------------------------------------------------------

	/** {@code v}, with a trade, is on their one break of the day at {@code t}: each has their own time for it, another day another. */
	static boolean onBreak(ServerLevel level, Villager v, long t) {
		if (v instanceof Worker w && w.role() >= 0 || !Routines.hasTrade(v)) {
			return false;
		}
		String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (job.equals("guard") || job.equals("archer")) {
			return false;
		}
		long roll = (v.getUUID().getLeastSignificantBits() ^ Festivals.day(level) * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L >>> 20;
		long from = (roll & 1L) == 0 ? MORNING_BREAK + (roll >> 1) % MORNING_SPREAD : AFTERNOON_BREAK + (roll >> 1) % AFTERNOON_SPREAD;
		return t >= from && t < from + BREAK_TICKS;
	}

	// ---- the day ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		for (Iterator<Sitting> it = SITTING.values().iterator(); it.hasNext();) {
			Sitting s = it.next();
			if (!carryOn(level, s, t, now)) {
				it.remove();
				rise(s, now);
			}
		}
		RESTED.values().removeIf(until -> until < now);
		TAKEN.values().removeIf(until -> until < now);
		FULL.clear();
		if (t < FROM || t >= Homes.BEDTIME) {
			return;
		}
		for (Faction f : Steadings.withAll(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Steadings.lived(f) || !level.isPositionEntityTicking(f.seat())
				|| level.players().stream().noneMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(f.seat(), WATCHED))) {
				continue;
			}
			town(level, f, t, now);
		}
	}

	private static void town(ServerLevel level, Faction f, long t, long now) {
		List<Villager> folk = new ArrayList<>(Steadings.folk(level, f, WATCHED));
		folk.removeIf(Villager::isBaby);
		List<Villager> down = new ArrayList<>(), up = new ArrayList<>(), breaks = new ArrayList<>();
		int sitting = 0, free = 0;
		for (Villager v : folk) {
			if (Meals.eating(v)) {
				continue;
			}
			boolean seated = GroundSeats.sitting(v);
			if (seated || busy(v) || TownFiresides.sitting(v)) {
				sitting++;
				free++;
				if (seated) {
					down.add(v);
				}
				continue;
			}
			if (Festivals.going(v) || Services.attending(v)) {
				continue;
			}
			boolean pause = onBreak(level, v, t);
			if (pause ? !Routines.idle(v) || Visitors.is(v) : !Routines.free(v, t)) {
				continue;
			}
			free++;
			if (!Routines.busy(v) && !Meals.due(v, t) && !EveningRoutines.underway(v) && !SitDownTalks.busy(v) && !RESTED.containsKey(v.getUUID())
				&& v.getTradingPlayer() == null && !Homemaking.busy(v) && !Pleas.pleading(v)) {
				(pause ? breaks : up).add(v);
			}
		}
		RandomSource random = level.getRandom();
		talk(level, f, folk, down, free, random);
		for (Villager v : breaks) {
			// (a break's a break, however many are sitting about)
			rest(level, f, v, now, random);
		}
		if (sitting >= Math.max(LEAST, free / SHARE)) {
			for (Villager v : folk) {
				FULL.add(v.getUUID());
			}
			return;
		}
		if (up.isEmpty()) {
			return;
		}
		Villager v = up.get(random.nextInt(up.size()));
		Found seat = find(level, v.blockPosition(), REACH, SitDownTalks.common(level, f));
		if (seat != null) {
			begin(v, f, seat, now, STAY_MIN + random.nextInt(STAY_MORE), false);
		}
	}

	/** On their break: the nearest seat by their work, else sat down on the ground where they are, out of the doorway. */
	private static void rest(ServerLevel level, Faction f, Villager v, long now, RandomSource random) {
		GlobalPos site = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE) instanceof java.util.Optional<GlobalPos> o ? o.orElse(null) : null;
		BlockPos work = site != null && site.dimension() == level.dimension() ? site.pos() : v.blockPosition();
		if (!v.blockPosition().closerThan(work, BREAK_REACH)) {
			// (out somewhere: their break is where they are)
			work = v.blockPosition();
		}
		Found seat = find(level, work, BREAK_REACH, SitDownTalks.common(level, f));
		if (seat == null) {
			seat = ground(level, work, random);
		}
		if (seat != null) {
			begin(v, f, seat, now, BREAK_TICKS, true);
		}
	}

	/** A bit of open ground by {@code work} to sit on, clear all round it so no door or way is blocked; facing {@code work}. */
	private static @Nullable Found ground(ServerLevel level, BlockPos work, RandomSource random) {
		for (int i = 0; i < 8; i++) {
			BlockPos at = work.offset(random.nextInt(11) - 5, 0, random.nextInt(11) - 5);
			if (!Loaded.made(level, at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
				continue;
			}
			BlockPos feet = Construction.standable(level, at, 0);
			if (Math.abs(feet.getY() - work.getY()) > 2 || taken(feet, level.getGameTime())) {
				continue;
			}
			boolean clear = true;
			for (int dx = -1; dx <= 1 && clear; dx++) {
				for (int dz = -1; dz <= 1 && clear; dz++) {
					clear = Grounded.standsOnGround(level, feet.offset(dx, 0, dz));
				}
			}
			if (clear) {
				return new Found(new SitDownTalks.Seat(feet, SitDownTalks.CUSHION, SitDownTalks.yaw(Vec3.atBottomCenterOf(feet), Vec3.atBottomCenterOf(work))), work);
			}
		}
		return null;
	}

	// ---- seats --------------------------------------------------------------------------------------------------------

	/** The best free seat of {@code places} within {@code reach} of {@code at}: the nearest, one beside company before one alone. */
	static @Nullable Found find(ServerLevel level, BlockPos at, double reach, List<SitDownTalks.Place> places) {
		record Ranked(Found found, double worth) {
		}
		List<Ranked> ranked = new ArrayList<>();
		long now = level.getGameTime();
		for (SitDownTalks.Place p : places) {
			if (!p.focus().closerThan(at, reach + 4.0)) {
				continue;
			}
			boolean company = p.seats().stream().anyMatch(s -> taken(s.pos(), now));
			for (SitDownTalks.Seat s : p.seats()) {
				double d = Math.sqrt(s.pos().distSqr(at));
				if (s.height() != SitDownTalks.STAND && d <= reach) {
					ranked.add(new Ranked(new Found(s, p.focus()), d - (company ? COMPANY : 0.0)));
				}
			}
		}
		ranked.sort(Comparator.comparingDouble(Ranked::worth));
		for (Ranked r : ranked) {
			BlockPos pos = r.found().seat().pos();
			// (a bench broken up since the places were looked over is no seat; nobody there, nor on the way to it)
			if (Loaded.made(level, pos) && SitDownTalks.stillSeat(level, r.found().seat()) && SitDownTalks.freeSeat(level, r.found().seat())) {
				return r.found();
			}
		}
		return null;
	}

	/** {@code v}, where they meant to spend a while ({@link EveningRoutines}, the shared pot), takes a free seat within {@code reach} of {@code at}. */
	static boolean sitNear(ServerLevel level, Faction f, Villager v, BlockPos at, int reach) {
		if (busy(v) || full(v) || !Loaded.made(level, at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			return false;
		}
		Found seat = find(level, at, reach + 1.0, SitDownTalks.by(level, f, at, reach));
		if (seat == null) {
			return false;
		}
		begin(v, f, seat, level.getGameTime(), STAY_MIN + level.getRandom().nextInt(STAY_MORE), false);
		return true;
	}

	/** {@code v} sits down on the seat it's got to; false if it can't. */
	static boolean sit(Villager v, Found at) {
		SitDownTalks.Seat s = at.seat();
		if (v.level() instanceof ServerLevel level && OffRoofs.onRoof(level, s.pos())) {
			return false;
		}
		return s.height() >= 0.0 ? GroundSeats.sitOn(v, s.pos(), s.height(), s.yaw()) : GroundSeats.sitDown(v, Vec3.atBottomCenterOf(at.focus()));
	}

	private static void begin(Villager v, Faction f, Found at, long now, int stay, boolean onBreak) {
		SITTING.put(v.getUUID(), new Sitting(v, f.id(), at.seat(), at.focus(), now, stay, onBreak));
		keep(at.seat().pos(), now);
		Courses.fresh(v);
		Courses.keep(v, at.seat().pos(), WALK, 0);
	}

	/** One think of someone sitting, or on the way to; false once they're to get up. */
	private static boolean carryOn(ServerLevel level, Sitting s, long t, long now) {
		Villager v = s.v;
		if (!v.isAlive() || v.isRemoved() || v.level() != level || SitDownTalks.unfit(v) || v.getTradingPlayer() != null || t >= Homes.BEDTIME || t < FROM
			|| Festivals.going(v) || Services.attending(v) || Quests.listening(v) || RunForHelp.running(v) || WarAlert.carrying(v)
			|| !Loaded.made(level, s.seat.pos())) {
			return false;
		}
		if (s.down && !GroundSeats.sitting(v)) {
			return false;
		}
		keep(s.seat.pos(), now);
		if (SitDownTalks.busy(v) || SharedPot.busy(v)) {
			// (what they're saying is said, or their bowl's finished, first)
			return true;
		}
		if (Meals.due(v, t) || !Routines.ownTime(v, t) && !(s.onBreak && onBreak(level, v, t))) {
			return false;
		}
		if (s.down) {
			return now < s.until;
		}
		Vec3 at = Vec3.atBottomCenterOf(s.seat.pos());
		if (v.position().distanceToSqr(at) > AT * AT) {
			if (now - s.started > WALK_TICKS || Courses.noWay(v, s.seat.pos(), s.seat.pos(), AT)) {
				return false;
			}
			Courses.keep(v, s.seat.pos(), WALK, 0);
			return true;
		}
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		if (!sit(v, new Found(s.seat, s.focus))) {
			return false;
		}
		s.down = true;
		s.until = now + s.stay;
		return true;
	}

	/** Up they get, and off to the next thing. */
	private static void rise(Sitting s, long now) {
		TAKEN.remove(s.seat.pos());
		if (s.v.isAlive()) {
			GroundSeats.standUp(s.v);
			Routines.soon(s.v);
		}
		RESTED.put(s.v.getUUID(), now + REST);
	}

	// ---- talking ------------------------------------------------------------------------------------------------------

	/** Two or three of {@code down}, sitting near each other and not at odds, get talking, while no more than a third of the town is. */
	private static void talk(ServerLevel level, Faction f, List<Villager> folk, List<Villager> down, int free, RandomSource random) {
		if (down.size() < 2 || random.nextFloat() >= TALK_CHANCE || Neighbours.room(f.id(), free) < 2) {
			return;
		}
		List<Villager> open = new ArrayList<>(down);
		open.removeIf(v -> !SitDownTalks.rested(v));
		while (open.size() >= 2) {
			Villager a = open.remove(random.nextInt(open.size()));
			List<Villager> who = new ArrayList<>(List.of(a));
			List<Villager> near = new ArrayList<>(open.stream().filter(o -> o.distanceToSqr(a) < TOGETHER * TOGETHER && Math.abs(o.getY() - a.getY()) < 1.5
				&& o.hasLineOfSight(a)).toList());
			near.sort(Comparator.comparingDouble(o -> o.distanceToSqr(a)));
			int want = random.nextInt(3) == 0 ? 3 : 2;
			for (Villager o : near) {
				if (who.size() < want && who.stream().allMatch(w -> Neighbours.regard(w, o) >= 0)) {
					who.add(o);
				}
			}
			if (who.size() >= 2) {
				SitDownTalks.strikeUp(level, f, who, folk);
				return;
			}
		}
	}
}
