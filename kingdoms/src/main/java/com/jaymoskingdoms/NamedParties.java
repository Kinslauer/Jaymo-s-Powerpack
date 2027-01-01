package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.skills.Classes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Named parties on the road (Andy's A-Life picks n1-n3, 2026-12-18, after STALKER's named stalkers who live, travel and
 * die whether you meet them or not).
 * <ul>
 * <li><b>Who</b> (n1): adventurers, sellswords and Valor folk, each party with a name of its own ("the Grey Lanterns"),
 * a leader, three to five hands with names, faces and a goal (glory, coin, a war, or just the road). They travel the
 * {@link Board} as a {@link Bands band} of kind {@code named}, going from town to tavern to ruin across the whole land,
 * so you can meet the same people in different towns. Their names are kept from the start; their faces once first
 * seen (their saved selves). One killed on the road is found where it happened ({@link Aftermaths}) under their own
 * name, and is word of their own; a party that wins makes a name, in a war above all, and the towns hear of it
 * ({@link RoadWord}).</li>
 * <li><b>How many</b> (n2): {@link #LEAST} a world, and more as the world's tier rises (the highest tier any player has
 * played at, or the world's floor), up to {@link #MOST}. A party wiped out is replaced after {@link #REPLACE}.</li>
 * <li><b>Meeting them</b> (n3): hail any of them: who they are and what they're after; their spoils to trade (they buy
 * food); walking with them a while (they wait for you on the road, fight off whatever sets on you, and you're better
 * friends for each place you reach together); or hire one of them with a coin, as a {@link Drifters drifter} is hired
 * (not the leader). Rivals: a party with a rival streak may turn on you when you cross its path, and any party turns on
 * whoever strikes one of its own, and remembers it.</li>
 * </ul>
 * Cost: one look over the parties every {@link #EVERY} ticks; the ones in the world looked at every {@link #LIVE_EVERY}.
 */
public final class NamedParties {
	/** Parties a world: the least, and the most. One more for each tier and a half. */
	static final int LEAST = 6, MOST = 12;
	static final double PER_TIER = 1.5;
	/** A wiped party is replaced after this long (ticks: three days). */
	static final long REPLACE = 24000L * 3;
	/** Parties gone this long are forgotten (ticks), keeping at least this many of the gone for the word. */
	static final long FORGET = 24000L * 30;
	static final int KEEP_GONE = 12;
	/** Looked over this often (ticks); those in the world this often. */
	static final int EVERY = 200, LIVE_EVERY = 20;
	/** Hands in a party: the least, and up to this many more. */
	static final int HANDS_LEAST = 3, HANDS_MORE = 2;
	/** The chance a party has a rival streak; more with a greedy, proud, hot-headed or spiteful leader. */
	static final float RIVAL = 0.25F, RIVAL_TEMPER = 0.5F;
	/** A rival party turns on a player this near (blocks) at this chance, once a day; any party greets one once a day. */
	static final double CROSS_NEAR = 16.0;
	static final float TURN_CHANCE = 0.3F;
	/** Walking with them: they wait for a walker further off than this, and the walk ends past this (blocks), or after this long (ticks). */
	static final double WAIT_FOR = 14.0, LOSE = 64.0, AID_NEAR = 24.0;
	static final long WALK_LONGEST = 24000L;
	/** Goodwill: friends from this; a place reached together, a hire, a blow against them. */
	static final int FRIEND = 6, PLACE_WILL = 1, HIRE_WILL = 2, BLOW_WILL = -5, WILL_MOST = 20;
	/** Renown: for a win, a win in a war; it's word at these. */
	static final int WIN_RENOWN = 1, WAR_RENOWN = 3;
	static final int[] NAME_AT = {4, 10, 20, 40};
	/** The most spoils kept (stacks), taken from a field won (stacks). */
	static final int SPOILS_MOST = 12, TAKE_FROM_FIELD = 3;
	/** Word of a party coming through a town, at this chance. */
	static final float PASSING_WORD = 0.35F;
	static final int LINES = 3;
	static final int TINT = 0xE8D6A8;
	static final double SPEAK = 16.0;

	static final String ADVENTURERS = "adventurers", SELLSWORDS = "sellswords", VALOR = "valor";
	static final String GLORY = "glory", COIN = "coin", WAR = "war", ROAD = "road";
	/** A hand's state: with the party, lost (fell, left behind), dead, hired away. */
	static final String WITH = "with", LOST = "lost", DEAD = "dead", HIRED = "hired";

	/** One of a party: their name, whether a woman, their state, and for an adventurer their class key. */
	record Hand(String name, boolean female, String state, String cls) {
		static final Codec<Hand> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(Hand::name),
				Codec.BOOL.optionalFieldOf("female", false).forGetter(Hand::female),
				Codec.STRING.optionalFieldOf("state", WITH).forGetter(Hand::state),
				Codec.STRING.optionalFieldOf("cls", "").forGetter(Hand::cls))
			.apply(i, Hand::new));

		Hand state(String state) {
			return new Hand(this.name, this.female, state, this.cls);
		}
	}

	/** A player walking with a party: who, until when. */
	record Walk(String who, long until) {
		static final Walk NONE = new Walk("", 0L);
		static final Codec<Walk> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.optionalFieldOf("who", "").forGetter(Walk::who),
				Codec.LONG.optionalFieldOf("until", 0L).forGetter(Walk::until))
			.apply(i, Walk::new));
	}

	/**
	 * A party: id, name, kind ({@link #ADVENTURERS}, {@link #SELLSWORDS}, {@link #VALOR}), goal ({@link #GLORY},
	 * {@link #COIN}, {@link #WAR}, {@link #ROAD}), rival streak, the realm it fights for (-1), renown, wins, hands, when it was
	 * founded and wiped out (0: on the road), who walks with it, goodwill and grudges by player, spoils, the last town
	 * it was word in.
	 */
	static final class Party {
		static final Codec<Party> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(p -> p.id),
				Codec.STRING.fieldOf("name").forGetter(p -> p.name),
				Codec.STRING.fieldOf("kind").forGetter(p -> p.kind),
				Codec.STRING.optionalFieldOf("goal", ROAD).forGetter(p -> p.goal),
				Codec.BOOL.optionalFieldOf("rival", false).forGetter(p -> p.rival),
				Codec.INT.optionalFieldOf("serves", -1).forGetter(p -> p.serves),
				Codec.INT.optionalFieldOf("renown", 0).forGetter(p -> p.renown),
				Codec.INT.optionalFieldOf("wins", 0).forGetter(p -> p.wins),
				Hand.CODEC.listOf().fieldOf("hands").forGetter(p -> p.hands),
				Codec.LONG.optionalFieldOf("born", 0L).forGetter(p -> p.born),
				Codec.LONG.optionalFieldOf("wiped", 0L).forGetter(p -> p.wiped),
				Walk.CODEC.optionalFieldOf("walk", Walk.NONE).forGetter(p -> p.walk),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("will", Map.of()).forGetter(p -> p.will),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("grudge", Map.of()).forGetter(p -> p.grudge),
				ItemStack.CODEC.listOf().optionalFieldOf("spoils", List.of()).forGetter(p -> p.spoils),
				Codec.STRING.optionalFieldOf("last_town", "").forGetter(p -> p.lastTown))
			.apply(i, Party::new));

		final String id, name, kind;
		String goal;
		final boolean rival;
		int serves, renown, wins;
		List<Hand> hands;
		final long born;
		long wiped;
		Walk walk;
		Map<String, Integer> will, grudge;
		List<ItemStack> spoils;
		String lastTown;

		Party(String id, String name, String kind, String goal, boolean rival, int serves, int renown, int wins, List<Hand> hands, long born, long wiped,
			Walk walk, Map<String, Integer> will, Map<String, Integer> grudge, List<ItemStack> spoils, String lastTown) {
			this.id = id;
			this.name = name;
			this.kind = kind;
			this.goal = goal;
			this.rival = rival;
			this.serves = serves;
			this.renown = renown;
			this.wins = wins;
			this.hands = new ArrayList<>(hands);
			this.born = born;
			this.wiped = wiped;
			this.walk = walk;
			this.will = new HashMap<>(will);
			this.grudge = new HashMap<>(grudge);
			this.spoils = new ArrayList<>();
			for (ItemStack s : spoils) {
				this.spoils.add(s.copy());
			}
			this.lastTown = lastTown;
		}

		boolean gone() {
			return this.wiped > 0L;
		}

		String band() {
			return "named-" + this.id;
		}

		/** The leader: the first hand still with the party; -1 if none. */
		int leader() {
			for (int n = 0; n < this.hands.size(); n++) {
				if (this.hands.get(n).state().equals(WITH)) {
					return n;
				}
			}
			return -1;
		}

		int will(Player p) {
			return this.will.getOrDefault(p.getUUID().toString(), 0);
		}

		void addWill(Player p, int n) {
			this.will.merge(p.getUUID().toString(), n, (a, b) -> Math.max(-WILL_MOST, Math.min(WILL_MOST, a + b)));
		}

		boolean grudge(Player p) {
			return this.grudge.getOrDefault(p.getUUID().toString(), 0) > 0;
		}

		/** Renown's step: 0 unknown, to {@link #NAME_AT}'s length. */
		int fame() {
			int n = 0;
			for (int at : NAME_AT) {
				if (this.renown >= at) {
					n++;
				}
			}
			return n;
		}
	}

	/** Every party (by id); the highest tier the world has seen; when the next may be founded; how many made. */
	record State(Map<String, Party> parties, int tier, long nextFound, int made) {
		static final State EMPTY = new State(Map.of(), 0, 0L, 0);
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.unboundedMap(Codec.STRING, Party.CODEC).optionalFieldOf("parties", Map.of()).forGetter(State::parties),
				Codec.INT.optionalFieldOf("tier", 0).forGetter(State::tier),
				Codec.LONG.optionalFieldOf("next_found", 0L).forGetter(State::nextFound),
				Codec.INT.optionalFieldOf("made", 0).forGetter(State::made))
			.apply(i, State::new));
	}

	/** On the Overworld: the named parties. Saved. */
	static final AttachmentType<State> PARTIES = AttachmentRegistry.create(JaymosKingdoms.id("named_parties"),
		builder -> builder.persistent(State.CODEC));

	/** Who's been met today by which party (party|player → day). */
	private static final Map<String, Long> MET = new HashMap<>();

	/** The words of a party's name: a first, a second (adventurers, Valor folk), and sellswords' companies. */
	static final String[] FIRST = {"Grey", "Iron", "Red", "Silver", "Black", "Ashen", "Lantern", "Wandering", "Broken", "Golden", "Hollow", "Bright",
		"Last", "Stone", "Ember", "Lucky"};
	static final String[] SECOND = {"Lanterns", "Crows", "Oaths", "Antlers", "Hands", "Wolves", "Shields", "Roads", "Candles", "Stags", "Spears",
		"Feathers", "Keys", "Thorns"};
	static final String[] COMPANY = {"Hound", "Boar", "Sparrow", "Lion", "Hammer", "Bell", "Raven", "Wyvern", "Tusk", "Banner", "Axe", "Owl"};
	static final String[] VALOR_NAMES = {"Unbroken", "Kindled", "Ninefold", "Sunlit", "Steeled", "Tempered", "Undimmed", "Risen"};
	/** Given names, when MCA's pools can't be had: men's, women's. */
	static final String[] MEN = {"Aldric", "Bram", "Cedric", "Doran", "Edric", "Fenwick", "Garran", "Hal", "Ivo", "Joss", "Kester", "Lorne", "Merek",
		"Osric", "Piers", "Roderick", "Tamsin", "Wat"};
	static final String[] WOMEN = {"Alys", "Brienne", "Cerys", "Delia", "Edith", "Freya", "Gwen", "Hild", "Isolde", "Jocasta", "Kenna", "Lysa",
		"Maud", "Nell", "Odette", "Rowena", "Sabine", "Wynn"};

	private NamedParties() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NamedParties::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(NamedParties::died);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> struck(victim, source));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MET.clear();
			// (else, in singleplayer, the next world opened would place a party's word at this world's spots)
			LAST_AT.clear();
		});
	}

	// ---- the record -----------------------------------------------------------------------------------------------------

	static State state(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(PARTIES, State.EMPTY);
	}

	static Map<String, Party> parties(MinecraftServer server) {
		return state(server).parties();
	}

	/** The record changed: saved. */
	private static void save(MinecraftServer server, State s) {
		Factions.level(server).setAttached(PARTIES, new State(Map.copyOf(s.parties()), s.tier(), s.nextFound(), s.made()));
	}

	private static void save(MinecraftServer server) {
		save(server, state(server));
	}

	/** The party band {@code bandId} belongs to, or null. */
	static @Nullable Party ofBand(MinecraftServer server, String bandId) {
		return bandId.startsWith("named-") ? parties(server).get(bandId.substring(6)) : null;
	}

	/** The party {@code e} walks with, if it's one of a named party's people. */
	static @Nullable Party of(Entity e) {
		String band = e.getAttached(Bands.BAND_OF);
		return band == null || !(e.level() instanceof ServerLevel level) ? null : ofBand(level.getServer(), band);
	}

	/** Which of its party's hands {@code e} is (-1: not one). */
	static int hand(Entity e) {
		Bands.Band b = Bands.of(e);
		if (b == null) {
			return -1;
		}
		String uuid = e.getUUID().toString();
		for (Bands.Member m : b.members()) {
			if (m.uuid().equals(uuid)) {
				return index(m.kind());
			}
		}
		return -1;
	}

	/** A paper member's kind for hand {@code n} of party {@code id}. */
	static String kind(String id, int n) {
		return "named:" + id + ":" + n;
	}

	/** The hand a member kind ({@code named:<party>:<n>}) names, -1 if it names none. */
	static int index(String kind) {
		int colon = kind.lastIndexOf(':');
		if (!kind.startsWith("named:") || colon <= 6) {
			return -1;
		}
		try {
			return Integer.parseInt(kind.substring(colon + 1));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static @Nullable Party partyOfKind(MinecraftServer server, String kind) {
		int colon = kind.lastIndexOf(':');
		return !kind.startsWith("named:") || colon <= 6 ? null : parties(server).get(kind.substring(6, colon));
	}

	/** (From {@link BandKits}) how strong a hand is reckoned on paper: a leader more. */
	static int power(String kind) {
		return index(kind) == 0 ? 8 : 6;
	}

	/** (From {@link RoadWord}) what the band {@code bandId} is called in word: "@" and its name; null if it's no named party. */
	static @Nullable String wordName(MinecraftServer server, String bandId) {
		Party p = ofBand(server, bandId);
		return p == null ? null : "@" + p.name;
	}

	// ---- making them (n1) -----------------------------------------------------------------------------------------------

	/** (From {@link BandKits}) hand {@code kind} ({@code named:<party>:<n>}) made at {@code at}, as they are; null if one can't be. */
	static @Nullable Mob make(ServerLevel level, String kind, BlockPos at) {
		MinecraftServer server = level.getServer();
		Party p = partyOfKind(server, kind);
		int n = index(kind);
		if (p == null || n < 0 || n >= p.hands.size() || !McaCompat.LOADED) {
			return null;
		}
		Hand h = p.hands.get(n);
		Villager v = McaCompat.wayfarer(level, Vec3.atBottomCenterOf(at), h.name(), h.female(), "");
		if (v == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		boolean leader = n == p.leader();
		switch (p.kind) {
			case SELLSWORDS -> grade(v, leader ? Veterans.KNIGHT : Veterans.VETERAN);
			case VALOR -> {
				grade(v, Veterans.VETERAN);
				if (leader || random.nextInt(3) == 0) {
					float exp = leader ? 150.0F + random.nextFloat() * 400.0F : 40.0F + random.nextFloat() * 120.0F;
					v.setAttached(Valor.VALOR, ValorFolk.born(level, v, exp));
					ValorFolk.track(v);
				}
			}
			default -> {
				Classes.PlayerClass cls = null;
				for (Classes.PlayerClass c : Classes.PlayerClass.values()) {
					if (c.key().equals(h.cls())) {
						cls = c;
					}
				}
				if (cls == null) {
					Classes.PlayerClass[] all = Classes.PlayerClass.values();
					cls = all[random.nextInt(all.length)];
				}
				ServerPlayer near = level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 128.0, false) instanceof ServerPlayer sp ? sp : null;
				AdventurerClasses.make(v, cls, AdventurerClasses.roll(near, random) + (leader ? 2 : 0) + p.fame());
			}
		}
		// (a coin hires them as a drifter is hired: Drifters; they keep with their party, never moving along as a drifter does)
		v.setAttached(Drifters.DRIFTER, Long.MAX_VALUE / 2);
		v.setPersistenceRequired();
		return v;
	}

	/** {@code v} an old hand of {@code grade} ({@link Veterans}). */
	private static void grade(Villager v, int grade) {
		Veterans.make(v, grade);
		if (v instanceof net.conczin.mca.entity.VillagerEntityMCA mca) {
			Learners.apply(mca);
		}
	}

	// ---- the tick -------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % EVERY == 0) {
			look(Factions.level(server));
		}
		if (t % LIVE_EVERY == 0) {
			live(Factions.level(server));
		}
	}

	/** How many parties the world should have now (n2). */
	static int wanted(MinecraftServer server) {
		return Math.min(MOST, LEAST + (int)Math.round(state(server).tier() * PER_TIER));
	}

	/** The parties looked over: hands left behind, parties wiped, a realm to fight for, new parties founded. */
	private static void look(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		State s = state(server);
		int tier = Math.max(s.tier(), WorldTiers.floor(server));
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			tier = Math.max(tier, WorldTiers.of(p).ordinal());
		}
		Map<String, Party> all = new HashMap<>(s.parties());
		Map<String, Bands.Band> bands = Bands.bands(server);
		long nextFound = s.nextFound();
		int alive = 0;
		boolean changed = tier != s.tier();
		for (Party p : List.copyOf(all.values())) {
			if (p.gone()) {
				if (now - p.wiped > FORGET && gone(all) > KEEP_GONE) {
					all.remove(p.id);
					changed = true;
				}
				continue;
			}
			Bands.Band b = bands.get(p.band());
			if (b == null) {
				// (nobody left of it on the road: wiped out; word goes out, and another takes the road in time)
				p.wiped = now;
				p.walk = Walk.NONE;
				p.hands.replaceAll(h -> h.state().equals(WITH) ? h.state(LOST) : h);
				RoadWord.word(level, "party_wiped", "@" + p.name, "", "", "", lastAt(p), 0);
				nextFound = Math.max(nextFound, now + REPLACE);
				changed = true;
				JaymosKingdoms.LOGGER.debug("[board] the named party {} is no more", p.name);
				continue;
			}
			alive++;
			LAST_AT.put(p.id, b.at());
			// hands no longer in the band: fell, or were left behind
			Set<Integer> in = new HashSet<>();
			for (Bands.Member m : b.members()) {
				in.add(index(m.kind()));
			}
			for (int n = 0; n < p.hands.size(); n++) {
				if (p.hands.get(n).state().equals(WITH) && !in.contains(n)) {
					p.hands.set(n, p.hands.get(n).state(LOST));
					changed = true;
				}
			}
			// (WAR) a party out for a war takes a side while one's on
			if (p.goal.equals(WAR)) {
				int side = side(server, b.at());
				if (side != p.serves) {
					p.serves = side;
					Bands.put(server, home(b, side));
					changed = true;
				}
			}
			if (!p.walk.who().isEmpty() && now > p.walk.until()) {
				p.walk = Walk.NONE;
				changed = true;
			}
		}
		// (a party's band with no party left to it: off the road)
		for (Bands.Band b : bands.values()) {
			if (b.kindOf() == Bands.BandKind.NAMED && (ofBand(server, b.id()) == null || all.get(b.id().substring(6)) == null)) {
				Bands.drop(server, b.id());
			}
		}
		int made = s.made();
		if (alive < Math.min(MOST, LEAST + (int)Math.round(tier * PER_TIER)) && now >= nextFound) {
			Party p = found(level, all.keySet(), made);
			if (p != null) {
				all.put(p.id, p);
				made++;
				changed = true;
			}
		}
		if (changed) {
			save(server, new State(all, tier, nextFound, made));
		}
	}

	private static int gone(Map<String, Party> all) {
		int n = 0;
		for (Party p : all.values()) {
			if (p.gone()) {
				n++;
			}
		}
		return n;
	}

	/** Where a party was last (its band's place while it had one; else the world's spawn). */
	private static BlockPos lastAt(Party p) {
		return LAST_AT.getOrDefault(p.id, BlockPos.ZERO);
	}

	private static final Map<String, BlockPos> LAST_AT = new HashMap<>();

	/** The realm at war nearest {@code at}, for a party out for a war to fight for; -1 with no war on. */
	private static int side(MinecraftServer server, BlockPos at) {
		int best = -1;
		double bestD = Double.MAX_VALUE;
		for (WarData.War w : WarData.wars(server)) {
			if (!w.active()) {
				continue;
			}
			for (int f : new int[] {w.attacker().principal(), w.defender().principal()}) {
				Faction faction = Factions.get(server, f);
				if (faction != null && !faction.fallen()) {
					double d = faction.seat().distSqr(at);
					if (d < bestD) {
						bestD = d;
						best = f;
					}
				}
			}
		}
		return best;
	}

	/** {@code b} fighting for realm {@code home} (-1: none). */
	private static Bands.Band home(Bands.Band b, int home) {
		return new Bands.Band(b.id(), b.kind(), home, b.homeKey(), b.homePos(), b.at(), b.goal(), b.goalKey(), b.phase(), b.until(), b.temper(),
			b.members(), b.born(), b.load());
	}

	/** A new party, founded at a town, tavern or inn out of everyone's sight; null if there's nowhere. */
	private static @Nullable Party found(ServerLevel level, Set<String> taken, int made) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		List<BoardPlaces.Place> homes = new ArrayList<>();
		for (BoardPlaces.Place p : BoardPlaces.all(server)) {
			if ((p.kind().shelter()) && !Board.near(level, Vec3.atBottomCenterOf(p.pos()), Board.LEAVE)) {
				homes.add(p);
			}
		}
		if (homes.isEmpty()) {
			return null;
		}
		BoardPlaces.Place home = homes.get(random.nextInt(homes.size()));
		float r = random.nextFloat();
		String kind = r < 0.45F ? ADVENTURERS : r < 0.8F ? SELLSWORDS : VALOR;
		String[] goals = switch (kind) {
			case SELLSWORDS -> new String[] {COIN, COIN, WAR};
			case VALOR -> new String[] {GLORY, WAR, ROAD};
			default -> new String[] {GLORY, ROAD, COIN};
		};
		String goal = goals[random.nextInt(goals.length)];
		Temperaments.Temperament[] tempers = Temperaments.Temperament.values();
		Temperaments.Temperament temper = tempers[random.nextInt(tempers.length)];
		boolean prickly = temper == Temperaments.Temperament.GREEDY || temper == Temperaments.Temperament.PROUD || temper == Temperaments.Temperament.HOTHEADED
			|| temper == Temperaments.Temperament.SPITEFUL;
		boolean rival = random.nextFloat() < (prickly ? RIVAL_TEMPER : RIVAL);
		String id = Integer.toString(made, 36) + Integer.toString(random.nextInt(1296), 36);
		while (taken.contains(id)) {
			id = id + Integer.toString(random.nextInt(36), 36);
		}
		String name = name(server, kind, random);
		List<Hand> hands = new ArrayList<>();
		Set<String> used = new HashSet<>();
		int size = HANDS_LEAST + random.nextInt(HANDS_MORE + 1);
		Classes.PlayerClass[] classes = Classes.PlayerClass.values();
		for (int n = 0; n < size; n++) {
			boolean female = random.nextBoolean();
			String given = given(server, female, random, used);
			used.add(given);
			hands.add(new Hand(given, female, WITH, kind.equals(ADVENTURERS) ? classes[random.nextInt(classes.length)].key() : ""));
		}
		long now = level.getGameTime();
		List<Bands.Member> members = new ArrayList<>();
		for (int n = 0; n < size; n++) {
			members.add(new Bands.Member(kind(id, n), "", new CompoundTag(), power(kind(id, n))));
		}
		Party p = new Party(id, name, kind, goal, rival, -1, 0, 0, hands, now, 0L, Walk.NONE, Map.of(), Map.of(), List.of(), "");
		Bands.put(server, new Bands.Band(p.band(), Bands.BandKind.NAMED.key(), -1, home.key(), home.pos(), home.pos(), home.pos(), home.key(),
			Bands.STAY, now + random.nextInt((int)Bands.STAY_LEAST), temper.name(), members, now, 0));
		LAST_AT.put(id, home.pos());
		JaymosKingdoms.LOGGER.debug("[board] a named party takes the road: {} ({}, {}), {} strong", name, kind, goal, size);
		return p;
	}

	/** A party's name, not one already on the road. */
	private static String name(MinecraftServer server, String kind, RandomSource random) {
		Set<String> names = new HashSet<>();
		for (Party p : parties(server).values()) {
			names.add(p.name);
		}
		String name = "";
		for (int tries = 0; tries < 12 && (name.isEmpty() || names.contains(name)); tries++) {
			name = switch (kind) {
				case SELLSWORDS -> "the " + COMPANY[random.nextInt(COMPANY.length)] + " Company";
				case VALOR -> "the " + VALOR_NAMES[random.nextInt(VALOR_NAMES.length)] + " " + SECOND[random.nextInt(SECOND.length)];
				default -> "the " + FIRST[random.nextInt(FIRST.length)] + " " + SECOND[random.nextInt(SECOND.length)];
			};
		}
		return name;
	}

	/** A given name: from MCA's pools for this land where a player is about to read them by, else ours. */
	private static String given(MinecraftServer server, boolean female, RandomSource random, Set<String> used) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (int tries = 0; tries < 6; tries++) {
			String name = players.isEmpty() ? "" : McaCompat.citizenName(players.get(random.nextInt(players.size())), female);
			if (name.isEmpty()) {
				String[] pool = female ? WOMEN : MEN;
				name = pool[random.nextInt(pool.length)];
			}
			if (!used.contains(name)) {
				return name;
			}
		}
		return (female ? WOMEN : MEN)[random.nextInt(MEN.length)];
	}

	// ---- on the board (from Bands) ----------------------------------------------------------------------------------------

	/** (From {@link Bands#choose}) how much more (or less) a party wants to go to {@code p}, by its goal. */
	static double weight(MinecraftServer server, Bands.Band b, BoardPlaces.Place p) {
		Party party = ofBand(server, b.id());
		if (party == null) {
			return 1.0;
		}
		LAST_AT.put(party.id, b.at());
		return switch (party.goal) {
			case GLORY -> p.kind() == BoardPlaces.Kind.CAMP ? 2.0 : p.kind() == BoardPlaces.Kind.RUIN || p.kind() == BoardPlaces.Kind.LANDMARK ? 1.5 : 1.0;
			case COIN -> p.kind().town() || p.kind() == BoardPlaces.Kind.TAVERN || p.kind() == BoardPlaces.Kind.MINE ? 1.5 : 1.0;
			case WAR -> war(server, party, p);
			// (the road: somewhere new, the further the better)
			default -> p.key().equals(party.lastTown) ? 0.3 : 1.0 + Math.min(1.0, p.dist(b.at()) / 600.0);
		};
	}

	/** A party out for a war: toward the enemy's border, and its own realm's towns. */
	private static double war(MinecraftServer server, Party party, BoardPlaces.Place p) {
		Faction mine = party.serves >= 0 ? Factions.get(server, party.serves) : null;
		if (mine == null) {
			return p.kind() == BoardPlaces.Kind.CAMP ? 1.5 : 1.0;
		}
		for (Faction e : Relations.enemies(server, mine)) {
			if (p.dist(e.seat()) < 300.0) {
				return 3.0;
			}
		}
		return p.faction() == mine.id() ? 1.5 : 1.0;
	}

	/** (From {@link Bands#arrive}) a party got where it was going: word of it in a town, a walker's goodwill. */
	static void arrived(ServerLevel level, Bands.Band b, BoardPlaces.@Nullable Place place) {
		MinecraftServer server = level.getServer();
		Party p = ofBand(server, b.id());
		if (p == null || place == null) {
			return;
		}
		LAST_AT.put(p.id, place.pos());
		boolean changed = false;
		if (place.kind().shelter() && !place.key().equals(p.lastTown)) {
			p.lastTown = place.key();
			changed = true;
			if (level.getRandom().nextFloat() < PASSING_WORD) {
				RoadWord.word(level, "party_in", "@" + p.name, "", "", "", place.pos(), 0);
			}
		}
		ServerPlayer walker = walker(server, p);
		if (walker != null && Board.flat(walker.blockPosition(), place.pos()) < LOSE) {
			p.addWill(walker, PLACE_WILL);
			changed = true;
			Mob lead = lead(level, b);
			if (lead != null) {
				Speech.tell(level, lead, walker, Component.translatable("party.jaymoskingdoms.arrived." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			}
		}
		if (changed) {
			save(server);
		}
	}

	/** (From {@link Bands#live}) whether a party in the world stops for the one walking with it to catch up. */
	static boolean waiting(ServerLevel level, Bands.Band b, Mob lead) {
		MinecraftServer server = level.getServer();
		Party p = ofBand(server, b.id());
		ServerPlayer walker = p == null ? null : walker(server, p);
		if (walker == null || walker.level() != lead.level()) {
			return false;
		}
		double d = walker.distanceTo(lead);
		if (d > LOSE) {
			// (lost them: the walk's over)
			p.walk = Walk.NONE;
			save(server);
			return false;
		}
		if (d > WAIT_FOR) {
			lead.getNavigation().stop();
			lead.getLookControl().setLookAt(walker);
			return true;
		}
		return false;
	}

	private static @Nullable ServerPlayer walker(MinecraftServer server, Party p) {
		if (p.walk.who().isEmpty()) {
			return null;
		}
		try {
			return server.getPlayerList().getPlayer(UUID.fromString(p.walk.who()));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static @Nullable Mob lead(ServerLevel level, Bands.Band b) {
		for (Bands.Member m : b.members()) {
			if (m.inWorld() && level.getEntity(UUID.fromString(m.uuid())) instanceof Mob mob && mob.isAlive() && !Downed.isDowned(mob)) {
				return mob;
			}
		}
		return null;
	}

	/** Those of a party in the world, up and about. */
	private static List<Mob> here(ServerLevel level, Bands.Band b) {
		List<Mob> out = new ArrayList<>();
		for (Bands.Member m : b.members()) {
			if (m.inWorld() && level.getEntity(UUID.fromString(m.uuid())) instanceof Mob mob && mob.isAlive() && !Downed.isDowned(mob) && !Captives.bound(mob)) {
				out.add(mob);
			}
		}
		return out;
	}

	// ---- meetings on paper (from Meetings) -------------------------------------------------------------------------------

	/**
	 * (From {@link Meetings}) a party won a fight on paper against {@code loser} (of role {@code role}): renown, what it takes
	 * from the field ({@code field}, the goods spilled: some of it is theirs now), and word when it has made a name.
	 */
	static void victory(ServerLevel level, Board.Unseen winner, Board.Unseen loser, Meetings.Role role, String beast, List<ItemStack> field, BlockPos at) {
		MinecraftServer server = level.getServer();
		Party p = winner.by().kind().equals("band") ? ofBand(server, winner.id()) : null;
		if (p == null) {
			return;
		}
		RandomSource random = level.getRandom();
		int fame = p.fame();
		boolean war = role == Meetings.Role.PATROL;
		p.wins++;
		p.renown += war ? WAR_RENOWN : WIN_RENOWN;
		LAST_AT.put(p.id, at);
		// the field: a few of what was spilled, and what the beaten carried
		for (int n = 0; n < TAKE_FROM_FIELD && !field.isEmpty(); n++) {
			keep(p, field.remove(random.nextInt(field.size())));
		}
		switch (role) {
			case MONSTER -> keep(p, beast.equals("wolf") || beast.equals("cat") ? new ItemStack(Items.LEATHER, 1 + random.nextInt(3)) : new ItemStack(Items.BONE, 2 + random.nextInt(3)));
			case CAMP -> {
				keep(p, new ItemStack(Items.IRON_INGOT, 1 + random.nextInt(2)));
				keep(p, new ItemStack(Items.ARROW, 4 + random.nextInt(5)));
			}
			case PATROL -> keep(p, new ItemStack(Items.IRON_INGOT, 1 + random.nextInt(3)));
			default -> {
			}
		}
		String other = RoadWord.kindOf(server, loser, beast);
		String from = RoadWord.from(server, loser.side());
		if (war) {
			// (n1) they made a name in the war
			RoadWord.word(level, "made_name_war", "@" + p.name, "", other, from, at, 0);
		} else if (p.fame() > fame) {
			RoadWord.word(level, "made_name", "@" + p.name, "", other, from, at, 0);
		}
		save(server);
	}

	private static void keep(Party p, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		p.spoils.add(stack.copy());
		while (p.spoils.size() > SPOILS_MOST) {
			p.spoils.removeFirst();
		}
	}

	/** (From {@link Meetings}) a hand killed on the road: dead, and word of it under their own name. */
	static boolean killed(ServerLevel level, String kind, String killers, BlockPos at) {
		MinecraftServer server = level.getServer();
		Party p = partyOfKind(server, kind);
		int n = index(kind);
		if (p == null || n < 0 || n >= p.hands.size()) {
			return false;
		}
		p.hands.set(n, p.hands.get(n).state(DEAD));
		LAST_AT.put(p.id, at);
		save(server);
		RoadWord.namedDead(level, p.hands.get(n).name() + " of " + p.name, killers, at);
		return true;
	}

	// ---- in the world --------------------------------------------------------------------------------------------------

	/** One of a party killed in the world: dead, and word of it. */
	private static void died(LivingEntity e, DamageSource source) {
		if (!(e.level() instanceof ServerLevel level)) {
			return;
		}
		Party p = of(e);
		int n = p == null ? -1 : hand(e);
		if (p == null || n < 0 || n >= p.hands.size()) {
			return;
		}
		p.hands.set(n, p.hands.get(n).state(DEAD));
		LAST_AT.put(p.id, e.blockPosition());
		save(level.getServer());
		RoadWord.namedDead(level, p.hands.get(n).name() + " of " + p.name, "", e.blockPosition());
	}

	/**
	 * A blow struck: on one of a party by a player, the party turns on them, remembers it and likes them less, and any walk
	 * is over; on a player walking with a party, by anyone else, the party sets on whoever struck.
	 */
	private static void struck(LivingEntity victim, DamageSource source) {
		if (!(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity by) || by == victim) {
			return;
		}
		MinecraftServer server = level.getServer();
		Party p = of(victim);
		if (p != null && by instanceof ServerPlayer player && of(player) != p) {
			if (p.walk.who().equals(player.getUUID().toString())) {
				p.walk = Walk.NONE;
			}
			boolean first = !p.grudge(player);
			p.grudge.merge(player.getUUID().toString(), 1, Integer::sum);
			p.addWill(player, BLOW_WILL);
			save(server);
			Bands.Band b = Bands.bands(server).get(p.band());
			if (b != null) {
				for (Mob m : here(level, b)) {
					if (Comrades.target(m) == null) {
						Comrades.aim(m, player);
					}
				}
				Mob lead = lead(level, b);
				if (first && lead != null) {
					Speech.chat(level, lead, Component.translatable("party.jaymoskingdoms.turn.struck." + level.getRandom().nextInt(LINES)), TINT, SPEAK);
				}
			}
			return;
		}
		if (victim instanceof ServerPlayer player && of(by) == null) {
			for (Party walked : parties(server).values()) {
				if (walked.gone() || !walked.walk.who().equals(player.getUUID().toString())) {
					continue;
				}
				Bands.Band b = Bands.bands(server).get(walked.band());
				if (b == null) {
					continue;
				}
				for (Mob m : here(level, b)) {
					if (Comrades.target(m) == null && m.distanceTo(player) < AID_NEAR) {
						Comrades.aim(m, by);
					}
				}
			}
		}
	}

	/** Parties in the world crossing a player's path: a rival may turn on them; anyone else nods, once a day. */
	private static void live(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long day = level.getGameTime() / 24000L;
		MET.values().removeIf(d -> d < day);
		for (Party p : parties(server).values()) {
			if (p.gone()) {
				continue;
			}
			Bands.Band b = Bands.bands(server).get(p.band());
			if (b == null || b.out()) {
				continue;
			}
			Mob lead = lead(level, b);
			if (lead == null) {
				continue;
			}
			LAST_AT.put(p.id, lead.blockPosition());
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator() || player.isCreative() || player.distanceTo(lead) > CROSS_NEAR || p.walk.who().equals(player.getUUID().toString())) {
					continue;
				}
				String key = p.id + "|" + player.getUUID();
				if (MET.containsKey(key)) {
					continue;
				}
				MET.put(key, day);
				boolean turns = p.grudge(player) || p.rival && p.will(player) < FRIEND && level.getRandom().nextFloat() < TURN_CHANCE;
				if (turns) {
					// (n3) rivals may turn on you
					Speech.chat(level, lead, Component.translatable("party.jaymoskingdoms.turn." + (p.grudge(player) ? "grudge" : "rival") + "."
						+ level.getRandom().nextInt(LINES), player.getDisplayName()), TINT, SPEAK);
					for (Mob m : here(level, b)) {
						Comrades.aim(m, player);
					}
				} else if (!Conversations.hushed(lead)) {
					String how = p.will(player) >= FRIEND ? "friend" : p.rival ? "cold" : "nod";
					Speech.chat(level, lead, Component.translatable("party.jaymoskingdoms.greet." + how + "." + level.getRandom().nextInt(LINES)), TINT, SPEAK);
				}
			}
		}
	}

	// ---- hails (n3) -------------------------------------------------------------------------------------------------------

	/** (From {@link Hails}) what can be said to one of a party: who they are, trade, walk with them, part ways. */
	static long offered(ServerPlayer player, LivingEntity who) {
		Party p = of(who);
		if (p == null || p.gone() || !(who instanceof Mob mob) || Downed.isDowned(mob) || Captives.bound(mob) || Comrades.target(mob) != null) {
			return 0L;
		}
		long out = Hails.Act.PARTY_WHO.hiBit() | Hails.Act.PARTY_TRADE.hiBit();
		out |= p.walk.who().equals(player.getUUID().toString()) ? Hails.Act.PARTY_PART.hiBit() : Hails.Act.PARTY_WALK.hiBit();
		return out;
	}

	/** "Who are you lot?": their name, who leads them, what they're after, how known they are, and who they've lost. */
	static void who(ServerLevel level, ServerPlayer player, Mob mob) {
		MinecraftServer server = level.getServer();
		Party p = of(mob);
		if (p == null) {
			return;
		}
		RandomSource random = level.getRandom();
		int lead = p.leader();
		boolean leads = lead >= 0 && lead == hand(mob);
		Component intro = leads ? Component.translatable("party.jaymoskingdoms.who.lead." + random.nextInt(LINES), p.name)
			: Component.translatable("party.jaymoskingdoms.who.hand." + random.nextInt(LINES), p.name, lead >= 0 ? p.hands.get(lead).name() : "");
		Faction serves = p.serves >= 0 ? Factions.get(server, p.serves) : null;
		Component goal = p.goal.equals(WAR) && serves != null ? Component.translatable("party.jaymoskingdoms.goal.war.for", serves.name())
			: Component.translatable("party.jaymoskingdoms.goal." + p.goal + "." + random.nextInt(LINES));
		Component fame = Component.translatable("party.jaymoskingdoms.fame." + p.fame());
		Component lost = Component.empty();
		for (Hand h : p.hands) {
			if (h.state().equals(DEAD)) {
				lost = Component.translatable("party.jaymoskingdoms.mourn." + random.nextInt(LINES), h.name());
				break;
			}
		}
		Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.who", intro, goal, fame, lost), Speech.WHITE);
	}

	/** "Mind if I walk with you a while?": yes, unless they've a grudge or no liking for you; where they're bound. */
	static void walk(ServerLevel level, ServerPlayer player, Mob mob) {
		MinecraftServer server = level.getServer();
		Party p = of(mob);
		Bands.Band b = Bands.of(mob);
		if (p == null || b == null) {
			return;
		}
		RandomSource random = level.getRandom();
		if (p.grudge(player) || p.rival && p.will(player) < 0) {
			Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.walk.no." + random.nextInt(LINES)), Speech.WHITE);
			return;
		}
		p.walk = new Walk(player.getUUID().toString(), level.getGameTime() + WALK_LONGEST);
		save(server);
		BoardPlaces.Place to = b.goalKey().isEmpty() ? null : BoardPlaces.get(server, b.goalKey());
		Component where = to == null ? Component.translatable("party.jaymoskingdoms.walk.where.wild")
			: !to.name().isEmpty() ? Component.literal(to.name())
			: Component.translatable("party.jaymoskingdoms.walk.where." + to.kind().name().toLowerCase(Locale.ROOT));
		Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.walk.yes." + random.nextInt(LINES), where), Speech.WHITE);
	}

	/** "I'll go my own way from here." */
	static void part(ServerLevel level, ServerPlayer player, Mob mob) {
		Party p = of(mob);
		if (p == null) {
			return;
		}
		p.walk = Walk.NONE;
		save(level.getServer());
		Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.part." + level.getRandom().nextInt(LINES)), Speech.WHITE);
	}

	/** "Selling anything?": their spoils for coin; they buy food. */
	static void trade(ServerLevel level, ServerPlayer player, Mob mob) {
		MinecraftServer server = level.getServer();
		Party p = of(mob);
		if (p == null) {
			return;
		}
		if (p.grudge(player)) {
			Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.walk.no." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			return;
		}
		Currency coin = Currencies.of(server, Factions.near(server, mob.blockPosition(), 512.0));
		MerchantOffers offers = new MerchantOffers();
		boolean friend = p.will(player) >= FRIEND;
		for (ItemStack s : p.spoils) {
			int emeralds = Math.min(24, 1 + (int)(Lockpicking.worth(List.of(s)) / 1.5F) + (s.isDamageableItem() ? 2 : 0) + s.getCount() / 8);
			if (friend) {
				emeralds = Math.max(1, emeralds * 3 / 4);
			}
			MerchantOffer offer = priced(coin, emeralds, s.copy());
			if (offer != null) {
				offers.add(offer);
			}
		}
		// they buy food for the road
		offers.add(new MerchantOffer(new ItemCost(Items.BREAD, 6), new ItemStack(coin.item(), Math.max(1, Math.min(64, (int)(1000L / coin.base)))), 4, 0, 0.0F));
		offers.add(new MerchantOffer(new ItemCost(Items.COOKED_BEEF, 4), new ItemStack(coin.item(), Math.max(1, Math.min(64, (int)(1000L / coin.base)))), 4, 0, 0.0F));
		Speech.tell(level, mob, player, Component.translatable("party.jaymoskingdoms.trade." + (p.spoils.isEmpty() ? "none" : "some") + "."
			+ level.getRandom().nextInt(LINES)), Speech.WHITE);
		Stall stall = new Stall(mob, p.id, offers);
		stall.setTradingPlayer(player);
		stall.openTradingScreen(player, Component.literal(p.name), 1);
	}

	private static @Nullable MerchantOffer priced(Currency coin, int emeralds, ItemStack ware) {
		int n = Currencies.coinsFor(coin, emeralds);
		if (n <= 64) {
			return new MerchantOffer(new ItemCost(coin.item(), n), ware, 1, 0, 0.0F);
		}
		if (n <= 128) {
			return new MerchantOffer(new ItemCost(coin.item(), 64), java.util.Optional.of(new ItemCost(coin.item(), n - 64)), ware, 1, 0, 0.0F);
		}
		return null;
	}

	/** A party's spoils, open to one player. */
	private static final class Stall implements Merchant {
		private final Mob trader;
		private final String party;
		private final MerchantOffers offers;
		private @Nullable Player trading;

		Stall(Mob trader, String party, MerchantOffers offers) {
			this.trader = trader;
			this.party = party;
			this.offers = offers;
		}

		@Override
		public void setTradingPlayer(@Nullable Player player) {
			this.trading = player;
		}

		@Override
		public @Nullable Player getTradingPlayer() {
			return this.trading;
		}

		@Override
		public MerchantOffers getOffers() {
			return this.offers;
		}

		@Override
		public void overrideOffers(MerchantOffers offers) {
		}

		@Override
		public void notifyTrade(MerchantOffer offer) {
			offer.increaseUses();
			if (!(this.trader.level() instanceof ServerLevel level)) {
				return;
			}
			Party p = parties(level.getServer()).get(this.party);
			if (p == null) {
				return;
			}
			ItemStack sold = offer.getResult();
			for (int n = 0; n < p.spoils.size(); n++) {
				ItemStack s = p.spoils.get(n);
				if (ItemStack.isSameItemSameComponents(s, sold) && s.getCount() == sold.getCount()) {
					p.spoils.remove(n);
					break;
				}
			}
			save(level.getServer());
		}

		@Override
		public void notifyTradeUpdated(ItemStack stack) {
		}

		@Override
		public int getVillagerXp() {
			return 0;
		}

		@Override
		public void overrideXp(int xp) {
		}

		@Override
		public boolean showProgressBar() {
			return false;
		}

		@Override
		public SoundEvent getNotifyTradeSound() {
			return SoundEvents.VILLAGER_YES;
		}

		@Override
		public boolean isClientSide() {
			return false;
		}

		@Override
		public boolean stillValid(Player player) {
			return this.trader.isAlive() && this.trading == player && player.distanceTo(this.trader) <= 6.0;
		}
	}

	// ---- hiring (n3: as drifters are hired) ----------------------------------------------------------------------------

	/** (From {@link Drifters}) whether one of a party won't be hired by {@code player}, said why; false if it's no party's. */
	static boolean refusesHire(ServerLevel level, Villager v, ServerPlayer player) {
		Party p = of(v);
		if (p == null) {
			return false;
		}
		String why = hand(v) == p.leader() ? "leader" : p.grudge(player) || p.rival && p.will(player) < FRIEND ? "rival" : "";
		if (why.isEmpty()) {
			return false;
		}
		Speech.sayTo(level, v, player, Component.translatable("party.jaymoskingdoms.hire." + why + "." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		return true;
	}

	/** (From {@link Drifters}) a party hand's price: their own, and more for a party of name. */
	static int price(Villager v, int base) {
		Party p = of(v);
		return p == null ? base : base + p.fame() * 2;
	}

	/** (From {@link Drifters#takeOn}) one of a party hired away: they leave it, and the party thinks better of the one who paid. */
	static void hired(MinecraftServer server, Villager v, ServerPlayer player) {
		Party p = of(v);
		int n = p == null ? -1 : hand(v);
		if (p == null || n < 0 || n >= p.hands.size()) {
			return;
		}
		p.hands.set(n, p.hands.get(n).state(HIRED));
		p.addWill(player, HIRE_WILL);
		save(server);
	}
}
