package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sitting down to talk (Andy's kitchen and table-talk picks, 2026-12-09, t1 to t3, w1, w3, a1 to a3; from his "Kitchen and
 * cooking" clip note: "people sitting and talking with bubbles in a matching colour per conversation ... eavesdropping ...
 * change subject or cut short when someone approaches; some tempers push you away").
 * <ul>
 * <li><b>Where</b> (t1): two or three free grown-ups sit down together at a table at home, in a cookhouse or tavern, or on
 * benches and steps about the town square, on chairs, stools, benches or steps (a cushion on the floor where a table has no
 * seat), food or a drink in hand, and talk a while. Each talk has its own colour ({@link Chats#colour}).</li>
 * <li><b>The tavern of an evening</b> (t2): pairs and threes at the tables and the bar, two or three talks at once, each its
 * own colour, and the tavern's cook as barkeep, taking a drink to each who sits down.</li>
 * <li><b>A real talk</b> (t3): 6 to 10 lines on one subject, back and forth, with gestures and nods.</li>
 * <li><b>Quiet talk</b> (w1): sweethearts, gossip, a grudge, a plan, a rumour, a worry, or what their temper keeps close: past
 * {@link #READ_NEAR} blocks their boxes are dots in the talk's colour ({@link Speech#quietly}); nearer, or sneaking within
 * {@link #SNEAK_READ}, you can read them. What's real in them is remembered as heard ({@link Overhearing}).</li>
 * <li><b>Caught listening</b> (w3): in sight of them, not sneaking, near for long, a careful sort stops and stares; caught
 * close up, they break off and word gets round the town that you snoop ({@link Overhearing#caught}).</li>
 * <li><b>Someone comes near</b> (a1, a2): a player, or a villager not in the talk, within {@link #NEAR}: an open talk carries
 * on with a nod; a quiet one changes the subject ("...anyway, the weather"), or, a shy sort there or a secret between them,
 * is cut short and they walk off. (a3) A hot-headed, spiteful or suspicious sort in a quiet talk warns a player once ("Do
 * you mind?"), then shoves them back a step: rude, not a fight; the hail wheel then has Sorry and Push back ({@link Overhearing}).</li>
 * </ul>
 * A plan to meet, overheard, is kept: at dusk that day the two go there and talk quietly ({@link #meets}).
 */
public final class SitDownTalks {
	// ---- tuning ----
	/** Talks are stepped this often (ticks); new ones thought of this often. */
	static final int EVERY = 10, START_EVERY = 40;
	/** The chance, each think, that a town starts a talk (twice that on a tavern evening). */
	static final float START_CHANCE = 0.1F;
	/** A player this near a town's seat for its folk to sit and talk; its folk looked for this far round it. */
	static final double WATCHED = 112.0, FOLK = 96.0;
	/** Those fetched to a place come from this near it. */
	static final double FETCH = 40.0;
	/**
	 * The fewest talks a town may have at once; on a tavern evening, the tavern's too. (Andy's pace picks, 2026-12-15, t1)
	 * Past these, as many as keep up to a third of the town's free folk talking ({@link Neighbours#room}).
	 */
	static final int MOST = 2, TAVERN_MOST = 3;
	/** By day (time of day) and of an evening; after the evening they're off to bed. */
	static final long DAY_FROM = 500L, DAY_TO = 9800L, EVENING_FROM = 11800L, EVENING_TO = 13400L;
	/** Dusk, when a plan to meet is kept (time of day). */
	static final long MEET_FROM = 12000L, MEET_TO = 12800L;
	/** How long they have to sit down (ticks); a line's time, and a letter's; after the last line, a moment before getting up. */
	static final int GATHER_TICKS = 500, LINE_TICKS = 60, LETTER_TICKS = 1, LINE_MOST = 140, LINGER = 60;
	/** After a talk, each is left be this long (ticks). */
	static final int REST = 3600;
	/** Those who were sitting together already, and sit on after: left be only this long. */
	static final int REST_SEATED = 900;
	/** Lines in a talk: 6 and up to 4 more. Lang lines of each part: openers, middles, closers, the real thing said. */
	static final int LINES_LEAST = 6, LINES_MORE = 5;
	static final int OPENS = 4, MIDS = 12, CLOSES = 4, INFOS = 4, SAYS = 4;
	/** A quiet word read this near, or sneaking this near; any talk's bubbles seen this far. */
	static final double READ_NEAR = 4.0, SNEAK_READ = 8.0, HEARD = 14.0;
	/** Coming near (a2); watched from (w3); a shove reaches this far. */
	static final double NEAR = 3.0, LISTEN = 8.0, SHOVE_REACH = 3.2;
	/** After a warning, this long to go (ticks); seen listening this long, noticed; noticed this close this long, caught. */
	static final int WARN_GRACE = 60, NOTICE = 100, CAUGHT = 60, STARE = 120;
	/** A town's seats are looked over again after this long (ticks); round the square this far, this far up and down. */
	static final int PLACES_KEEP = 6000, SQUARE = 16, UP = 3;
	static final float WALK = 0.5F;
	/** A seat's height that means: a cushion on the floor by the table; and: standing (at the bar, at a meeting place). */
	static final double CUSHION = -1.0, STAND = -2.0;
	/** A bench this near a campfire faces it (blocks). */
	static final int FIRE_NEAR = 3;

	enum Subject {
		WORK(false), HARVEST(false), WEATHER(false), TOWNSFOLK(false), READING(false),
		SWEETHEARTS(true), FANCY(true), CRIME(true), GRUDGE(true), PLAN(true), STASH(true), WORRY(true);

		/** Kept quiet whoever's talking. */
		final boolean quiet;

		Subject(boolean quiet) {
			this.quiet = quiet;
		}

		/** A secret between them: a pair talking of it cut it short when anyone comes near (a1). */
		boolean secret() {
			return this == SWEETHEARTS || this == PLAN || this == STASH;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** A seat: where, how high up it they sit ({@link #CUSHION}, {@link #STAND}), facing which way. */
	record Seat(BlockPos pos, double height, float yaw) {
	}

	/** Where a talk is had: what they face (a table, a fire, the bar), its seats, and whether it's in a tavern. */
	record Place(BlockPos focus, List<Seat> seats, boolean tavern) {
	}

	/** One line: who of them says it, the words, and whether it's the real thing a listener can ask about after. */
	private record Line(int speaker, Component words, boolean info) {
	}

	/** A plan to meet, overheard or not: the two, where, which day. */
	private record Meet(UUID a, UUID b, int faction, BlockPos spot, long day, boolean lovers) {
	}

	private static final class Talk {
		final int faction;
		final Place place;
		final List<Villager> who = new ArrayList<>();
		final List<Seat> seats = new ArrayList<>();
		final Set<Villager> seated = new HashSet<>();
		Subject subject;
		boolean quiet;
		final int colour;
		List<Line> lines;
		int line;
		long nextAt, started;
		boolean talking;
		long endAt = -1L;
		/** What's real in it, for {@link Overhearing}: its kind, who it's about (names), a place. */
		Overhearing.@Nullable Heard heard;
		final Set<UUID> met = new HashSet<>();
		final Map<UUID, Long> warned = new HashMap<>();
		final Map<UUID, Integer> watched = new HashMap<>(), close = new HashMap<>();
		@Nullable UUID staring;
		long stareUntil;
		@Nullable Villager barkeep, serving;
		final Map<Villager, Item> held = new HashMap<>();
		/** (w2) A word at the bell in its meeting hours, standing: it isn't held to the sitting-down hours, and they walk off after. */
		boolean bell;
		/** Struck up by people sitting there already ({@link SeatLife}): not held to the hours, and they stay sat after it. */
		boolean seatedAlready;

		Talk(int faction, Place place, Subject subject, boolean quiet, int colour, long now) {
			this.faction = faction;
			this.place = place;
			this.subject = subject;
			this.quiet = quiet;
			this.colour = colour;
			this.started = now;
			this.nextAt = now;
		}

		Vec3 centre() {
			Vec3 c = Vec3.ZERO;
			for (Villager v : who) {
				c = c.add(v.position());
			}
			return who.isEmpty() ? Vec3.atCenterOf(place.focus) : c.scale(1.0 / who.size());
		}
	}

	private static final List<Talk> TALKS = new ArrayList<>();
	private static final Map<UUID, Talk> MEMBERS = new HashMap<>();
	private static final Map<UUID, Long> RESTING = new HashMap<>();
	private static final List<Meet> MEETS = new ArrayList<>();
	/** Each town's seats (tavern and cookhouse rooms, the square), and when they were looked over. */
	private static final Map<Long, List<Place>> PLACES = new HashMap<>();
	private static final Map<Long, Long> LOOKED = new HashMap<>();

	private SitDownTalks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SitDownTalks::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Talk k : new ArrayList<>(TALKS)) {
				end(k, true);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TALKS.clear();
			MEMBERS.clear();
			RESTING.clear();
			MEETS.clear();
			PLACES.clear();
			LOOKED.clear();
		});
	}

	/** (t1, {@link Neighbours#talking}) How many of realm {@code faction}'s folk are in a talk just now. */
	static int talking(int faction) {
		int n = 0;
		for (Talk k : TALKS) {
			if (k.faction == faction) {
				n += k.who.size();
			}
		}
		return n;
	}

	/** {@code v} is sitting (or on the way to sit) in a talk, or serving one as barkeep. */
	public static boolean busy(Villager v) {
		if (MEMBERS.containsKey(v.getUUID())) {
			return true;
		}
		for (Talk k : TALKS) {
			if (k.barkeep == v) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		for (Talk k : new ArrayList<>(TALKS)) {
			step(level, k, t, now);
		}
		if (server.getTickCount() % START_EVERY != 0) {
			return;
		}
		RESTING.values().removeIf(until -> until < now);
		meets(level, t, now);
		for (Faction f : Steadings.withAll(server)) {
			if (f.fallen() || !Steadings.lived(f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			begin(level, f, t, now);
		}
	}

	// ---- starting ---------------------------------------------------------------------------------------------------

	private static void begin(ServerLevel level, Faction f, long t, long now) {
		boolean evening = t >= EVENING_FROM && t < EVENING_TO, day = t >= DAY_FROM && t < DAY_TO;
		if (!evening && !day || Meals.slot(t) >= 0) {
			return;
		}
		Vec3 seat = Vec3.atCenterOf(f.seat());
		if (level.players().stream().noneMatch(p -> !p.isSpectator() && p.position().distanceToSqr(seat) < WATCHED * WATCHED)) {
			return;
		}
		RandomSource random = level.getRandom();
		Meals.Eatery tavern = null;
		if (evening) {
			for (Meals.Eatery e : Meals.eateries(level, f)) {
				if (e.tavern()) {
					tavern = e;
					break;
				}
			}
		}
		int mine = 0;
		for (Talk k : TALKS) {
			if (k.faction == f.id()) {
				mine++;
			}
		}
		List<Villager> folk = new ArrayList<>(Steadings.folk(level, f, FOLK));
		// ((t1) many more talks: past the fewest, as many as keep up to a third of the town's free grown folk talking)
		int free = 0;
		for (Villager v : folk) {
			if (!v.isBaby() && (Routines.free(v, t) || busy(v) || Neighbours.meeting(v))) {
				free++;
			}
		}
		boolean roomLeft = mine < (tavern != null ? TAVERN_MOST + 1 : MOST) || Neighbours.room(f.id(), free) >= 2;
		if (!roomLeft || random.nextFloat() > START_CHANCE * (tavern != null ? 2.0F : 1.0F)) {
			return;
		}
		folk.removeIf(v -> !fit(v, t, now));
		if (folk.size() < 2) {
			return;
		}
		Place place = null;
		Villager host = null;
		if (tavern != null && random.nextFloat() < 0.8F) {
			place = free(level, places(level, f, tavern.built().min(), tavern.built().max(), true, tavern.counter(), now), random);
		}
		if (place == null && random.nextBoolean()) {
			host = folk.get(random.nextInt(folk.size()));
			place = home(level, host);
			if (place == null) {
				host = null;
			}
		}
		if (place == null) {
			List<Place> about = new ArrayList<>(places(level, f, f.seat().offset(-SQUARE, -UP, -SQUARE), f.seat().offset(SQUARE, UP, SQUARE), false, null, now));
			if (day) {
				for (Meals.Eatery e : Meals.eateries(level, f)) {
					about.addAll(places(level, f, e.built().min(), e.built().max(), e.tavern(), e.tavern() ? e.counter() : null, now));
				}
			}
			place = free(level, about, random);
		}
		if (place == null) {
			return;
		}
		Place where = place;
		List<Villager> who = new ArrayList<>();
		int want = Math.min(freeSeats(level, place), 2 + (random.nextFloat() < 0.4F ? 1 : 0));
		if (host != null) {
			// (at home: the household and their friends, the warmest first)
			Villager h = host;
			who.add(h);
			List<Villager> friends = new ArrayList<>(folk.stream().filter(v -> v != h && v.distanceToSqr(h) < FETCH * FETCH
				&& Neighbours.regard(h, v) >= Neighbours.LIKE).toList());
			friends.sort(java.util.Comparator.comparingInt(v -> -Neighbours.regard(h, v)));
			for (Villager v : friends) {
				if (who.size() >= want) {
					break;
				}
				who.add(v);
			}
			if (who.size() >= 2) {
				start(level, f, place, who, folk, null, now);
			}
			return;
		}
		folk.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(where.focus()))));
		for (Villager v : folk) {
			if (v.distanceToSqr(Vec3.atCenterOf(place.focus())) > FETCH * FETCH) {
				break;
			}
			if (who.isEmpty() || who.stream().allMatch(o -> Neighbours.regard(o, v) >= 0)) {
				who.add(v);
				if (who.size() >= want) {
					break;
				}
			}
		}
		if (who.size() < 2) {
			return;
		}
		start(level, f, place, who, folk, null, now);
	}

	/** Free to sit down and talk: grown, about nothing else, not resting from the last talk. */
	private static boolean fit(Villager v, long t, long now) {
		return v.isAlive() && !v.isBaby() && !v.isPassenger() && Routines.free(v, t) && !Routines.busy(v) && !MEMBERS.containsKey(v.getUUID()) && !KitchenHands.busy(v)
			&& !Meals.eating(v) && RESTING.getOrDefault(v.getUUID(), 0L) < now && !busy(v);
	}

	/** {@code who} sit down at {@code place} and talk; {@code subject} null: one of theirs. */
	private static void start(ServerLevel level, Faction f, Place place, List<Villager> who, List<Villager> folk, @Nullable Subject subject, long now) {
		RandomSource random = level.getRandom();
		Talk k = new Talk(f.id(), place, Subject.WEATHER, false, Chats.colour(random), now);
		k.who.addAll(who);
		List<Seat> seats = new ArrayList<>(place.seats().stream().filter(x -> freeSeat(level, x)).toList());
		if (seats.size() < who.size()) {
			return;
		}
		for (Villager v : who) {
			Seat best = seats.get(0);
			for (Seat s : seats) {
				if (s.pos().distSqr(v.blockPosition()) < best.pos().distSqr(v.blockPosition())) {
					best = s;
				}
			}
			seats.remove(best);
			k.seats.add(best);
		}
		if (!write(level, f, k, folk, subject, random)) {
			return;
		}
		TALKS.add(k);
		for (Villager v : who) {
			MEMBERS.put(v.getUUID(), k);
			Courses.fresh(v);
		}
	}

	/** What they talk of and the lines of it; false if nothing fits (a plan to meet with nowhere to meet). */
	private static boolean write(ServerLevel level, Faction f, Talk k, List<Villager> folk, @Nullable Subject forced, RandomSource random) {
		Villager a = k.who.get(0), b = k.who.get(1);
		List<Villager> others = folk.stream().filter(v -> !k.who.contains(v)).toList();
		Component name1 = Component.empty(), name2 = Component.empty();
		Subject s = forced;
		Overhearing.@Nullable Heard heard = null;
		List<Component> info = new ArrayList<>();
		boolean lovers = k.who.size() == 2 && Neighbours.regard(a, b) >= Neighbours.LOVE;
		if (s == null) {
			List<Subject> can = new ArrayList<>(List.of(Subject.WORK, Subject.HARVEST, Subject.WEATHER, Subject.TOWNSFOLK, Subject.READING, Subject.WORRY));
			if (lovers) {
				can.add(Subject.SWEETHEARTS);
				can.add(Subject.SWEETHEARTS);
				can.add(Subject.PLAN);
			} else if (k.who.size() == 2 && random.nextInt(3) == 0) {
				can.add(Subject.PLAN);
			}
			if (!Overhearing.gossipOf(level, f.id()).isEmpty()) {
				can.add(Subject.CRIME);
				can.add(Subject.CRIME);
			}
			can.add(Subject.FANCY);
			can.add(Subject.GRUDGE);
			if (random.nextInt(4) == 0) {
				can.add(Subject.STASH);
			}
			if (k.place.tavern()) {
				// (more of the quiet sort over a drink)
				can.add(Subject.GRUDGE);
				can.add(Subject.FANCY);
				can.add(Subject.STASH);
			}
			s = can.get(random.nextInt(can.size()));
		}
		long today = Festivals.day(level);
		switch (s) {
			case TOWNSFOLK -> {
				if (others.isEmpty()) {
					s = Subject.WEATHER;
				} else {
					name1 = others.get(random.nextInt(others.size())).getName();
				}
			}
			case SWEETHEARTS -> {
				if (!lovers) {
					s = Subject.WORK;
				} else {
					info.add(line(s, "info", random, b.getName()));
					heard = new Overhearing.Heard("sweethearts", a.getUUID(), b.getUUID(), a.getName().getString(), b.getName().getString(), 0L, today, f.id());
				}
			}
			case FANCY -> {
				Villager[] pair = sweet(others, random);
				if (pair == null) {
					s = Subject.TOWNSFOLK;
					name1 = others.isEmpty() ? Component.empty() : others.get(random.nextInt(others.size())).getName();
					if (others.isEmpty()) {
						s = Subject.WEATHER;
					}
				} else {
					name1 = pair[0].getName();
					name2 = pair[1].getName();
					info.add(line(s, "info", random, name1, name2));
					heard = new Overhearing.Heard("fancy", a.getUUID(), b.getUUID(), name1.getString(), name2.getString(), 0L, today, f.id());
				}
			}
			case GRUDGE -> {
				Villager foe = null;
				for (Villager o : others) {
					if (Neighbours.regard(a, o) <= Neighbours.DISLIKE && (foe == null || random.nextBoolean())) {
						foe = o;
					}
				}
				if (foe == null) {
					s = Subject.WORRY;
				} else {
					name1 = foe.getName();
					info.add(line(s, "info", random, name1));
					heard = new Overhearing.Heard("grudge", a.getUUID(), b.getUUID(), name1.getString(), "", 0L, today, f.id());
				}
			}
			case CRIME -> {
				List<List<Component>> gossip = Overhearing.gossipOf(level, f.id());
				if (gossip.isEmpty()) {
					s = Subject.WORRY;
				} else {
					List<Component> said = gossip.get(random.nextInt(gossip.size()));
					info.addAll(said);
					heard = new Overhearing.Heard("crime", a.getUUID(), b.getUUID(), said.get(said.size() - 1).getString(), "", 0L, today, f.id());
				}
			}
			case PLAN -> {
				BlockPos spot = Construction.standable(level, f.seat().offset(random.nextInt(25) - 12, 0, random.nextInt(25) - 12), 4);
				Component way = Directions.heading(Vec3.atCenterOf(f.seat()), Vec3.atCenterOf(spot));
				info.add(line(s, "info", random, way));
				info.add(line(s, "reply", random));
				heard = new Overhearing.Heard("plan", a.getUUID(), b.getUUID(), b.getName().getString(), way.getString(), spot.asLong(), today, f.id());
				MEETS.removeIf(m -> m.a().equals(a.getUUID()) || m.b().equals(a.getUUID()));
				MEETS.add(new Meet(a.getUUID(), b.getUUID(), f.id(), spot, today, lovers));
			}
			case STASH -> {
				BlockPos at = Rumours.place(level, k.place.focus());
				if (at == null) {
					s = Subject.HARVEST;
				} else {
					info.add(line(s, "info", random, Rumours.words(Vec3.atCenterOf(k.place.focus()), at)));
					heard = new Overhearing.Heard("stash", a.getUUID(), b.getUUID(), "", "", at.asLong(), today, f.id());
				}
			}
			default -> {
			}
		}
		k.subject = s;
		k.heard = heard;
		// (w1) the quiet sort of talk; and what a suspicious, spiteful or proud one says of others is kept close
		k.quiet = s.quiet || s == Subject.TOWNSFOLK && k.who.stream().anyMatch(v -> closeTempered(v));
		int n = LINES_LEAST + random.nextInt(LINES_MORE);
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(0, line(s, "open", random, name1, name2), false));
		List<Integer> mids = new ArrayList<>();
		for (int i = 0; i < MIDS; i++) {
			mids.add(i);
		}
		java.util.Collections.shuffle(mids, new java.util.Random(random.nextLong()));
		int speaker = 0;
		int m = 0;
		while (lines.size() < n - 1 && m < mids.size()) {
			speaker = next(k, speaker, random);
			lines.add(new Line(speaker, Component.translatable("sitdown.jaymoskingdoms." + s.key() + "." + mids.get(m++), name1, name2), false));
		}
		// (the real thing, said low, two lines in: who's sweet on whom, a grudge, a crime, where and when to meet, a hoard)
		int at = Math.min(2, lines.size());
		int teller = s == Subject.CRIME || s == Subject.PLAN || s == Subject.GRUDGE || s == Subject.SWEETHEARTS ? 0 : 1;
		for (Component c : info) {
			lines.add(at++, new Line(teller, c, true));
			teller = teller == 0 ? 1 : 0;
		}
		lines.add(new Line(next(k, speaker, random), line(s, "close", random, name1, name2), false));
		k.lines = lines;
		return true;
	}

	/** Who speaks after {@code last}: the other of two, or one of the other two of three. */
	private static int next(Talk k, int last, RandomSource random) {
		if (k.who.size() <= 2) {
			return last == 0 ? 1 : 0;
		}
		int n = random.nextInt(k.who.size() - 1);
		return n >= last ? n + 1 : n;
	}

	private static Component line(Subject s, String part, RandomSource random, Object... args) {
		int count = part.equals("open") ? OPENS : part.equals("close") ? CLOSES : INFOS;
		return Component.translatable("sitdown.jaymoskingdoms." + s.key() + "." + part + "." + random.nextInt(count), args);
	}

	/** Two of {@code folk} sweet on each other (who likes whom), or null. */
	private static Villager @Nullable [] sweet(List<Villager> folk, RandomSource random) {
		for (int tries = 0; tries < 24 && folk.size() >= 2; tries++) {
			Villager x = folk.get(random.nextInt(folk.size())), y = folk.get(random.nextInt(folk.size()));
			if (x != y && Neighbours.regard(x, y) >= Neighbours.LOVE) {
				return new Villager[] {x, y};
			}
		}
		return null;
	}

	/** A suspicious, spiteful or proud sort: what they say of others is kept low. */
	private static boolean closeTempered(Villager v) {
		Temperaments.Temperament t = Temperaments.of(v);
		return t == Temperaments.Temperament.SUSPICIOUS || t == Temperaments.Temperament.SPITEFUL || t == Temperaments.Temperament.PROUD;
	}

	/** (a3) A hot-headed, spiteful or suspicious sort: warns, then shoves. */
	private static boolean pushy(Villager v) {
		Temperaments.Temperament t = Temperaments.of(v);
		return t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.SPITEFUL || t == Temperaments.Temperament.SUSPICIOUS;
	}

	/** (w3) A careful sort: notices a listener and stares. */
	private static boolean careful(Villager v) {
		Temperaments.Temperament t = Temperaments.of(v);
		return t == Temperaments.Temperament.SUSPICIOUS || t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.DUTIFUL;
	}

	// ---- plans kept ------------------------------------------------------------------------------------------------

	/** (w2) A plan to meet made today: at dusk the two go there and talk low. */
	private static void meets(ServerLevel level, long t, long now) {
		long today = Festivals.day(level);
		MEETS.removeIf(m -> m.day() < today);
		if (t < MEET_FROM || t >= MEET_TO) {
			return;
		}
		for (Meet m : new ArrayList<>(MEETS)) {
			if (!(level.getEntity(m.a()) instanceof Villager a) || !(level.getEntity(m.b()) instanceof Villager b)) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), m.faction());
			if (f == null || !fit(a, t, now) || !fit(b, t, now)) {
				continue;
			}
			MEETS.remove(m);
			Seat one = new Seat(m.spot(), STAND, 0.0F), two = new Seat(Construction.standable(level, m.spot().east(), 2), STAND, 0.0F);
			Place place = new Place(m.spot(), List.of(one, two), false);
			List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(FOLK), v -> v.isAlive() && !v.isBaby());
			start(level, f, place, List.of(a, b), folk, m.lovers() ? Subject.SWEETHEARTS : level.getRandom().nextBoolean() ? Subject.GRUDGE : Subject.WORRY, now);
		}
	}

	// ---- w2: at the bell ----------------------------------------------------------------------------------------------

	/**
	 * (w2) Andy's pace picks (2026-12-15): at the bell in its meeting hours "they ... stand in twos and threes talking". The
	 * two or three of {@code who}, met there, stand in a ring a step from where they are, facing in, and have a real talk
	 * ({@link #write}), each talk in its own colour. False if no ring of standing room was found there, or nothing to say.
	 */
	static boolean standAt(ServerLevel level, Faction f, List<Villager> who) {
		if (who.size() < 2 || who.size() > 3) {
			return false;
		}
		for (Villager v : who) {
			if (busy(v) || unfit(v)) {
				return false;
			}
		}
		Vec3 c = Vec3.ZERO;
		for (Villager v : who) {
			c = c.add(v.position());
		}
		c = c.scale(1.0 / who.size());
		BlockPos centre = BlockPos.containing(c);
		if (TALKS.stream().anyMatch(k -> k.place.focus().closerThan(centre, 3.0))) {
			return false;
		}
		List<BlockPos> ring = new ArrayList<>();
		int[][] round = {{1, 0}, {-1, 1}, {-1, -1}, {-1, 0}, {1, 1}, {1, -1}, {0, 1}, {0, -1}};
		for (int[] o : round) {
			BlockPos q = centre.offset(o[0], 0, o[1]);
			if (standing(level, q)) {
				ring.add(q);
			}
		}
		// (as far apart round the ring as it allows: two face each other across it, three stand in a triangle)
		List<BlockPos> spots = new ArrayList<>();
		while (spots.size() < who.size() && !ring.isEmpty()) {
			BlockPos best = ring.getFirst();
			double bestD = -1.0;
			for (BlockPos q : ring) {
				double d = Double.MAX_VALUE;
				for (BlockPos s : spots) {
					d = Math.min(d, q.distSqr(s));
				}
				if (d > bestD) {
					best = q;
					bestD = d;
				}
			}
			spots.add(best);
			ring.remove(best);
		}
		if (spots.size() < who.size()) {
			return false;
		}
		List<Seat> seats = new ArrayList<>();
		for (BlockPos q : spots) {
			seats.add(new Seat(q, STAND, yaw(Vec3.atBottomCenterOf(q), Vec3.atBottomCenterOf(centre))));
		}
		Place place = new Place(centre, seats, false);
		List<Villager> folk = new ArrayList<>(Steadings.folk(level, f, FOLK));
		RandomSource random = level.getRandom();
		Talk k = new Talk(f.id(), place, Subject.WEATHER, false, Chats.colour(random), level.getGameTime());
		k.bell = true;
		k.who.addAll(who);
		k.seats.addAll(seats);
		if (!write(level, f, k, folk, null, random)) {
			return false;
		}
		TALKS.add(k);
		for (Villager v : who) {
			MEMBERS.put(v.getUUID(), k);
			Courses.fresh(v);
		}
		return true;
	}

	/**
	 * (w2) "or sit on a bench or step": a free seat with no table (a bench, a step) about the town's square within {@code reach}
	 * of {@code near}, the nearest first; null if none.
	 */
	static @Nullable Seat bench(ServerLevel level, Faction f, BlockPos near, double reach) {
		long now = level.getGameTime();
		Seat best = null;
		double bestD = reach * reach;
		for (Place p : places(level, f, f.seat().offset(-SQUARE, -UP, -SQUARE), f.seat().offset(SQUARE, UP, SQUARE), false, null, now)) {
			if (table(level, p.focus())) {
				continue;
			}
			for (Seat s : p.seats()) {
				double d = s.pos().distSqr(near);
				if (s.height() >= 0.0 && d < bestD && freeSeat(level, s)) {
					best = s;
					bestD = d;
				}
			}
		}
		return best;
	}

	/** Room to stand at {@code q}: nothing in the way there or overhead, firm ground under it. */
	private static boolean standing(ServerLevel level, BlockPos q) {
		return Loaded.made(level, q) && level.getBlockState(q).getCollisionShape(level, q).isEmpty()
			&& level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
			&& level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP);
	}

	// ---- people sitting there already -------------------------------------------------------------------------------

	/**
	 * Two or three of {@code who}, sitting near each other already ({@link SeatLife}, {@link TownFiresides}), get talking where
	 * they sit: the same real talk as any other, their hands as they were, and they sit on after it. False if they can't just now.
	 */
	static boolean strikeUp(ServerLevel level, Faction f, List<Villager> who, List<Villager> folk) {
		long now = level.getGameTime();
		if (who.size() < 2 || who.stream().anyMatch(v -> !rested(v) || unfit(v))) {
			return false;
		}
		List<Seat> seats = new ArrayList<>();
		Vec3 c = Vec3.ZERO;
		for (Villager v : who) {
			c = c.add(v.position());
			seats.add(new Seat(v.blockPosition(), CUSHION, v.getYRot()));
		}
		BlockPos focus = BlockPos.containing(c.scale(1.0 / who.size()));
		boolean tavern = false;
		for (Meals.Eatery e : Meals.eateries(level, f)) {
			tavern |= e.tavern() && new AABB(e.built().min()).minmax(new AABB(e.built().max())).contains(Vec3.atCenterOf(focus));
		}
		RandomSource random = level.getRandom();
		Talk k = new Talk(f.id(), new Place(focus, seats, tavern), Subject.WEATHER, false, Chats.colour(random), now);
		k.seatedAlready = true;
		k.who.addAll(who);
		k.seats.addAll(seats);
		k.seated.addAll(who);
		if (!write(level, f, k, folk, null, random)) {
			return false;
		}
		k.talking = true;
		k.nextAt = now + 20;
		// (whoever's sitting or standing about them already is no newcomer)
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(k.centre(), k.centre()).inflate(NEAR + 2.0),
			e -> e instanceof Villager || e instanceof ServerPlayer)) {
			if (!(e instanceof Villager v && who.contains(v))) {
				k.met.add(e.getUUID());
			}
		}
		TALKS.add(k);
		for (Villager v : who) {
			MEMBERS.put(v.getUUID(), k);
		}
		return true;
	}

	/** {@code v} is in no talk, and has had their rest from the last. */
	static boolean rested(Villager v) {
		return !busy(v) && RESTING.getOrDefault(v.getUUID(), 0L) < v.level().getGameTime();
	}

	/** The seats of {@code f}'s common places: about the square, in its cookhouses and its taverns. */
	static List<Place> common(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		List<Place> out = new ArrayList<>(square(level, f));
		for (Meals.Eatery e : Meals.eateries(level, f)) {
			out.addAll(places(level, f, e.built().min(), e.built().max(), e.tavern(), e.tavern() ? e.counter() : null, now));
		}
		return out;
	}

	/** The seats about {@code f}'s square. */
	static List<Place> square(ServerLevel level, Faction f) {
		return places(level, f, f.seat().offset(-SQUARE, -UP, -SQUARE), f.seat().offset(SQUARE, UP, SQUARE), false, null, level.getGameTime());
	}

	/** The seats within {@code reach} of {@code at} (a house's table and chairs). */
	static List<Place> by(ServerLevel level, Faction f, BlockPos at, int reach) {
		return places(level, f, at.offset(-reach, -2, -reach), at.offset(reach, 2, reach), false, null, level.getGameTime());
	}

	/** {@code s} is as it was when the seats were looked over: the bench or chair still there, or the floor still open. */
	static boolean stillSeat(ServerLevel level, Seat s) {
		return s.height() >= 0.0 ? seatHeight(level, s.pos()) >= 0.0 : level.getBlockState(s.pos()).getCollisionShape(level, s.pos()).isEmpty();
	}

	/** {@code f}'s square has new seats: looked over again next time. */
	static void lookAgain(Faction f) {
		LOOKED.remove(f.seat().offset(-SQUARE, -UP, -SQUARE).asLong() * 31 + f.seat().offset(SQUARE, UP, SQUARE).asLong());
	}

	// ---- places -------------------------------------------------------------------------------------------------------

	/** One of {@code places} with at least two seats nobody is in or headed for, or null. */
	private static @Nullable Place free(ServerLevel level, List<Place> places, RandomSource random) {
		List<Place> open = new ArrayList<>();
		for (Place p : places) {
			if (TALKS.stream().noneMatch(k -> k.place.focus().equals(p.focus())) && freeSeats(level, p) >= 2) {
				open.add(p);
			}
		}
		return open.isEmpty() ? null : open.get(random.nextInt(open.size()));
	}

	private static int freeSeats(ServerLevel level, Place p) {
		int n = 0;
		for (Seat s : p.seats()) {
			if (freeSeat(level, s)) {
				n++;
			}
		}
		return n;
	}

	/** Nobody sits there (a player, another talk) or is headed for it. */
	static boolean freeSeat(ServerLevel level, Seat s) {
		if (SeatLife.taken(s.pos(), level.getGameTime())) {
			return false;
		}
		for (Talk k : TALKS) {
			if (k.seats.contains(s)) {
				return false;
			}
		}
		return level.getEntitiesOfClass(net.minecraft.world.entity.decoration.Cushion.class, new AABB(s.pos()).inflate(0.3), c -> c.isVehicle()).isEmpty();
	}

	/** {@code v}'s home table (the one by their stove) and its seats, or null. */
	private static @Nullable Place home(ServerLevel level, Villager v) {
		BlockPos stove = Meals.stove(level, v, Festivals.day(level));
		BlockPos table = stove == null ? null : Meals.table(level, stove);
		if (table == null || !Loaded.made(level, table.offset(-3, -1, -3), table.offset(3, 1, 3))) {
			return null;
		}
		List<Seat> seats = around(level, table);
		return seats.size() >= 2 ? new Place(table, seats, false) : null;
	}

	/**
	 * The places in a box: each table (with the tables joined to it) and the seats drawn up round it, and each row of benches
	 * or steps with no table; in a tavern, a spot or two standing at the bar ({@code bar}). Kept a while.
	 */
	private static List<Place> places(ServerLevel level, Faction f, BlockPos min, BlockPos max, boolean tavern, @Nullable BlockPos bar, long now) {
		long key = min.asLong() * 31 + max.asLong();
		Long looked = LOOKED.get(key);
		if (looked != null && now - looked < PLACES_KEEP) {
			return PLACES.getOrDefault(key, List.of());
		}
		if (!Loaded.made(level, min, max)) {
			return List.of();
		}
		LOOKED.put(key, now);
		List<Place> out = new ArrayList<>();
		Set<BlockPos> used = new HashSet<>();
		List<BlockPos> loose = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(min, max)) {
			if (used.contains(p)) {
				continue;
			}
			if (table(level, p)) {
				BlockPos t = p.immutable();
				used.add(t);
				List<Seat> seats = around(level, t);
				seats.forEach(s -> used.add(s.pos()));
				if (seats.size() >= 2) {
					out.add(new Place(t, seats, tavern));
				}
			} else if (seatHeight(level, p) >= 0.0) {
				loose.add(p.immutable());
			}
		}
		// (benches and steps with no table: a row of two or three side by side)
		loose.removeAll(used);
		Set<BlockPos> taken = new HashSet<>();
		for (BlockPos p : loose) {
			if (taken.contains(p)) {
				continue;
			}
			List<BlockPos> row = new ArrayList<>(List.of(p));
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = p.relative(d);
				if (loose.contains(q) && !taken.contains(q) && row.size() < 3) {
					row.add(q);
				}
			}
			if (row.size() < 2) {
				continue;
			}
			taken.addAll(row);
			BlockPos mid = row.get(0);
			Direction front = front(level, mid);
			BlockPos fire = fire(level, mid);
			BlockPos focus = fire != null ? fire : mid.relative(front, 2);
			List<Seat> seats = new ArrayList<>();
			for (BlockPos s : row) {
				seats.add(new Seat(s, seatHeight(level, s), yaw(Vec3.atBottomCenterOf(s), Vec3.atBottomCenterOf(focus))));
			}
			out.add(new Place(focus, seats, tavern));
		}
		if (bar != null) {
			List<Seat> stand = new ArrayList<>();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = bar.relative(d);
				if (level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
					&& level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP)) {
					stand.add(new Seat(q, STAND, yaw(Vec3.atBottomCenterOf(q), Vec3.atBottomCenterOf(bar))));
				}
			}
			if (stand.size() >= 2) {
				out.add(new Place(bar, stand, true));
			}
		}
		PLACES.put(key, List.copyOf(out));
		return out;
	}

	/** A table: one named so (not a work table), a carpentry table, or a fence post with a plate or a carpet on it. */
	private static boolean table(ServerLevel level, BlockPos p) {
		BlockState st = level.getBlockState(p);
		String path = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
		if (path.endsWith("table")) {
			return !path.contains("crafting") && !path.contains("enchanting") && !path.contains("cartography") && !path.contains("fletching")
				&& !path.contains("smithing");
		}
		BlockState top = level.getBlockState(p.above());
		return st.is(BlockTags.FENCES) && (top.is(BlockTags.PRESSURE_PLATES) || top.is(BlockTags.WOOL_CARPETS));
	}

	/** The seats round table {@code t} (and the tables joined to it): chairs, stools, benches, steps; else cushions on the floor. */
	private static List<Seat> around(ServerLevel level, BlockPos t) {
		List<BlockPos> tables = new ArrayList<>(List.of(t));
		for (int i = 0; i < tables.size() && tables.size() < 6; i++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = tables.get(i).relative(d);
				if (!tables.contains(q) && table(level, q)) {
					tables.add(q.immutable());
				}
			}
		}
		List<Seat> seats = new ArrayList<>(), floor = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>(tables);
		for (BlockPos tb : tables) {
			Vec3 face = Vec3.atBottomCenterOf(tb);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = tb.relative(d);
				if (!seen.add(q)) {
					continue;
				}
				double h = seatHeight(level, q);
				if (h >= 0.0) {
					seats.add(new Seat(q.immutable(), h, yaw(Vec3.atBottomCenterOf(q), face)));
				} else if (level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
					&& level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP)) {
					floor.add(new Seat(q.immutable(), CUSHION, yaw(Vec3.atBottomCenterOf(q), face)));
				}
			}
		}
		// (a table with fewer than two seats: cushions on the floor by it make up the rest)
		for (Seat s : floor) {
			if (seats.size() >= 3) {
				break;
			}
			seats.add(s);
		}
		return seats;
	}

	/** How high up the seat at {@code p} one sits (a bottom stair, a bench, a Hearthstead chair), or -1 if it's no seat. */
	static double seatHeight(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
			return -1.0;
		}
		if (s.getBlock() instanceof StairBlock) {
			if (s.getValue(StairBlock.HALF) != Half.BOTTOM) {
				return -1.0;
			}
			Direction back = s.getValue(StairBlock.FACING);
			// (no step of a staircase)
			if (level.getBlockState(p.relative(back).above()).getBlock() instanceof StairBlock
				|| level.getBlockState(p.relative(back.getOpposite()).below()).getBlock() instanceof StairBlock) {
				return -1.0;
			}
			return 0.5;
		}
		if (BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().endsWith("_bench")) {
			return 0.5;
		}
		String name = Hearthstead.name(s);
		return name != null && Hearthstead.SEATS.containsKey(name) ? Hearthstead.SEATS.get(name) : -1.0;
	}

	/** The way one sitting at {@code p} faces: a stair's open side, else any open side. */
	private static Direction front(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		if (s.getBlock() instanceof StairBlock) {
			return s.getValue(StairBlock.FACING).getOpposite();
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(p.relative(d)).getCollisionShape(level, p.relative(d)).isEmpty()) {
				return d;
			}
		}
		return Direction.NORTH;
	}

	/** A lit campfire a bench at {@code p} is drawn up to, or null: they face it. */
	private static @Nullable BlockPos fire(ServerLevel level, BlockPos p) {
		if (level.getBlockState(p).getBlock() instanceof StairBlock) {
			return null;
		}
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-FIRE_NEAR, -1, -FIRE_NEAR), p.offset(FIRE_NEAR, 1, FIRE_NEAR))) {
			if (Loaded.made(level, q) && net.minecraft.world.level.block.CampfireBlock.isLitCampfire(level.getBlockState(q))) {
				return q.immutable();
			}
		}
		return null;
	}

	static float yaw(Vec3 from, Vec3 to) {
		return (float)(Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90.0);
	}

	// ---- a talk under way -------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Talk k, long t, long now) {
		for (Villager v : k.who) {
			if (!v.isAlive() || v.isRemoved() || unfit(v) || k.seatedAlready && !GroundSeats.sitting(v)) {
				end(k, false);
				return;
			}
		}
		boolean late = k.seatedAlready ? t >= Homes.BEDTIME : k.bell ? t >= Routines.NIGHT : !(t >= DAY_FROM && t < DAY_TO + 400L || t >= EVENING_FROM && t < EVENING_TO);
		if (late && k.endAt < 0) {
			k.endAt = now;
		}
		if (!k.talking) {
			gather(level, k, now);
			return;
		}
		for (Villager v : k.who) {
			stay(k, v);
		}
		reactions(level, k, now);
		if (!TALKS.contains(k)) {
			return;
		}
		serve(level, k, now);
		if (k.staring != null && now < k.stareUntil) {
			k.nextAt = Math.max(k.nextAt, now + EVERY);
			return;
		}
		k.staring = null;
		if (paused(level, k)) {
			k.nextAt = Math.max(k.nextAt, now + EVERY);
			return;
		}
		if (k.endAt >= 0) {
			if (now >= k.endAt) {
				end(k, false);
			}
			return;
		}
		if (now < k.nextAt) {
			return;
		}
		if (k.line >= k.lines.size()) {
			k.endAt = now + LINGER;
			return;
		}
		say(level, k, k.lines.get(k.line++), now);
	}

	/** Can't stay at it: frightened, hurt, set on, downed, asleep, called to talk by a player, rioting. */
	static boolean unfit(Villager v) {
		return v.isSleeping() || v.hurtTime > 0 || Downed.isDowned(v) || McaCompat.panicking(v) || Frights.afraid(v.getUUID()) || Comrades.target(v) != null
			|| Approaches.talking(v) || McaCompat.busy(v) || Theft.rioting(v) || FireAlarm.alarmed(v);
	}

	/** They go to their seats and sit; once two (or all) are down, the talk begins. */
	private static void gather(ServerLevel level, Talk k, long now) {
		for (int i = 0; i < k.who.size(); i++) {
			Villager v = k.who.get(i);
			Seat s = k.seats.get(i);
			if (k.seated.contains(v)) {
				stay(k, v);
				continue;
			}
			Vec3 at = Vec3.atBottomCenterOf(s.pos());
			if (v.position().distanceToSqr(at) > 1.9 * 1.9) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, s.pos(), WALK, 0);
				continue;
			}
			boolean down = s.height() >= 0.0 ? GroundSeats.sitOn(v, s.pos(), s.height(), s.yaw())
				: s.height() == CUSHION ? GroundSeats.sitDown(v, Vec3.atBottomCenterOf(k.place.focus())) : true;
			if (down) {
				k.seated.add(v);
				if (k.place.tavern() ? s.height() == STAND : s.height() != STAND) {
					// (food or a drink in hand: brought along; in the tavern, the barkeep brings it)
					hold(k, v, level.getRandom().nextInt(3) == 0 ? Items.HONEY_BOTTLE : food(level.getRandom()));
				}
			}
		}
		boolean all = k.seated.size() == k.who.size();
		if (all || now - k.started > GATHER_TICKS && k.seated.size() >= 2) {
			// (any still on their way after all that are left out of it)
			for (int i = k.who.size() - 1; i >= 0; i--) {
				Villager v = k.who.get(i);
				if (!k.seated.contains(v)) {
					k.who.remove(i);
					k.seats.remove(i);
					MEMBERS.remove(v.getUUID());
				}
			}
			k.talking = true;
			k.nextAt = now + 20;
			// (whoever's about already is part of the scene, not someone coming near)
			Vec3 c = k.centre();
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(NEAR + 1.0), e -> e instanceof Villager || e instanceof ServerPlayer)) {
				if (!(e instanceof Villager v && k.who.contains(v))) {
					k.met.add(e.getUUID());
				}
			}
		} else if (now - k.started > GATHER_TICKS) {
			end(k, false);
		}
	}

	/** Seated, or standing at their spot: still, and turned to whoever is talking. */
	private static void stay(Talk k, Villager v) {
		if (!GroundSeats.sitting(v)) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
		}
		Villager look = null;
		if (k.talking && k.line > 0 && k.line <= k.lines.size()) {
			int sp = k.lines.get(k.line - 1).speaker();
			look = sp < k.who.size() ? k.who.get(sp) : null;
		}
		if (look == null || look == v) {
			for (Villager o : k.who) {
				if (o != v) {
					look = o;
					break;
				}
			}
		}
		if (look != null && look != v) {
			v.getLookControl().setLookAt(look.getX(), look.getEyeY(), look.getZ());
		}
	}

	private static void say(ServerLevel level, Talk k, Line line, long now) {
		RandomSource random = level.getRandom();
		Villager v = k.who.get(Math.min(line.speaker(), k.who.size() - 1));
		if (k.quiet) {
			List<ServerPlayer> read = Speech.quietly(level, v, line.words(), k.colour, HEARD, READ_NEAR, SNEAK_READ);
			if (line.info() && k.heard != null) {
				for (ServerPlayer p : read) {
					Overhearing.heard(p, k.heard);
				}
			}
		} else {
			Speech.chat(level, v, line.words(), k.colour, HEARD);
		}
		// (gestures: hands going, a point, a laugh, a look round before the secret, a shake of the head; a nod back)
		Chats.Emote emote = line.info() ? Chats.Emote.LOOK_AROUND
			: switch (random.nextInt(8)) {
				case 0 -> Chats.Emote.POINT;
				case 1 -> k.quiet ? Chats.Emote.SHAKE : Chats.Emote.LAUGH;
				case 2 -> Chats.Emote.RUB_HEAD;
				case 3 -> Chats.Emote.NOD;
				default -> Chats.Emote.GESTURE;
			};
		Chats.emote(level, v, emote);
		for (Villager o : k.who) {
			if (o != v && random.nextInt(3) == 0) {
				Chats.emote(level, o, k.quiet || random.nextBoolean() ? Chats.Emote.NOD : Chats.Emote.LAUGH);
			}
			// (a bite or a sip between lines)
			if (o != v && k.held.containsKey(o) && random.nextInt(4) == 0) {
				o.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, o.getX(), o.getY(), o.getZ(), k.held.get(o) == Items.HONEY_BOTTLE ? SoundEvents.GENERIC_DRINK.value() : SoundEvents.GENERIC_EAT.value(),
					SoundSource.NEUTRAL, 0.4F, 1.0F);
			}
		}
		int letters = line.words().getString().length();
		k.nextAt = now + Math.min(LINE_MOST, LINE_TICKS + letters * LETTER_TICKS);
	}

	// ---- someone comes near ---------------------------------------------------------------------------------------

	/** (a1 to a3, w3) Players and villagers coming near, and players listening in. */
	private static void reactions(ServerLevel level, Talk k, long now) {
		Vec3 c = k.centre();
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(c, c).inflate(LISTEN + 1.0), p -> !p.isSpectator() && p.isAlive())) {
			double d = nearest(k, p);
			boolean seen = seen(k, p, d);
			UUID id = p.getUUID();
			Long warnedAt = k.warned.get(id);
			if (warnedAt != null) {
				if (d <= NEAR && now - warnedAt >= WARN_GRACE) {
					shove(level, k, p, now);
					return;
				}
				if (d > NEAR + 1.5) {
					k.warned.remove(id);
					k.met.remove(id);
				}
				continue;
			}
			// (one marked in this town as a snoop: any talk goes quiet on them)
			boolean marked = Overhearing.snoop(p, k.faction);
			if (d <= NEAR && seen && k.met.add(id)) {
				approached(level, k, p, marked, now);
				if (!TALKS.contains(k)) {
					return;
				}
				continue;
			}
			if (!k.quiet || !seen || p.isShiftKeyDown() || d > LISTEN) {
				k.watched.remove(id);
				k.close.remove(id);
				continue;
			}
			// (w3) listening in, in plain sight
			int w = k.watched.merge(id, EVERY, Integer::sum);
			if (w >= NOTICE && k.staring == null) {
				for (Villager v : k.who) {
					if (careful(v)) {
						k.staring = v.getUUID();
						k.stareUntil = now + STARE;
						v.getLookControl().setLookAt(p);
						say(level, v, "stare", Speech.YELLOW);
						break;
					}
				}
			}
			if (w >= NOTICE && d <= READ_NEAR && k.close.merge(id, EVERY, Integer::sum) >= CAUGHT) {
				Villager v = nearestMember(k, p);
				say(level, v, "caught", Speech.RED);
				Overhearing.caught(level, p, k.faction);
				walkOff(k, p.position());
				return;
			}
		}
		for (Villager o : level.getEntitiesOfClass(Villager.class, new AABB(c, c).inflate(NEAR), o -> o.isAlive() && !o.isBaby() && !k.who.contains(o))) {
			if (MEMBERS.containsKey(o.getUUID()) || o == k.barkeep || o.isSleeping() || Meals.cook(o) || KitchenHands.busy(o) || isBarkeep(o)
				|| nearest(k, o) > NEAR || !k.met.add(o.getUUID())) {
				continue;
			}
			approached(level, k, o, false, now);
			if (!TALKS.contains(k)) {
				return;
			}
		}
	}

	private static boolean isBarkeep(Villager v) {
		for (Talk k : TALKS) {
			if (k.barkeep == v) {
				return true;
			}
		}
		return false;
	}

	/** {@code who} has come near: an open talk goes on, a quiet one changes subject or breaks off, or a pushy sort warns them. */
	private static void approached(ServerLevel level, Talk k, LivingEntity who, boolean marked, long now) {
		Villager near = nearestMember(k, who);
		if (!k.quiet && !marked) {
			// (an open talk carries on: a nod to the newcomer)
			near.getLookControl().setLookAt(who);
			Chats.emote(level, near, Chats.Emote.NOD);
			return;
		}
		Villager pushy = null;
		for (Villager v : k.who) {
			if (pushy(v)) {
				pushy = v;
				break;
			}
		}
		if (pushy != null && k.quiet) {
			pushy.getLookControl().setLookAt(who);
			if (who instanceof ServerPlayer p) {
				say(level, pushy, "warn", Speech.YELLOW);
				k.warned.put(p.getUUID(), now);
			} else if (who instanceof Villager o) {
				say(level, pushy, "mind", Speech.YELLOW);
				Vec3 away = o.position().subtract(k.centre()).normalize();
				BehaviorUtils.setWalkAndLookTargetMemories(o, BlockPos.containing(o.position().add(away.scale(6))), WALK, 1);
			}
			return;
		}
		if (k.who.stream().anyMatch(v -> Temperaments.of(v) == Temperaments.Temperament.TIMID) || k.subject.secret()) {
			// (a shy sort, or a secret between them: cut short, and off they go)
			say(level, near, "cut", Speech.WHITE);
			walkOff(k, who.position());
			return;
		}
		// (the subject changed, loud enough to hear: the weather)
		Speech.chat(level, near, Component.translatable("sitdown.jaymoskingdoms.anyway." + level.getRandom().nextInt(SAYS)), k.colour, HEARD);
		Chats.emote(level, near, Chats.Emote.RUB_HEAD);
		k.subject = Subject.WEATHER;
		k.quiet = false;
		k.heard = null;
		RandomSource random = level.getRandom();
		List<Line> rest = new ArrayList<>(k.lines.subList(0, Math.min(k.line, k.lines.size())));
		int left = Math.max(2, k.lines.size() - k.line);
		int speaker = 0;
		for (int i = 0; i < left - 1; i++) {
			speaker = next(k, speaker, random);
			rest.add(new Line(speaker, Component.translatable("sitdown.jaymoskingdoms.weather." + random.nextInt(MIDS)), false));
		}
		rest.add(new Line(next(k, speaker, random), line(Subject.WEATHER, "close", random), false));
		k.lines = rest;
		k.nextAt = now + LINE_TICKS;
	}

	/** (a3) Warned once and still there: a shove back a step, and they leave it there. */
	private static void shove(ServerLevel level, Talk k, ServerPlayer p, long now) {
		Villager v = null;
		for (Villager o : k.who) {
			if (pushy(o) && (v == null || o.distanceToSqr(p) < v.distanceToSqr(p))) {
				v = o;
			}
		}
		if (v == null) {
			v = nearestMember(k, p);
		}
		GroundSeats.standUp(v);
		v.getLookControl().setLookAt(p);
		if (v.distanceToSqr(p) <= SHOVE_REACH * SHOVE_REACH) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			p.knockback(0.6, v.getX() - p.getX(), v.getZ() - p.getZ(), level.damageSources().mobAttack(v), 0.0F);
			p.needsSync = true;
			p.syncVelocity = true;
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.8F);
			say(level, v, "shove", Speech.RED);
			Overhearing.shoved(p, v, now);
		} else {
			say(level, v, "warn", Speech.RED);
		}
		walkOff(k, p.position());
	}

	/** Whether {@code p} would be noticed: not sneaking, in front of one of them with nothing between; or right on top of them. */
	private static boolean seen(Talk k, ServerPlayer p, double d) {
		if (d < 1.5) {
			return true;
		}
		if (p.isShiftKeyDown() || p.isInvisible()) {
			return false;
		}
		for (Villager v : k.who) {
			Vec3 to = p.getEyePosition().subtract(v.getEyePosition()).normalize();
			if (v.getViewVector(1.0F).dot(to) > -0.2 && v.hasLineOfSight(p)) {
				return true;
			}
		}
		return false;
	}

	private static double nearest(Talk k, LivingEntity e) {
		double best = Double.MAX_VALUE;
		for (Villager v : k.who) {
			best = Math.min(best, v.distanceTo(e));
		}
		return best;
	}

	private static Villager nearestMember(Talk k, LivingEntity e) {
		Villager best = k.who.get(0);
		for (Villager v : k.who) {
			if (v.distanceToSqr(e) < best.distanceToSqr(e)) {
				best = v;
			}
		}
		return best;
	}

	/** A pushy sort waiting for a warned player to go: the talk holds till they do. */
	private static boolean paused(ServerLevel level, Talk k) {
		for (UUID id : k.warned.keySet()) {
			if (level.getPlayerByUUID(id) instanceof ServerPlayer p && nearest(k, p) <= NEAR + 1.5) {
				return true;
			}
		}
		return false;
	}

	// ---- the barkeep ------------------------------------------------------------------------------------------------

	/** (t2) In a tavern, its cook takes a drink to each who has none, one at a time. */
	private static void serve(ServerLevel level, Talk k, long now) {
		if (!k.place.tavern()) {
			return;
		}
		if (k.barkeep == null) {
			Villager need = null;
			for (Villager v : k.who) {
				if (!k.held.containsKey(v)) {
					need = v;
					break;
				}
			}
			if (need == null) {
				return;
			}
			for (Villager c : level.getEntitiesOfClass(Villager.class, new AABB(k.place.focus()).inflate(24.0), c -> c.isAlive() && Meals.cook(c))) {
				boolean taken = false;
				for (Talk o : TALKS) {
					taken |= o.barkeep == c;
				}
				if (!taken && !MEMBERS.containsKey(c.getUUID()) && !Routines.busy(c) && !Meals.eating(c) && !unfit(c)) {
					k.barkeep = c;
					k.serving = need;
					break;
				}
			}
			if (k.barkeep == null) {
				// (no barkeep about: they fetched their own at the bar)
				hold(k, need, Items.HONEY_BOTTLE);
			}
			return;
		}
		Villager b = k.barkeep, to = k.serving;
		if (!b.isAlive() || to == null || !k.who.contains(to) || unfit(b)) {
			k.barkeep = null;
			k.serving = null;
			return;
		}
		if (b.distanceToSqr(to) > 2.2 * 2.2) {
			BehaviorUtils.setWalkAndLookTargetMemories(b, to, WALK, 1);
			return;
		}
		b.getLookControl().setLookAt(to);
		b.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, to.getX(), to.getY(), to.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.5F, 1.0F);
		say(level, b, "serve", Speech.WHITE);
		hold(k, to, level.getRandom().nextInt(4) == 0 ? food(level.getRandom()) : Items.HONEY_BOTTLE);
		k.barkeep = null;
		k.serving = null;
	}

	// ---- endings -----------------------------------------------------------------------------------------------------

	/** They break off and walk away from {@code from}. */
	private static void walkOff(Talk k, Vec3 from) {
		List<Villager> who = List.copyOf(k.who);
		end(k, true);
		for (Villager v : who) {
			SeatLife.leave(v);
			Vec3 away = v.position().subtract(from);
			away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
			BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(v.position().add(away.scale(8))), WALK, 1);
		}
	}

	/** The talk's over; {@code away}: they get up and go, even those who'd been sitting there before it. */
	private static void end(Talk k, boolean away) {
		TALKS.remove(k);
		long now = k.who.isEmpty() ? 0L : k.who.get(0).level().getGameTime();
		for (Villager v : k.who) {
			MEMBERS.remove(v.getUUID());
			if (!k.seatedAlready || away) {
				GroundSeats.standUp(v);
			}
			Item item = k.held.get(v);
			ItemStack in = v.getMainHandItem();
			if (item != null && in.is(item) && WorkScenes.isMarked(in)) {
				v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			}
			RESTING.put(v.getUUID(), now + (k.seatedAlready ? REST_SEATED : REST));
			if (k.bell) {
				// ((w2) "then walk off with a purpose": the next thing taken up at once, not stood about: Routines)
				Routines.soon(v);
			}
		}
		k.held.clear();
		k.barkeep = null;
	}

	// ---- bits ---------------------------------------------------------------------------------------------------------

	private static void hold(Talk k, Villager v, Item item) {
		if (v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			k.held.put(v, item);
		} else {
			k.held.put(v, Items.AIR);
		}
	}

	private static Item food(RandomSource random) {
		return switch (random.nextInt(5)) {
			case 0 -> Items.BREAD;
			case 1 -> Items.APPLE;
			case 2 -> Items.COOKIE;
			case 3 -> Items.BAKED_POTATO;
			default -> Items.PUMPKIN_PIE;
		};
	}

	private static void say(ServerLevel level, Villager v, String kind, int color) {
		Speech.say(level, v, Component.translatable("sitdown.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(SAYS)), color, HEARD);
	}
}
