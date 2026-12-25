package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * The people ledger (Andy's "Foes for every NPC" picks l1 to l6, 2026-12-23, after Perpetuity's journal of people, MIT: the
 * idea only, our own code). One short row for each of the world's people a player has really dealt with, so that someone
 * can be talked about, remembered or (later) come for you while they're far off and unloaded.
 * <ul>
 * <li><b>Only once it matters</b> (l1): nobody has a row until a player first has real dealings with them: learns their
 * name ({@link JournalLog#person}), trades, strikes or downs them, robs them, questions them, fights against or beside
 * them, or does something they see (everything they remember first-hand, {@link Recollections#remember}). Until then
 * they're an ordinary villager with only what MCA and {@link Recollections} keep on them.</li>
 * <li><b>One short row</b> (l2): who they are, their side, their home, whether they're a rival, a captain, in a truce, or
 * dead, and for each player (each life, or the mask they knew them by, {@link Recollections#key}) how they bear toward
 * them, a few counts and the last few dealings. What they remember in full stays on them as now.</li>
 * <li><b>At most {@link #MOST}</b> (l3): when it's fuller, those who've done the least with anyone go first; a rival, a
 * captain, one in a truce and the kin of a player's killer never do.</li>
 * <li><b>Off-screen life</b> (l4): once a day, only the rivals, captains and those in a truce are moved on ({@link #daily});
 * everyone else changes only while loaded. The same pass clears out the long dead.</li>
 * <li><b>Every humanoid NPC</b> (l5): everyone {@link Recollections#rememberer} counts (villagers of every kind, the realms'
 * folk, outlaws, camp folk, the Hollow, the sect), and a captain among them is marked as one.</li>
 * </ul>
 * Saved in the world's data folder only when it changes (a {@link SavedData}), not with every save.
 */
public final class PeopleLedger extends SavedData {
	// ---- tuning ----
	/** The most people kept (l3), and how many more go at once when it's over (so it isn't sorted for every newcomer). */
	public static final int MOST = 10_000, CLEAR = MOST / 100;
	/** The most players one person keeps a tie to (the longest unseen go first), and the dealings kept on each. */
	static final int TIES = 8, DEALINGS = 6;
	/** Days a dead person's row is kept (for word of the death, the burial and the People page) before it's cleared. */
	static final long DEAD_KEPT = 30L;
	/** How often (ticks) the day is looked at for the daily pass. */
	static final int DAY_CHECK = 200;
	/** How they bear toward you (all they remember, summed: {@link Recollections#leaning}), to be called fond or wary. */
	static final int FOND = Recollections.WARM, WARY = Recollections.COLD;
	/** What each count weighs toward being kept (Perpetuity's own weights for wins and hurts). */
	static final int WIN_WEIGHT = 4, HURT_WEIGHT = 3, ESCAPE_WEIGHT = 4, FIGHT_WEIGHT = 2;

	/** A person's marks. */
	public static final int RIVAL = 1, CAPTAIN = 2, TRUCE = 4, KIN_OF_KILLER = 8, DEAD = 16, KILLER = 32, FOE = 64;
	/** Marks that keep a row however full the ledger is (one who killed a player, and their family), and that move it on each day. */
	static final int KEPT = RIVAL | CAPTAIN | TRUCE | KIN_OF_KILLER | KILLER, OFF_SCREEN = RIVAL | CAPTAIN | TRUCE;

	/** One dealing: what (a {@link Recollections.Kind} key, or {@link #NAMED}, {@link #FOUGHT}, {@link #BESIDE}) and the day. */
	public record Dealing(String kind, long day) {
	}

	/** Dealings that aren't a memory of theirs: you learned their name, they fought you, you fought side by side. */
	static final String NAMED = "named", FOUGHT = "fought", BESIDE = "fought_beside";
	/** Your blow on them (their memory of being struck). */
	static final String STRUCK = "struck";
	/** They killed you. */
	static final String KILLED_YOU = "killed_you";
	/** They beat you in a bout (their memory of beating you: "you beat them", from where they stand). */
	static final String BEAT_BY = "lost_to_you";
	/** How many of the last dealings the People page shows. */
	static final int SHOWN = 4;

	/**
	 * A person's tie to one player: how they bear toward them (summed memories, as last seen), the grudge they hold, how
	 * many fights, how often the player hurt them, how many times they beat the player, how many times they got away, the
	 * days first and last dealt with, where that last was, and the last few dealings (the latest last).
	 */
	public record Tie(int mood, int grudge, int fights, int hurts, int wins, int escapes, long met, long last, BlockPos where,
		String dim, List<Dealing> dealings, int step, int beaten, int returns, int marks, String nick, long truce) {
		static Tie fresh(long day, BlockPos where, String dim) {
			return new Tie(0, 0, 0, 0, 0, 0, day, day, where.immutable(), dim, List.of(), 0, 0, 0, 0, "", 0L);
		}

		/** How much this tie is worth keeping. */
		int merit() {
			return Math.abs(mood) + Math.abs(grudge) + fights * FIGHT_WEIGHT + hurts * HURT_WEIGHT + wins * WIN_WEIGHT + escapes * ESCAPE_WEIGHT;
		}

		Tie dealt(String kind, long day, BlockPos at, String in) {
			List<Dealing> list = new ArrayList<>(dealings);
			Dealing latest = list.isEmpty() ? null : list.getLast();
			if (latest == null || !latest.kind().equals(kind) || latest.day() != day) {
				list.add(new Dealing(kind, day));
			}
			while (list.size() > DEALINGS) {
				list.removeFirst();
			}
			return new Tie(mood, grudge, fights, hurts, wins, escapes, met, day, at.immutable(), in, List.copyOf(list), step, beaten, returns, marks, nick, truce);
		}

		boolean dealtToday(String kind, long day) {
			for (Dealing d : dealings) {
				if (d.day() == day && d.kind().equals(kind)) {
					return true;
				}
			}
			return false;
		}

		public Tie withMood(int m) {
			return new Tie(m, grudge, fights, hurts, wins, escapes, met, last, where, dim, dealings, step, beaten, returns, marks, nick, truce);
		}

		public Tie withCounts(int g, int f, int h, int w, int e) {
			return new Tie(mood, g, f, h, w, e, met, last, where, dim, dealings, step, beaten, returns, marks, nick, truce);
		}

		/** The foe's side of it (Foes): how far their hate has gone, beaten at it, back stronger, what's passed, what they're called. */
		public Tie withFoe(int st, int bt, int rt, int mk, String nk) {
			return new Tie(mood, grudge, fights, hurts, wins, escapes, met, last, where, dim, dealings, st, bt, rt, mk, nk, truce);
		}

		public Tie withGrudge(int g) {
			return withCounts(g, fights, hurts, wins, escapes);
		}

		/** In a truce until day {@code until} (0: none); the mark that goes with it is {@link Foes#TRUCE}. */
		public Tie withTruce(long until) {
			Tie t = new Tie(mood, grudge, fights, hurts, wins, escapes, met, last, where, dim, dealings, step, beaten, returns, marks, nick, until);
			return until > 0L ? t.marked(Foes.TRUCE) : t.unmarked(Foes.TRUCE);
		}

		public Tie unmarked(int mark) {
			return withFoe(step, beaten, returns, marks & ~mark, nick);
		}

		public Tie marked(int mark) {
			return withFoe(step, beaten, returns, marks | mark, nick);
		}

		public boolean has(int mark) {
			return (marks & mark) != 0;
		}
	}

	/**
	 * One person: their name, their side (a realm's or camp's {@code f:<id>}, a captain's ladder, or empty), their home (a
	 * settlement's seat, else where they were first dealt with) and its world, their marks, the day last dealt with by
	 * anyone, the day they died (-1: alive), and their ties to players.
	 */
	public record Person(String name, String side, BlockPos home, String dim, int flags, long seen, long died, Map<UUID, Tie> ties, String temper,
		List<String> habits) {
		public boolean is(int flag) {
			return (flags & flag) != 0;
		}

		public boolean dead() {
			return died >= 0L;
		}

		public Person withHabits(List<String> h) {
			return new Person(name, side, home, dim, flags, seen, died, ties, temper, List.copyOf(h));
		}

		public Person withSide(String s) {
			return new Person(name, s, home, dim, flags, seen, died, ties, temper, habits);
		}

		public Person flagged(int set, int clear) {
			return new Person(name, side, home, dim, (flags | set) & ~clear, seen, died, ties, temper, habits);
		}

		public Person withTie(UUID player, Tie tie) {
			Map<UUID, Tie> next = new HashMap<>(ties);
			next.put(player, tie);
			while (next.size() > TIES) {
				UUID oldest = next.entrySet().stream().filter(e -> !e.getKey().equals(player))
					.min(Comparator.comparingLong(e -> e.getValue().last())).map(Map.Entry::getKey).orElse(null);
				if (oldest == null) {
					break;
				}
				next.remove(oldest);
			}
			return new Person(name, side, home, dim, flags, Math.max(seen, tie.last()), died, Map.copyOf(next), temper, habits);
		}

		/** How much this person is worth keeping (l3): never dropped while kept by a mark. */
		long merit() {
			if ((flags & KEPT) != 0) {
				return Long.MAX_VALUE;
			}
			long m = 0;
			for (Tie t : ties.values()) {
				m += t.merit();
			}
			return m;
		}
	}

	/**
	 * Saved as plain NBT, written by hand: a full ledger is hundreds of thousands of values, and going through record
	 * codecs for each made a save take several times longer.
	 */
	private static final Codec<PeopleLedger> CODEC = CompoundTag.CODEC.xmap(PeopleLedger::fromNbt, PeopleLedger::toNbt);

	static final SavedDataType<PeopleLedger> TYPE = new SavedDataType<>(JaymosKingdoms.id("people_ledger"), PeopleLedger::new, CODEC, DataFixTypes.LEVEL);

	/**
	 * What's done each day with the people who live off-screen (l4): each is called with the server, the day, a person's id
	 * and row, and returns nothing; it changes the row through {@link #put}. Filled by the features that give them a life.
	 */
	static final List<OffScreen> ON_DAY = new ArrayList<>();

	/** One day's work for one person who lives off-screen. */
	@FunctionalInterface
	interface OffScreen {
		void day(MinecraftServer server, PeopleLedger ledger, long day, UUID id, Person person);
	}

	private final LinkedHashMap<UUID, Person> people;
	/** Those the daily pass looks at (the dead, and those who live off-screen), so it never walks the whole ledger. */
	private final HashSet<UUID> watched = new HashSet<>();
	private long day;
	/** Word of deaths on its way to the family ({@link Words}), and the burials to come ({@link Funerals}). */
	private final List<Words.Word> words = new ArrayList<>();
	private final List<Funerals.Burial> burials = new ArrayList<>();

	/** What's happened to people lately, the oldest first, for the sheet a town's board has for one who's been away ({@link Missed}). */
	private final List<News> news = new ArrayList<>();
	/** The most of it kept. */
	static final int NEWS_KEPT = 200;

	/**
	 * One thing that happened: the day, to whom (their id, or null for a side's news), their name (or a side's), what
	 * ({@code died}, {@code rose}, {@code rival}, {@code deserted}, {@code buried}, {@code sacked}, {@code truce_broken}), and who else.
	 */
	record News(long day, @Nullable UUID who, String name, String kind, String other) {
	}

	List<News> news() {
		return news;
	}

	/** Something happened on {@code day} to {@code who} ({@code name}): kept for the sheets. */
	void news(long day, @Nullable UUID who, String name, String kind, String other) {
		news.add(new News(day, who, name, kind, other));
		while (news.size() > NEWS_KEPT) {
			news.removeFirst();
		}
		setDirty();
	}

	/** The word still on its way (change it, then {@link #setDirty}). */
	List<Words.Word> words() {
		return words;
	}

	/** The burials still to come (change it, then {@link #setDirty}). */
	List<Funerals.Burial> burials() {
		return burials;
	}

	PeopleLedger() {
		this(Map.of(), -1L);
	}

	private PeopleLedger(Map<UUID, Person> people, long day) {
		this.people = new LinkedHashMap<>(people);
		this.day = day;
		this.people.forEach(this::watch);
	}

	/** A ledger of its own, not the world's: for the game tests. */
	static PeopleLedger blank() {
		return new PeopleLedger();
	}

	static PeopleLedger get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PeopleLedger::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			if (blocked || damage <= 0.0F || !(entity.level() instanceof ServerLevel)) {
				return;
			}
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity npc && Recollections.rememberer(npc)) {
				// they fought you (your own blows on them are their memory of being struck)
				dealt(npc, player, FOUGHT);
			} else if (source.getEntity() instanceof LivingEntity npc && Recollections.rememberer(npc) && !(entity instanceof ServerPlayer)
				&& !Recollections.rememberer(entity)) {
				// they struck a foe you were fighting (one you'd just hurt, or one after you)
				ServerPlayer player = besideOf(entity);
				if (player != null) {
					dealt(npc, player, BESIDE);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			if (Recollections.rememberer(entity)) {
				died(level.getServer(), entity.getUUID());
			} else if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity killer && Recollections.rememberer(killer)) {
				killed(killer, player);
			}
		});
	}

	/** The player whose foe {@code foe} is, so a blow on it is a blow beside them: the one who just hurt it, or the one it's after. */
	private static @Nullable ServerPlayer besideOf(LivingEntity foe) {
		if (foe.getLastHurtByMob() instanceof ServerPlayer p && foe.tickCount - foe.getLastHurtByMobTimestamp() < BESIDE_TICKS) {
			return p;
		}
		return foe instanceof Mob mob && mob.getTarget() instanceof ServerPlayer p ? p : null;
	}

	/** How recently (ticks) a player must have hurt a foe for an NPC's blow on it to be fighting beside them. */
	static final int BESIDE_TICKS = 200;

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % DAY_CHECK != 0) {
			return;
		}
		long today = Deeds.today(server);
		PeopleLedger ledger = get(server);
		if (ledger.day != today) {
			ledger.daily(server, today);
		}
	}

	// ---- reading ----

	public @Nullable Person person(UUID id) {
		return people.get(id);
	}

	public int size() {
		return people.size();
	}

	/** {@code who}'s tie to {@code player} (under the id they know them by), or null. */
	static @Nullable Tie tie(LivingEntity who, ServerPlayer player) {
		MinecraftServer server = who.level().getServer();
		if (server == null) {
			return null;
		}
		Person p = get(server).people.get(who.getUUID());
		return p == null ? null : p.ties().get(Recollections.key(player, who));
	}

	// ---- writing ----

	/** Puts {@code person} under {@code id}, and clears out the least memorable if that made it too full. */
	public void put(UUID id, Person person) {
		people.put(id, person);
		watch(id, person);
		if (people.size() > MOST) {
			trim();
		}
		setDirty();
	}

	public void remove(UUID id) {
		if (people.remove(id) != null) {
			watched.remove(id);
			setDirty();
		}
	}

	/** Whether anyone in {@code p} still holds a grudge (the daily pass lets it go, by temperament: Foes). */
	static boolean held(Person p) {
		for (Tie t : p.ties().values()) {
			if (t.grudge() > 0) {
				return true;
			}
		}
		return false;
	}

	private void watch(UUID id, Person p) {
		if (p.dead() || (p.flags() & (OFF_SCREEN | FOE)) != 0 || held(p)) {
			watched.add(id);
		} else {
			watched.remove(id);
		}
	}

	/** Drops the least memorable down to {@link #MOST} less {@link #CLEAR}; those kept by a mark always stay. */
	private void trim() {
		List<Map.Entry<UUID, Person>> order = new ArrayList<>(people.entrySet());
		order.sort(Comparator.comparingLong(e -> e.getValue().merit()));
		int drop = people.size() - (MOST - CLEAR);
		for (Map.Entry<UUID, Person> e : order) {
			if (drop <= 0 || e.getValue().merit() == Long.MAX_VALUE) {
				break;
			}
			people.remove(e.getKey());
			watched.remove(e.getKey());
			drop--;
		}
	}

	/**
	 * {@code player} has had real dealings ({@code kind}) with {@code who}: they get a row if they had none, and their tie
	 * to the player is brought up to date (where, when, how they bear toward them now).
	 */
	static void dealt(LivingEntity who, ServerPlayer player, String kind) {
		if (!Recollections.rememberer(who) || !(who.level() instanceof ServerLevel level) || who == player) {
			return;
		}
		MinecraftServer server = level.getServer();
		PeopleLedger ledger = get(server);
		long today = Deeds.today(server);
		UUID id = who.getUUID();
		Person had = ledger.people.get(id);
		Person p = had != null ? refreshed(had, who, level) : fresh(who, level, today);
		if (had == null && kinOfKiller(ledger, who)) {
			p = p.flagged(KIN_OF_KILLER, 0);
		}
		UUID key = Recollections.key(player, who);
		String dim = level.dimension().identifier().toString();
		Tie was = p.ties().get(key);
		Tie tie = was == null ? Tie.fresh(today, player.blockPosition(), dim) : was;
		boolean again = tie.dealtToday(kind, today);
		// (a fight, either way, and a hurt done them, count once a day however many blows)
		boolean fight = kind.equals(FOUGHT) || kind.equals(STRUCK);
		if (fight && !tie.dealtToday(FOUGHT, today) && !tie.dealtToday(STRUCK, today)) {
			tie = tie.withCounts(tie.grudge(), tie.fights() + 1, tie.hurts(), tie.wins(), tie.escapes());
		}
		if (kind.equals(STRUCK) && !tie.dealtToday(STRUCK, today)) {
			tie = tie.withCounts(tie.grudge(), tie.fights(), tie.hurts() + 1, tie.wins(), tie.escapes());
		}
		if (kind.equals(BEAT_BY) && !tie.dealtToday(BEAT_BY, today)) {
			tie = tie.withCounts(tie.grudge(), tie.fights(), tie.hurts(), tie.wins() + 1, tie.escapes());
		}
		tie = tie.dealt(kind, today, player.blockPosition(), dim).withMood(Recollections.leaning(who, player));
		tie = Foes.judge(who, player, kind, tie, again);
		ledger.put(id, foeMarked(p.withTie(key, tie)));
	}

	private static Person fresh(LivingEntity who, ServerLevel level, long today) {
		BlockPos home = who.blockPosition();
		String side = side(who, level);
		if (who instanceof Mob mob) {
			Faction f = Approaches.home(level, mob);
			if (f != null && f.seat() != null) {
				home = f.seat();
			}
		}
		int flags = Captains.is(who) ? CAPTAIN : 0;
		Temperaments.Temperament t = Temperaments.of(who);
		return new Person(CharacterNames.nameOf(who).getString(), side, home.immutable(), level.dimension().identifier().toString(), flags, today, -1L, Map.of(),
			t == null ? "" : t.name(), List.of());
	}

	/** {@code had}, with their name and side as they are now (a rename, a captain made). */
	private static Person refreshed(Person had, LivingEntity who, ServerLevel level) {
		String name = CharacterNames.nameOf(who).getString();
		int flags = Captains.is(who) ? had.flags() | CAPTAIN : had.flags();
		String side = had.side().isEmpty() ? side(who, level) : had.side();
		if (name.equals(had.name()) && flags == had.flags() && side.equals(had.side())) {
			return had;
		}
		return new Person(name.isBlank() ? had.name() : name, side, had.home(), had.dim(), flags, had.seen(), had.died(), had.ties(), had.temper(), had.habits());
	}

	/** {@code who}'s side: a captain's ladder or his camp's, else the realm or camp they belong to, else none. */
	private static String side(LivingEntity who, ServerLevel level) {
		String ladder = Rivals.of(who);
		if (ladder != null) {
			return ladder;
		}
		if (who instanceof Mob mob) {
			Faction f = Approaches.home(level, mob);
			if (f != null) {
				return "f:" + f.id();
			}
		}
		return "";
	}

	/** {@code killer} killed {@code player}: kept for good, and so is their family (those with rows now, and any who get one). */
	static void killed(LivingEntity killer, ServerPlayer player) {
		dealt(killer, player, KILLED_YOU);
		PeopleLedger ledger = get(player.level().getServer());
		Person k = ledger.people.get(killer.getUUID());
		if (k != null) {
			ledger.put(killer.getUUID(), k.flagged(KILLER, 0));
		}
		for (String[] kin : McaCompat.family(killer)) {
			UUID id = UUID.fromString(kin[0]);
			Person p = ledger.people.get(id);
			if (p != null && !p.is(KIN_OF_KILLER)) {
				ledger.put(id, p.flagged(KIN_OF_KILLER, 0));
			}
		}
	}

	/** Whether one of {@code who}'s family killed a player (so a new row for them is kept for good). */
	private static boolean kinOfKiller(PeopleLedger ledger, LivingEntity who) {
		for (String[] kin : McaCompat.family(who)) {
			Person p = ledger.people.get(UUID.fromString(kin[0]));
			if (p != null && p.is(KILLER)) {
				return true;
			}
		}
		return false;
	}

	/** {@code p}, marked a foe while any of its ties has gone past a grudge (Foes), and not once none has. */
	static Person foeMarked(Person p) {
		boolean foe = false, truce = false;
		for (Tie t : p.ties().values()) {
			foe |= t.step() > 0;
			truce |= t.truce() > 0L;
		}
		int set = (foe ? FOE : 0) | (truce ? TRUCE : 0);
		return (p.flags() & (FOE | TRUCE)) == set ? p : p.flagged(set, (FOE | TRUCE) & ~set);
	}

	/**
	 * Changes {@code id}'s tie to {@code key} (a player life, or a mask) by {@code how}, loaded or not; nothing if there's no
	 * such tie. True if there was.
	 */
	boolean change(UUID id, UUID key, java.util.function.UnaryOperator<Tie> how) {
		Person p = people.get(id);
		Tie t = p == null ? null : p.ties().get(key);
		if (t == null) {
			return false;
		}
		put(id, foeMarked(p.withTie(key, how.apply(t))));
		return true;
	}

	/** {@code who}'s tie to {@code player} (as {@link #change}), made if they had none, as a dealing of {@code kind}. */
	static void change(LivingEntity who, ServerPlayer player, String kind, java.util.function.UnaryOperator<Tie> how) {
		if (!Recollections.rememberer(who) || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		dealt(who, player, kind);
		get(level.getServer()).change(who.getUUID(), Recollections.key(player, who), how);
	}

	/** {@code id} died: the row is kept a while, marked dead. */
	static void died(MinecraftServer server, UUID id) {
		PeopleLedger ledger = get(server);
		Person p = ledger.people.get(id);
		if (p != null && !p.dead()) {
			ledger.put(id, new Person(p.name(), p.side(), p.home(), p.dim(), p.flags() | DEAD, p.seen(), Deeds.today(server), p.ties(), p.temper(), p.habits()));
			ledger.news(Deeds.today(server), id, p.name(), "died", "");
		}
	}

	// ---- the daily pass (l4) ----

	/** The day's pass: the long dead are cleared out, and those who live off-screen are moved on. */
	void daily(@Nullable MinecraftServer server, long today) {
		day = today;
		List<UUID> gone = new ArrayList<>();
		List<Map.Entry<UUID, Person>> offScreen = new ArrayList<>();
		List<UUID> holding = new ArrayList<>();
		for (UUID id : watched) {
			Person p = people.get(id);
			if (p == null) {
				continue;
			}
			Map.Entry<UUID, Person> e = Map.entry(id, p);
			if (p.dead() && today - p.died() > DEAD_KEPT && (p.flags() & KEPT) == 0) {
				gone.add(e.getKey());
			} else if (!p.dead() && (p.flags() & OFF_SCREEN) != 0) {
				offScreen.add(e);
			}
			if (!p.dead() && held(p)) {
				holding.add(id);
			}
		}
		for (UUID id : gone) {
			people.remove(id);
			watched.remove(id);
		}
		// (grudges below the breaking point let go a little each day, by temperament: Foes, pick a2)
		for (UUID id : holding) {
			Person p = people.get(id);
			if (p != null) {
				Person after = Foes.letGo(p, today);
				if (after != p) {
					people.put(id, foeMarked(after));
					watch(id, people.get(id));
				}
			}
		}
		if (server != null) {
			for (Map.Entry<UUID, Person> e : offScreen) {
				for (OffScreen job : ON_DAY) {
					Person now = people.get(e.getKey());
					if (now != null) {
						job.day(server, this, today, e.getKey(), now);
					}
				}
			}
		}
		setDirty();
	}

	// ---- the People page (a9) ----

	/**
	 * What {@code player}'s People page says of {@code id} from the ledger (how they bear toward you, where and when you last
	 * dealt with them, whether they're dead, the fights, the last few dealings), or nothing if they have no row or no tie to
	 * this life of the player's.
	 */
	static List<Component> page(ServerPlayer player, UUID id) {
		MinecraftServer server = player.level().getServer();
		Person p = get(server).people.get(id);
		Tie t = p == null ? null : p.ties().get(Recollections.life(player));
		if (t == null) {
			return List.of();
		}
		List<Component> lines = new ArrayList<>();
		if (p.dead()) {
			lines.add(Component.translatable("journal.jaymoskingdoms.people.dead", p.died()));
		} else {
			// (Andy's pick a9: fond, wary, resentful, vengeful, murderous; how far a foe's hate has gone comes first)
			String mood = t.step() >= Foes.MURDEROUS ? "murderous" : t.step() == Foes.VENGEFUL ? "vengeful"
				: t.step() == Foes.RESENTFUL || t.mood() <= Recollections.REFUSE ? "resentful" : t.mood() >= FOND ? "fond" : t.mood() <= WARY ? "wary" : "easy";
			lines.add(Component.translatable("journal.jaymoskingdoms.people.mood." + mood));
		}
		Faction town = null;
		Identifier dim = t.dim().isEmpty() ? null : Identifier.tryParse(t.dim());
		ServerLevel level = dim == null ? server.overworld() : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
		if (level != null) {
			town = Factions.at(server, level, t.where());
		}
		lines.add(town != null ? Component.translatable("journal.jaymoskingdoms.people.seen.town", town.name(), t.last())
			: Component.translatable("journal.jaymoskingdoms.people.seen.near", t.where().getX(), t.where().getZ(), t.last()));
		lines.addAll(Foes.page(p, t));
		lines.addAll(FoeHabits.page(player, id, p));
		if (t.fights() > 0 || t.hurts() > 0 || t.wins() > 0) {
			lines.add(Component.translatable("journal.jaymoskingdoms.people.counts", t.fights(), t.hurts(), t.wins()));
		}
		List<Dealing> dealt = t.dealings();
		for (int i = dealt.size() - 1; i >= Math.max(0, dealt.size() - SHOWN); i--) {
			Dealing d = dealt.get(i);
			lines.add(Component.translatable("journal.jaymoskingdoms.people.line", d.day(),
				Component.translatable("journal.jaymoskingdoms.people.did." + d.kind())));
		}
		return lines;
	}

	// ---- saving ----

	private CompoundTag toNbt() {
		CompoundTag out = new CompoundTag();
		out.putLong("day", day);
		CompoundTag all = new CompoundTag();
		people.forEach((id, p) -> {
			CompoundTag t = new CompoundTag();
			t.putString("name", p.name());
			if (!p.side().isEmpty()) {
				t.putString("side", p.side());
			}
			t.putLong("home", p.home().asLong());
			t.putString("dim", p.dim());
			if (p.flags() != 0) {
				t.putInt("flags", p.flags());
			}
			t.putLong("seen", p.seen());
			if (p.dead()) {
				t.putLong("died", p.died());
			}
			CompoundTag ties = new CompoundTag();
			p.ties().forEach((who, tie) -> {
				CompoundTag c = new CompoundTag();
				c.putIntArray("n", new int[] {tie.mood(), tie.grudge(), tie.fights(), tie.hurts(), tie.wins(), tie.escapes(), tie.step(), tie.beaten(),
					tie.returns(), tie.marks()});
				if (!tie.nick().isEmpty()) {
					c.putString("nick", tie.nick());
				}
				c.putLongArray("t", new long[] {tie.met(), tie.last(), tie.where().asLong(), tie.truce()});
				c.putString("dim", tie.dim());
				ListTag kinds = new ListTag();
				long[] days = new long[tie.dealings().size()];
				for (int i = 0; i < days.length; i++) {
					Dealing d = tie.dealings().get(i);
					kinds.add(StringTag.valueOf(d.kind()));
					days[i] = d.day();
				}
				c.put("k", kinds);
				c.putLongArray("d", days);
				ties.put(who.toString(), c);
			});
			t.put("ties", ties);
			if (!p.temper().isEmpty()) {
				t.putString("temper", p.temper());
			}
			if (!p.habits().isEmpty()) {
				ListTag hs = new ListTag();
				p.habits().forEach(h -> hs.add(StringTag.valueOf(h)));
				t.put("habits", hs);
			}
			all.put(id.toString(), t);
		});
		out.put("people", all);
		if (!words.isEmpty()) {
			ListTag ws = new ListTag();
			words.forEach(w -> ws.add(w.toNbt()));
			out.put("words", ws);
		}
		if (!burials.isEmpty()) {
			ListTag bs = new ListTag();
			burials.forEach(b -> bs.add(b.toNbt()));
			out.put("burials", bs);
		}
		if (!news.isEmpty()) {
			ListTag ns = new ListTag();
			for (News n : news) {
				CompoundTag t = new CompoundTag();
				t.putLong("day", n.day());
				if (n.who() != null) {
					t.putString("who", n.who().toString());
				}
				t.putString("name", n.name());
				t.putString("kind", n.kind());
				if (!n.other().isEmpty()) {
					t.putString("other", n.other());
				}
				ns.add(t);
			}
			out.put("news", ns);
		}
		return out;
	}

	private static PeopleLedger fromNbt(CompoundTag in) {
		Map<UUID, Person> people = new LinkedHashMap<>();
		CompoundTag all = in.getCompoundOrEmpty("people");
		for (String key : all.keySet()) {
			UUID id = uuid(key);
			if (id == null) {
				continue;
			}
			CompoundTag t = all.getCompoundOrEmpty(key);
			Map<UUID, Tie> ties = new HashMap<>();
			CompoundTag tt = t.getCompoundOrEmpty("ties");
			for (String whoKey : tt.keySet()) {
				UUID who = uuid(whoKey);
				if (who == null) {
					continue;
				}
				CompoundTag c = tt.getCompoundOrEmpty(whoKey);
				int[] n = Arrays.copyOf(c.getIntArray("n").orElse(new int[0]), 10);
				long[] w = Arrays.copyOf(c.getLongArray("t").orElse(new long[0]), 4);
				ListTag kinds = c.getListOrEmpty("k");
				long[] days = c.getLongArray("d").orElse(new long[0]);
				List<Dealing> dealt = new ArrayList<>();
				for (int i = 0; i < Math.min(kinds.size(), days.length); i++) {
					dealt.add(new Dealing(kinds.getStringOr(i, ""), days[i]));
				}
				ties.put(who, new Tie(n[0], n[1], n[2], n[3], n[4], n[5], w[0], w[1], BlockPos.of(w[2]), c.getStringOr("dim", ""), List.copyOf(dealt),
					n[6], n[7], n[8], n[9], c.getStringOr("nick", ""), w[3]));
			}
			List<String> habits = new ArrayList<>();
			ListTag hs = t.getListOrEmpty("habits");
			for (int i = 0; i < hs.size(); i++) {
				habits.add(hs.getStringOr(i, ""));
			}
			people.put(id, new Person(t.getStringOr("name", ""), t.getStringOr("side", ""), BlockPos.of(t.getLongOr("home", 0L)),
				t.getStringOr("dim", ""), t.getIntOr("flags", 0), t.getLongOr("seen", 0L), t.getLongOr("died", -1L), Map.copyOf(ties),
				t.getStringOr("temper", ""), List.copyOf(habits)));
		}
		PeopleLedger ledger = new PeopleLedger(people, in.getLongOr("day", -1L));
		ListTag ws = in.getListOrEmpty("words");
		for (int i = 0; i < ws.size(); i++) {
			Words.Word w = Words.Word.fromNbt(ws.getCompoundOrEmpty(i));
			if (w != null) {
				ledger.words.add(w);
			}
		}
		ListTag bs = in.getListOrEmpty("burials");
		for (int i = 0; i < bs.size(); i++) {
			Funerals.Burial b = Funerals.Burial.fromNbt(bs.getCompoundOrEmpty(i));
			if (b != null) {
				ledger.burials.add(b);
			}
		}
		ListTag ns = in.getListOrEmpty("news");
		for (int i = 0; i < ns.size(); i++) {
			CompoundTag t = ns.getCompoundOrEmpty(i);
			ledger.news.add(new News(t.getLongOr("day", 0L), uuid(t.getStringOr("who", "")), t.getStringOr("name", ""), t.getStringOr("kind", ""),
				t.getStringOr("other", "")));
		}
		return ledger;
	}

	private static @Nullable UUID uuid(String s) {
		try {
			return UUID.fromString(s);
		} catch (IllegalArgumentException bad) {
			return null;
		}
	}

	/** Every row, for the game tests' timing. */
	void each(BiConsumer<UUID, Person> each) {
		people.forEach(each);
	}

	/** The ledger as it would be saved, for the game tests' timing. */
	static Codec<PeopleLedger> codec() {
		return CODEC;
	}
}
