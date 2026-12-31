package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.jaymoskingdoms.night.undead.Unlit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * How the sides stand with each other, and the wars that come of it (Andy's picks g1-g4, 2026-12-23, after enRAGE's
 * unscripted wars: relations, a goal, heat, truces).
 * <ul>
 * <li><b>Standings</b> (g1): every pair of sides (a realm {@code f:<id>}, a tribe, a warband, an illager host, a pirate
 * crew (their {@link Rivals} ladders), {@link #HOLLOW} and {@link #UNLIT}) has a standing from {@code -100} to
 * {@code 100}: friendly, easy, wary, bitter, a blood feud ({@link #word}). It starts where the lore puts it
 * ({@link #START}, Lore.md "How the wild sides stand") and moves: a fight between their bands, one of theirs killed by
 * one of the other's (a captain's death most), a truce broken, a cart of trade between them. Left alone it drifts back
 * a point every third day. Two realms' standing is their {@link Relations}, which this only reads.</li>
 * <li><b>Wars</b> (g2): two sides with camps whose standing is a blood feud and whose camps are within {@link #SHARED}
 * blocks go to war: no timer, only bitterness and shared ground. A war has a goal (take a camp, drive them out, hold the
 * ground between), a heat that every fight and dead captain raises and each day cools, truces that may be broken, and
 * an end: one side gets its goal ({@link #WINS} fights won and {@link #LEAD} ahead), one breaks (no camps left), they
 * make peace, or it burns out. Its fights are field battles between the two camps' bands ({@link FieldBattles},
 * {@link FieldMusters#feud}'s kind), heard and found as any other.</li>
 * <li><b>Finding it</b> (g3): the battles go into the road's word and are heard from afar as field battles are; near the
 * ground between the camps a few of one side lie in wait ({@link #near}); a war band walks on the other's camp when
 * someone is there to see it; the post carries the war's start, truces, their breaking and its end.</li>
 * <li><b>The kingmaker</b> (g4): a player who kills a captain of a side at war makes its war falter (a fight lost, and
 * weaker for days), and the other side remembers: its grudge on them falls and its folk who know them warm to them.</li>
 * </ul>
 * A war's end doesn't take a camp off the map: the loser's camp is sacked (half its coin to the victor, its stores
 * spoiled, weak for a week). Camps still fall only as they did, to whoever kills their chief.
 * <p>Cost: nothing each tick. A death looks up two sides. Once a day every pair of sides with camps is weighed (a few
 * hundred pairs at most).
 */
final class SideWars {
	static final String HOLLOW = "hollow", UNLIT = "unlit", REALM = "f:";
	/** Where a standing is called friendly, easy, wary and bitter (below that: a blood feud). */
	static final int FRIENDLY = 40, EASY = 10, WARY = -20, BITTER = -60;
	/** What moves it: a fight between their bands, one killed by the other's, a captain so, a truce broken, a cart of trade. */
	static final int FOUGHT = -5, KILLED = -1, NAMED = -6, FORSWORN = -15, DEAL = 2;
	/** How near (blocks) two sides' camps must be to share ground. */
	static final double SHARED = 700.0;
	/** A war's heat at its start, what each fight and captain adds, what a day cools, and the fights to win it by how many. */
	static final int HEAT_START = 30, HEAT_FIGHT = 12, HEAT_CAPTAIN = 10, HEAT_BROKEN = 20, COOLS = 2, WINS = 3, LEAD = 2;
	/** Days a truce lasts, and those in wait near the ground between. */
	static final int TRUCE_DAYS = 3, AMBUSH = 3;
	static final String AMBUSH_TAG = "jaymoskingdoms.war_ambush";
	static final int GOAL_CAMP = 0, GOAL_DRIVE = 1, GOAL_GROUND = 2;
	/** What the helped side's grudge on a kingmaker falls by, and how its folk who know them warm. */
	static final int HELPED = -12, WARMS = 6, EASES = 4;

	/**
	 * Where each pair of kinds starts (Lore.md, "How the wild sides stand"): realm, goblin, orc, barbarian, illager, pirate,
	 * the Hollow, the Unlit.
	 */
	static final int[][] START = {
		{0, -35, -50, -35, -55, -30, -80, -45},
		{-35, 0, -25, 15, -20, 0, -70, -40},
		{-50, -25, 0, -20, -45, -10, -70, -40},
		{-35, 15, -20, 0, -30, 10, -70, -35},
		{-55, -20, -45, -30, 0, -15, -75, -30},
		{-30, 0, -10, 10, -15, 0, -70, -35},
		{-80, -70, -70, -70, -75, -70, 0, 15},
		{-45, -40, -40, -35, -30, -35, 15, 0}};

	/** One war: who ({@code a} began it), what for, how hot, how it stands. */
	static final class War {
		final String a, b;
		int goal, camp = -1, heat = HEAT_START, winsA, winsB;
		long started, truce = -1L, lastFight = -100L, band = -100L;

		War(String a, String b) {
			this.a = a;
			this.b = b;
		}

		CompoundTag toNbt() {
			CompoundTag t = new CompoundTag();
			t.putString("a", a);
			t.putString("b", b);
			t.putIntArray("n", new int[] {goal, camp, heat, winsA, winsB});
			t.putLongArray("t", new long[] {started, truce, lastFight, band});
			return t;
		}

		static @Nullable War fromNbt(CompoundTag t) {
			String a = t.getStringOr("a", ""), b = t.getStringOr("b", "");
			if (a.isEmpty() || b.isEmpty()) {
				return null;
			}
			War w = new War(a, b);
			int[] n = java.util.Arrays.copyOf(t.getIntArray("n").orElse(new int[0]), 5);
			long[] l = java.util.Arrays.copyOf(t.getLongArray("t").orElse(new long[0]), 4);
			w.goal = n[0];
			w.camp = n[1];
			w.heat = n[2];
			w.winsA = n[3];
			w.winsB = n[4];
			w.started = l[0];
			w.truce = l[1];
			w.lastFight = l[2];
			w.band = l[3];
			return w;
		}
	}

	private SideWars() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register(SideWars::died);
	}

	// ---- sides and standings (g1) -------------------------------------------------------------------------------------------

	/** A side's key as standings keep it: every ladder of the risen dead is the Hollow's. */
	static String canon(String key) {
		return key.startsWith(Rivals.Side.RAISED.key + "@") ? HOLLOW : key;
	}

	/** The row of {@link #START} for {@code key}, or -1 for a side that keeps no standings (the Hornkin, a player's Bane). */
	static int kind(String key) {
		if (key.startsWith(REALM)) {
			return 0;
		}
		if (key.equals(HOLLOW)) {
			return 6;
		}
		if (key.equals(UNLIT)) {
			return 7;
		}
		return switch (Rivals.side(key)) {
			case GOBLIN -> key.startsWith(Tribes.GOBLIN + "@") ? 1 : -1;
			case ORC -> 2;
			case BARBARIAN -> 3;
			case ILLAGER -> 4;
			case PIRATE -> 5;
			case RAISED -> 6;
			default -> -1;
		};
	}

	static String pair(String a, String b) {
		return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
	}

	/** Where {@code a} and {@code b} start, before anything has passed between them. */
	static int start(String a, String b) {
		int ka = kind(a), kb = kind(b);
		return ka < 0 || kb < 0 || a.equals(b) ? 0 : START[ka][kb];
	}

	/** How {@code a} and {@code b} stand now. */
	static int standing(MinecraftServer server, String a, String b) {
		return standing(server, Sides.get(server), canon(a), canon(b));
	}

	static int standing(@Nullable MinecraftServer server, Sides s, String a, String b) {
		if (a.equals(b)) {
			return 100;
		}
		if (server != null && a.startsWith(REALM) && b.startsWith(REALM)) {
			try {
				return switch (Relations.between(server, Integer.parseInt(a.substring(2)), Integer.parseInt(b.substring(2)))) {
					case ALLIED -> 60;
					case NEUTRAL -> 0;
					case RIVAL -> -40;
					case WAR -> -80;
				};
			} catch (NumberFormatException bad) {
				return 0;
			}
		}
		return s.standings.getOrDefault(pair(a, b), start(a, b));
	}

	/** Their standing moves by {@code by} (never two realms': that is their own affair). */
	static void shift(Sides s, String a, String b, int by) {
		a = canon(a);
		b = canon(b);
		if (a.equals(b) || kind(a) < 0 || kind(b) < 0 || a.startsWith(REALM) && b.startsWith(REALM) || by == 0) {
			return;
		}
		int start = start(a, b), now = Math.clamp(s.standings.getOrDefault(pair(a, b), start) + by, -100, 100);
		if (now == start) {
			s.standings.remove(pair(a, b));
		} else {
			s.standings.put(pair(a, b), now);
		}
		s.setDirty();
	}

	/** What a standing is called: {@code friendly}, {@code easy}, {@code wary}, {@code bitter} or {@code feud}. */
	static String word(int standing) {
		return standing >= FRIENDLY ? "friendly" : standing >= EASY ? "easy" : standing > WARY ? "wary" : standing > BITTER ? "bitter" : "feud";
	}

	/** A side's name. */
	static Component name(MinecraftServer server, String key) {
		if (key.startsWith(REALM)) {
			try {
				Faction f = Factions.get(server, Integer.parseInt(key.substring(2)));
				return f == null ? Component.translatable("side.jaymoskingdoms.realm") : Component.literal(f.name());
			} catch (NumberFormatException bad) {
				return Component.translatable("side.jaymoskingdoms.realm");
			}
		}
		return key.equals(HOLLOW) || key.equals(UNLIT) ? Component.translatable("side.jaymoskingdoms." + key) : Rivals.name(key);
	}

	/** The side {@code e} is of, or null for anyone who is of none. */
	static @Nullable String keyOf(Entity e) {
		if (Unlit.sect(e)) {
			return UNLIT;
		}
		if (HollowCaptains.is(e)) {
			return HOLLOW;
		}
		String ladder = Rivals.of(e);
		if (ladder != null) {
			return canon(ladder);
		}
		if (e instanceof Mob mob && e instanceof LivingEntity l && Recollections.rememberer(l) && e.level() instanceof ServerLevel level) {
			Faction f = Approaches.home(level, mob);
			return f == null ? null : f.type() == FactionType.BARBARIAN ? null : REALM + Wars.top(level.getServer(), f).id();
		}
		return null;
	}

	/** One of a side died by another's hand: their standing falls (a captain's death most), a war between them runs hotter; a player's kill may make a kingmaker of them. */
	private static void died(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || !(dead instanceof Mob) || !(source.getEntity() instanceof LivingEntity by) || by == dead) {
			return;
		}
		String theirs = keyOf(dead);
		if (theirs == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		boolean named = Captains.is(dead);
		if (by instanceof ServerPlayer player) {
			if (named) {
				kingmaker(level, theirs, player);
			}
			return;
		}
		String killers = keyOf(by);
		if (killers == null || killers.equals(theirs)) {
			return;
		}
		Sides s = Sides.get(server);
		shift(s, theirs, killers, named ? NAMED : KILLED);
		War w = s.wars.get(pair(theirs, killers));
		if (w != null) {
			w.heat = Math.min(100, w.heat + (named ? HEAT_CAPTAIN : 1));
			s.setDirty();
		}
	}

	/** (From {@code Caravans.arrive}) a cart of trade came in between camps {@code home} and {@code to}: two sides that deal stand a little better. */
	static void dealt(MinecraftServer server, Faction home, Faction to) {
		String a = Rivals.of(server, home.id()), b = Rivals.of(server, to.id());
		if (a != null && b != null && !a.equals(b)) {
			shift(Sides.get(server), a, b, DEAL);
		}
	}

	// ---- wars (g2) -----------------------------------------------------------------------------------------------------------

	/** The side {@code side} is at war with now (not in a truce), or null. */
	static @Nullable String warWord(MinecraftServer server, String side) {
		long today = Deeds.today(server);
		for (War w : Sides.get(server).wars.values()) {
			if (w.truce < today && (w.a.equals(side) || w.b.equals(side))) {
				return w.a.equals(side) ? w.b : w.a;
			}
		}
		return null;
	}

	static void daily(ServerLevel level, Sides s, long today) {
		MinecraftServer server = level.getServer();
		if (today % 3L == 0L && !s.standings.isEmpty()) {
			for (Map.Entry<String, Integer> e : List.copyOf(s.standings.entrySet())) {
				int at = e.getKey().indexOf('|');
				String a = e.getKey().substring(0, at), b = e.getKey().substring(at + 1);
				if (!s.wars.containsKey(e.getKey())) {
					shift(s, a, b, Integer.compare(start(a, b), e.getValue()));
				}
			}
		}
		Map<String, List<Faction>> camps = Sides.standing(server);
		List<String> sides = new ArrayList<>(camps.keySet());
		for (int i = 0; i < sides.size(); i++) {
			for (int j = i + 1; j < sides.size(); j++) {
				String a = sides.get(i), b = sides.get(j);
				if (!s.wars.containsKey(pair(a, b)) && standing(server, s, a, b) <= BITTER && near(camps.get(a), camps.get(b)) != null) {
					begin(level, s, a, b, camps, today);
				}
			}
		}
		for (War w : List.copyOf(s.wars.values())) {
			run(level, s, w, camps, today);
		}
	}

	/** The nearest pair of camps of the two, if any are within {@link #SHARED}: {@code {ours, theirs}}. */
	static Faction @Nullable [] near(@Nullable List<Faction> ours, @Nullable List<Faction> theirs) {
		Faction[] best = null;
		double bestD = SHARED * SHARED;
		if (ours == null || theirs == null) {
			return null;
		}
		for (Faction f : ours) {
			for (Faction g : theirs) {
				double d = Raids.horizontal(f.seat(), g.seat());
				if (d < bestD) {
					bestD = d;
					best = new Faction[] {f, g};
				}
			}
		}
		return best;
	}

	private static void begin(ServerLevel level, Sides s, String x, String y, Map<String, List<Faction>> camps, long today) {
		MinecraftServer server = level.getServer();
		// (the stronger in coin and stores is the one that marches)
		Sides.Book bx = s.book(x), by = s.book(y);
		boolean xFirst = bx.coin + bx.stores * 4 >= by.coin + by.stores * 4;
		String a = xFirst ? x : y, b = xFirst ? y : x;
		War w = new War(a, b);
		w.started = today;
		List<Faction> theirs = camps.get(b);
		Faction[] pair = near(camps.get(a), theirs);
		RandomSource random = level.getRandom();
		w.goal = theirs.size() >= 2 ? GOAL_CAMP : random.nextBoolean() ? GOAL_DRIVE : GOAL_GROUND;
		w.camp = pair == null ? -1 : pair[1].id();
		s.wars.put(pair(a, b), w);
		s.setDirty();
		Faction goal = w.camp < 0 ? null : Factions.get(server, w.camp);
		Post.news(server, Component.translatable("news.jaymoskingdoms.sidewar.start." + w.goal, name(server, a), name(server, b),
			goal == null ? Component.empty() : Component.literal(goal.name())));
		JaymosKingdoms.LOGGER.info("[sides] {} goes to war with {} (goal {})", a, b, w.goal);
	}

	private static void run(ServerLevel level, Sides s, War w, Map<String, List<Faction>> camps, long today) {
		MinecraftServer server = level.getServer();
		List<Faction> ours = camps.get(w.a), theirs = camps.get(w.b);
		if (ours == null || theirs == null) {
			// (one of them has no camp left standing: it broke)
			end(level, s, w, "broke", ours == null ? 1 : 0, today);
			return;
		}
		RandomSource random = level.getRandom();
		w.heat -= COOLS;
		s.setDirty();
		int standing = standing(server, s, w.a, w.b);
		if (w.truce >= today) {
			if ((standing <= -80 || w.heat >= 60) && random.nextFloat() < 0.15F) {
				w.truce = -1L;
				w.heat = Math.min(100, w.heat + HEAT_BROKEN);
				shift(s, w.a, w.b, FORSWORN);
				Post.news(server, Component.translatable("news.jaymoskingdoms.sidewar.truce_broken", name(server, random.nextBoolean() ? w.a : w.b),
					name(server, w.a), name(server, w.b)));
			}
			return;
		}
		if (w.heat <= 0) {
			end(level, s, w, "burnt", -1, today);
			return;
		}
		if (w.heat < 20 && today - w.started >= 4 && w.winsA > 0 && w.winsB > 0 && random.nextFloat() < 0.3F) {
			end(level, s, w, "peace", -1, today);
			return;
		}
		if (w.heat < 35 && today - w.started >= 2 && today - w.truce > TRUCE_DAYS * 2 && random.nextFloat() < 0.25F) {
			w.truce = today + TRUCE_DAYS;
			Post.news(server, Component.translatable("news.jaymoskingdoms.sidewar.truce", name(server, w.a), name(server, w.b)));
			return;
		}
		if (random.nextInt(100) < Math.clamp(w.heat, 20, 90)) {
			fight(level, s, w, ours, theirs, today);
		}
	}

	/** The day's fight: the two nearest camps' bands meet in the field, as a camp feud's do; where no field can be had, it's settled unseen. */
	private static void fight(ServerLevel level, Sides s, War w, List<Faction> ours, List<Faction> theirs, long today) {
		MinecraftServer server = level.getServer();
		Faction[] pair = near(ours, theirs);
		if (pair == null) {
			// (they've no ground in common any more: it cools twice as fast)
			w.heat -= COOLS;
			return;
		}
		Faction from = pair[0], target = w.goal == GOAL_CAMP && w.camp >= 0 && theirs.stream().anyMatch(f -> f.id() == w.camp) ? Factions.get(server, w.camp) : pair[1];
		if (target == null) {
			target = pair[1];
		}
		w.lastFight = today;
		int ref = FieldMusters.pair(from.id(), target.id());
		if (FieldBattles.booked(server, FieldBattles.K_FEUD, ref)) {
			return;
		}
		int a = FieldMusters.fighters(server, from), d = FieldMusters.fighters(server, target);
		if (a >= FieldMusters.FEUD_LEAST && d >= FieldMusters.FEUD_LEAST
			&& FieldBattles.call(level, FieldBattles.K_FEUD, ref, from, target, FieldMusters.crowd(0, from, a), FieldMusters.crowd(1, target, d), false, null, 0.0F) != null) {
			// (its end comes back through fought)
			return;
		}
		RandomSource random = level.getRandom();
		double pa = Math.max(1, a) * (Sides.shortOf(server, w.a) ? 0.7 : 1.0) * (0.7 + random.nextDouble() * 0.6);
		double pd = Math.max(1, d) * (Sides.shortOf(server, w.b) ? 0.7 : 1.0) * (0.7 + random.nextDouble() * 0.6);
		fought(level, from, target, pa >= pd ? 0 : 1);
	}

	/** (From {@code FieldMusters.decided} and the unseen fights) camps {@code from} and {@code target} met in the field and host {@code winner} (0: {@code from}'s) won. */
	static void fought(ServerLevel level, Faction from, Faction target, int winner) {
		MinecraftServer server = level.getServer();
		String a = Rivals.of(server, from.id()), b = Rivals.of(server, target.id());
		if (a == null || b == null || a.equals(b)) {
			return;
		}
		Sides s = Sides.get(server);
		long today = Deeds.today(server);
		shift(s, a, b, FOUGHT);
		String won = winner == 0 ? a : b, lost = winner == 0 ? b : a;
		Sides.Book beaten = s.book(lost);
		beaten.beaten = Math.max(beaten.beaten, today + Sides.BEATEN_DAYS);
		beaten.stores = Math.max(0, beaten.stores - 10);
		s.setDirty();
		War w = s.wars.get(pair(a, b));
		if (w == null) {
			return;
		}
		w.heat = Math.min(100, w.heat + HEAT_FIGHT);
		w.lastFight = today;
		if (won.equals(w.a)) {
			w.winsA++;
		} else {
			w.winsB++;
		}
		Post.news(server, Component.translatable("news.jaymoskingdoms.sidewar.fight", name(server, won), name(server, lost)));
		settle(level, s, w, today);
	}

	/** A war whose one side has won enough, far enough ahead, is over: that side has its goal. */
	private static void settle(ServerLevel level, Sides s, War w, long today) {
		if (Math.max(w.winsA, w.winsB) >= WINS && Math.abs(w.winsA - w.winsB) >= LEAD) {
			end(level, s, w, "won", w.winsA > w.winsB ? 0 : 1, today);
		}
	}

	/** The war ends: {@code how} is {@code won}, {@code broke}, {@code peace} or {@code burnt}; {@code victor} 0 for the side that began it, 1 the other, -1 neither. */
	private static void end(ServerLevel level, Sides s, War w, String how, int victor, long today) {
		MinecraftServer server = level.getServer();
		s.wars.remove(pair(w.a, w.b));
		String won = victor == 0 ? w.a : w.b, lost = victor == 0 ? w.b : w.a;
		if (victor >= 0) {
			// (the loser's camp is sacked: half its coin to the victor, its stores spoiled, and it's a week mending)
			Sides.Book l = s.book(lost), v = s.book(won);
			int take = l.coin / 2;
			l.coin -= take;
			v.coin = Math.min(Sides.COIN_MOST, v.coin + take);
			l.stores = Math.max(0, l.stores - 30);
			l.beaten = today + 7L;
		}
		// (whatever ended it, they aren't at each other's throats the day after)
		int rest = how.equals("peace") ? -25 : how.equals("won") || how.equals("broke") ? -40 : -45;
		shift(s, w.a, w.b, rest - standing(server, s, w.a, w.b));
		s.setDirty();
		if (victor >= 0) {
			PeopleLedger.get(server).news(today, null, name(server, lost).getString(), "sacked", name(server, won).getString());
		}
		Faction goal = w.camp < 0 ? null : Factions.get(server, w.camp);
		Post.news(server, victor >= 0
			? Component.translatable("news.jaymoskingdoms.sidewar." + how + "." + (how.equals("won") ? w.goal : 0), name(server, won), name(server, lost),
				goal == null ? Component.empty() : Component.literal(goal.name()))
			: Component.translatable("news.jaymoskingdoms.sidewar." + how, name(server, w.a), name(server, w.b)));
		JaymosKingdoms.LOGGER.info("[sides] the war of {} and {} is over: {} ({})", w.a, w.b, how, victor);
	}

	// ---- the kingmaker (g4) ----------------------------------------------------------------------------------------------------

	/** {@code player} killed a captain of {@code side}: each war it's in falters, and the other side remembers who helped. */
	private static void kingmaker(ServerLevel level, String side, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		Sides s = Sides.get(server);
		long today = Deeds.today(server);
		for (War w : List.copyOf(s.wars.values())) {
			if (!w.a.equals(side) && !w.b.equals(side)) {
				continue;
			}
			String other = w.a.equals(side) ? w.b : w.a;
			w.heat = Math.min(100, w.heat + HEAT_CAPTAIN);
			if (other.equals(w.a)) {
				w.winsA++;
			} else {
				w.winsB++;
			}
			Sides.Book hurt = s.book(side);
			hurt.beaten = Math.max(hurt.beaten, today + 2L);
			s.setDirty();
			Sides.bitter(server, other, player, HELPED);
			UUID id = Recollections.life(player);
			PeopleLedger ledger = PeopleLedger.get(server);
			List<UUID> theirs = new ArrayList<>();
			ledger.each((who, p) -> {
				if (p.side().equals(other) && !p.dead() && p.ties().containsKey(id)) {
					theirs.add(who);
				}
			});
			for (UUID who : theirs) {
				ledger.change(who, id, t -> t.withMood(t.mood() + WARMS).withGrudge(Math.max(0, t.grudge() - EASES)));
			}
			Post.report(player.getUUID(), Component.translatable("news.jaymoskingdoms.sidewar.kingmaker", name(server, other), name(server, side)));
			settle(level, s, w, today);
		}
	}

	// ---- met on the road (g3) --------------------------------------------------------------------------------------------------

	/**
	 * (From {@link Sides}' scan) {@code player} near the ground between two warring sides' camps: once a day a few of the
	 * side that began it lie in wait there, and if the other's camp is up and about, a war band walks on it.
	 */
	static void near(ServerLevel level, Sides s, ServerPlayer player, long today) {
		if (s.wars.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (War w : s.wars.values()) {
			if (w.band == today || w.truce >= today || w.heat < HEAT_START) {
				continue;
			}
			Faction[] pair = near(Rivals.camps(server, w.a), Rivals.camps(server, w.b));
			if (pair == null) {
				continue;
			}
			BlockPos a = pair[0].seat(), b = pair[1].seat();
			BlockPos mid = new BlockPos((a.getX() + b.getX()) / 2, player.getBlockY(), (a.getZ() + b.getZ()) / 2);
			double d = Raids.horizontal(mid, player.blockPosition());
			if (d < 48.0 * 48.0 || d > 160.0 * 160.0 || !level.isLoaded(mid)) {
				continue;
			}
			w.band = today;
			s.setDirty();
			for (int i = 0; i < AMBUSH; i++) {
				PathfinderMob mob = Sides.fighter(level, w.a, pair[0], mid, mid, 8);
				if (mob != null) {
					mob.addTag(AMBUSH_TAG);
				}
			}
			if (level.isPositionEntityTicking(b) && !Raids.raiding(pair[0].id())) {
				Raids.start(level, pair[0], pair[1]);
			}
			return;
		}
	}
}
