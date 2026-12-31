package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's A-Life picks m1-m4, 2026-12-18) Those on the {@link Board} meet out of sight. Two records on the road within
 * {@link #MEET} blocks of each other, with no player near, meet once in a while ({@link #AGAIN}):
 * <ul>
 * <li><b>Who fights whom</b> (m2). Bandits (a board band of them, a camp's hunting party or raiders) set on caravans,
 * travellers, pilgrims, adventurers, merchants, and on patrols too small to see them off; patrols hunt bandits and monster
 * packs at any hour, and a realm's patrols fight the patrols of a realm it's at war with; monster packs hunt people in
 * their hours (wolves from dusk, the dead by night); adventurers go after monster packs. Bandits only set on those they
 * can take ({@link #DARE}).</li>
 * <li><b>The fight</b> (m1), in rounds on paper ({@link #ROUNDS}). Each side rolls its strength (half to all of it); the
 * weaker roll loses one person, at random. Strength is {@link #power}: fight skill, Valor and gear for one who has been made,
 * a reckoning by kind for a name on paper ({@link BandKits#power}). A side worn below a third of its strength runs.
 * Winners' fight skill grows ({@link Board.Fights#won}).</li>
 * <li><b>The fallen</b> (m3). They go down, as in a seen fight. Bandits who win rob the downed and leave them (their gear
 * and goods to the camp), or carry one in four off in chains ({@link Captives}); monsters kill; a patrol takes the bandits it
 * beats to its cells ({@link Hearings#holdCrook}) once anyone is there to see it. What's left is found where it happened
 * ({@link Aftermaths}).</li>
 * <li><b>Friends</b> (m4). People who aren't foes share a fire (bands both on the road stop together for a while, and anyone at dusk), a
 * caravan sells to adventurers, merchants, pilgrims and patrols and buys hunters' game, and the meeting is noted for the
 * word to spread ({@link #EVENTS}).</li>
 * </ul>
 */
final class Meetings {
	/** How often meetings are looked for (ticks), and how near two records are to meet (blocks). */
	static final int EVERY = 100;
	static final double MEET = 24.0;
	/** The same two don't meet again for this long (ticks). */
	static final long AGAIN = 2400L;
	/** A fight's rounds at most; a side worn below this share of its strength runs. */
	static final int ROUNDS = 12;
	static final double FLEE = 1.0 / 3.0;
	/** Bandits set only on those no stronger than they are by more than this (their strength over the others'). */
	static final double DARE = 0.6;
	/** The share of those bandits bring down who are carried off in chains. */
	static final float CAPTIVE = 0.25F;
	/** A paper member's strength grows by one a win, to this many times their kind's. */
	static final int PAPER_GROWS_TO = 2;
	/** Bands share a fire this long at least, and up to this much more (ticks). */
	static final long FIRE_LEAST = 1200L, FIRE_MORE = 1200L;
	/** At most this many goods a caravan sells to those it meets. */
	static final int SELL_MOST = 6;
	/** The meetings kept for the word to spread (newest last). */
	static final int KEEP = 64;
	/** Captives and crooks waiting to be brought in are given up after this long (ticks). */
	static final long PENDING_LONGEST = 24000L * 3;

	enum Role {
		CARAVAN, TRAVELLER, CAMP, PATROL, ADVENTURER, MONSTER
	}

	enum Fate {
		DOWNED, KILLED, CAPTIVE, ARRESTED
	}

	/**
	 * A meeting, noted (m4, and for the word): when, what ({@code ambush}, {@code bandits_hunted}, {@code border_clash},
	 * {@code mauled}, {@code beasts_slain}, {@code fire}, {@code trade}), where, who came off best and who didn't (their
	 * board kind and side), and how many fell.
	 */
	record Event(long time, String what, BlockPos at, String winner, String winnerSide, String loser, String loserSide, int fell) {
		static final Codec<Event> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("time").forGetter(Event::time),
				Codec.STRING.fieldOf("what").forGetter(Event::what),
				BlockPos.CODEC.fieldOf("at").forGetter(Event::at),
				Codec.STRING.fieldOf("winner").forGetter(Event::winner),
				Codec.STRING.optionalFieldOf("winner_side", "").forGetter(Event::winnerSide),
				Codec.STRING.fieldOf("loser").forGetter(Event::loser),
				Codec.STRING.optionalFieldOf("loser_side", "").forGetter(Event::loserSide),
				Codec.INT.optionalFieldOf("fell", 0).forGetter(Event::fell))
			.apply(i, Event::new));
	}

	/**
	 * One to be brought in once anyone's there to see it: a captive to camp {@code to} ({@code crook} false) or a bandit to
	 * realm {@code to}'s cells; from {@code home}; their saved self (empty: a name on paper), what they are, since when.
	 */
	record Pending(boolean crook, int to, int home, CompoundTag body, String kind, long since) {
		static final Codec<Pending> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("crook").forGetter(Pending::crook),
				Codec.INT.fieldOf("to").forGetter(Pending::to),
				Codec.INT.optionalFieldOf("home", -1).forGetter(Pending::home),
				CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Pending::body),
				Codec.STRING.fieldOf("kind").forGetter(Pending::kind),
				Codec.LONG.fieldOf("since").forGetter(Pending::since))
			.apply(i, Pending::new));
	}

	/** On the Overworld: the latest meetings. Saved. */
	static final AttachmentType<List<Event>> EVENTS = AttachmentRegistry.create(JaymosKingdoms.id("board_events"),
		builder -> builder.persistent(Event.CODEC.listOf()));
	/** On the Overworld: captives and crooks to be brought in. Saved. */
	static final AttachmentType<List<Pending>> PENDING = AttachmentRegistry.create(JaymosKingdoms.id("board_pending"),
		builder -> builder.persistent(Pending.CODEC.listOf()));

	/** Pairs (their keys) and when they last met. */
	private static final Map<String, Long> MET = new HashMap<>();
	/** Today's counts for the board's daily line. */
	private static int fights, fires, trades, fell;

	private Meetings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Meetings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MET.clear();
			fights = fires = trades = fell = 0;
		});
	}

	/** Today's meetings for the board's daily line (and counted afresh). */
	static String today() {
		String s = fights + " fights (" + fell + " fell), " + fires + " fires shared, " + trades + " trades";
		fights = fires = trades = fell = 0;
		return s;
	}

	/** The latest meetings, oldest first. */
	static List<Event> events(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(EVENTS, List.of());
	}

	private static void note(ServerLevel level, Event e) {
		List<Event> all = new ArrayList<>(level.getAttachedOrElse(EVENTS, List.of()));
		all.add(e);
		while (all.size() > KEEP) {
			all.removeFirst();
		}
		level.setAttached(EVENTS, List.copyOf(all));
	}

	// ---- the tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 7) {
			return;
		}
		bringIn(level, now);
		MET.values().removeIf(t -> now - t > AGAIN);
		List<Board.Unseen> all = Board.unseen();
		Set<String> busy = new HashSet<>();
		for (int i = 0; i < all.size(); i++) {
			Board.Unseen a = all.get(i);
			for (int j = i + 1; j < all.size(); j++) {
				Board.Unseen b = all.get(j);
				if (busy.contains(a.key()) || busy.contains(b.key()) || Board.flat(a.at(), b.at()) > MEET) {
					continue;
				}
				String pair = a.key().compareTo(b.key()) < 0 ? a.key() + "|" + b.key() : b.key() + "|" + a.key();
				if (MET.containsKey(pair)) {
					continue;
				}
				BlockPos mid = mid(a.at(), b.at());
				if (Board.near(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(mid), Board.LEAVE)) {
					// (with someone about to see, they meet in the world)
					continue;
				}
				Role ra = role(server, a), rb = role(server, b);
				if (ra == null || rb == null) {
					continue;
				}
				MET.put(pair, now);
				try {
					// (Andy's c4) a well, a crossroads shrine, a road's fire: bands of different sides stop at it together; mostly
					// they share it, now and then they fall out over it
					BoardPlaces.Place spot = BoardLand.contested(server, mid);
					if (hostile(level, a, ra, b, rb)) {
						busy.addAll(fight(level, a, ra, b, rb, mid, busy, null));
					} else if (spot != null && BoardLand.quarrel(level, a, ra, b, rb)) {
						busy.addAll(fight(level, a, ra, b, rb, mid, busy, BoardLand.QUARREL));
					} else if (friends(server, a, ra, b, rb)) {
						gather(level, a, ra, b, rb, mid, spot != null);
						busy.add(a.key());
						busy.add(b.key());
					}
				} catch (RuntimeException e) {
					JaymosKingdoms.LOGGER.warn("[board] a meeting of a {} and a {} went wrong", a.by().kind(), b.by().kind(), e);
				}
			}
		}
	}

	private static BlockPos mid(BlockPos a, BlockPos b) {
		return new BlockPos((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2);
	}

	/** What {@code u} is in a meeting, or null if it doesn't meet anyone. */
	static @Nullable Role role(MinecraftServer server, Board.Unseen u) {
		return switch (u.by().kind()) {
			case "caravan" -> Role.CARAVAN;
			case "courier", "envoy", "elder", "emigrant" -> Role.TRAVELLER;
			case "hunting_party", "raiders" -> Role.CAMP;
			case "band" -> {
				Bands.Band b = Bands.bands(server).get(u.id());
				Bands.BandKind k = b == null ? null : b.kindOf();
				yield k == null ? null : switch (k) {
					case PATROL -> Role.PATROL;
					case BANDITS, HIGHWAYMEN -> Role.CAMP;
					case MONSTERS -> Role.MONSTER;
					case ADVENTURERS, NAMED, RONIN -> Role.ADVENTURER;
					case HUNTERS, PILGRIMS, MERCHANTS -> Role.TRAVELLER;
				};
			}
			default -> null;
		};
	}

	/** The faction id in a side ({@code "f:3"}, {@code "camp:7"}), or -1. */
	static int home(String side) {
		int colon = side.indexOf(':');
		if (colon < 0) {
			return -1;
		}
		try {
			return Integer.parseInt(side.substring(colon + 1));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Whether these two come to blows (m2). */
	static boolean hostile(ServerLevel level, Board.Unseen a, Role ra, Board.Unseen b, Role rb) {
		if (ra == Role.MONSTER || rb == Role.MONSTER) {
			if (ra == rb) {
				return false;
			}
			Board.Unseen beasts = ra == Role.MONSTER ? a : b;
			Role people = ra == Role.MONSTER ? rb : ra;
			// (patrols and adventurers hunt them at any hour; they hunt in their own)
			return people == Role.PATROL || people == Role.ADVENTURER || theirHours(level, beasts);
		}
		if (ra == Role.CAMP || rb == Role.CAMP) {
			return ra != rb;
		}
		if (ra == Role.PATROL && rb == Role.PATROL) {
			// (Andy's c3) rival realms' patrols come to blows now and then too, short of war
			// (and the two Blossom clans' whenever they meet: ClanPatrols)
			return ClanPatrols.foes(level.getServer(), home(a.side()), home(b.side()))
				|| Wars.enemies(level.getServer(), home(a.side()), home(b.side())) || BoardLand.rivalsClash(level, home(a.side()), home(b.side()));
		}
		// (a named party fighting for a realm at war takes on the enemy's patrols: NamedParties)
		if (ra == Role.PATROL && rb == Role.ADVENTURER || ra == Role.ADVENTURER && rb == Role.PATROL) {
			return Wars.enemies(level.getServer(), home(a.side()), home(b.side()));
		}
		return false;
	}

	/** A monster pack's hours: wolves from dusk, the dead by night. */
	private static boolean theirHours(ServerLevel level, Board.Unseen beasts) {
		Bands.Band band = beasts.by().kind().equals("band") ? Bands.bands(level.getServer()).get(beasts.id()) : null;
		return band != null && band.undead() ? Bands.night(level) : Bands.evening(level);
	}

	/** Whether these two are glad of each other's company (m4): people, neither of them bandits, their realms not at war. */
	static boolean friends(MinecraftServer server, Board.Unseen a, Role ra, Board.Unseen b, Role rb) {
		if (ra == Role.CAMP || rb == Role.CAMP || ra == Role.MONSTER || rb == Role.MONSTER) {
			return false;
		}
		int ha = home(a.side()), hb = home(b.side());
		return ha < 0 || hb < 0 || !Wars.enemies(server, ha, hb) && !(ra == Role.PATROL && rb == Role.PATROL && ClanPatrols.foes(server, ha, hb));
	}

	// ---- strength -----------------------------------------------------------------------------------------------------

	/**
	 * How strong one is in a fight on paper: for a person, 2, and two for each step of {@link FightSkill}, their Valor rank,
	 * and one for each two pieces of armour and one for a weapon in hand; for a beast, 2 and a tenth of its health.
	 */
	static int power(Entity e) {
		if (!(e instanceof LivingEntity living)) {
			return 1;
		}
		if (living instanceof AbstractVillager || living instanceof AbstractIllager || living instanceof Worker) {
			int skill = FightSkill.GREEN;
			if (living instanceof Mob mob) {
				try {
					skill = FightSkill.judge(mob);
				} catch (RuntimeException ignored) {
					// (judged on paper, away from the world it's reckoned in: green)
				}
			}
			int armour = 0;
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				if (!living.getItemBySlot(slot).isEmpty()) {
					armour++;
				}
			}
			int weapon = living.getMainHandItem().isEmpty() ? 0 : 1;
			return 2 + skill * 2 + Math.max(0, Valor.rank(living)) + armour / 2 + weapon;
		}
		return Math.max(1, 2 + (int)(living.getMaxHealth() / 10.0F));
	}

	/** The power of the one saved in {@code body}, or {@code fallback} if they can't be read. */
	static int power(ServerLevel level, CompoundTag body, int fallback) {
		Entity e = load(level, body);
		return e == null ? fallback : power(e);
	}

	/** One saved in {@code body}, read back but not put in the world; null if they can't be. */
	static @Nullable Entity load(ServerLevel level, CompoundTag body) {
		if (body.isEmpty()) {
			return null;
		}
		try {
			return EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
				EntitySpawnReason.LOAD, x -> x);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** {@code e} saved whole (with anything riding it), or null. */
	static @Nullable CompoundTag save(ServerLevel level, Entity e) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		return e.saveAsPassenger(out) ? out.buildResult() : null;
	}

	/**
	 * The one saved in {@code body} after a win: one win more toward their next step of fight skill (an MCA villager's
	 * {@link Learners#WINS}, the same that companions learn by). Unchanged if they can't learn.
	 */
	static CompoundTag grown(ServerLevel level, CompoundTag body) {
		if (!McaCompat.LOADED) {
			return body;
		}
		Entity e = load(level, body);
		if (!(e instanceof Villager v)) {
			return body;
		}
		v.setAttached(Learners.WINS, v.getAttachedOrElse(Learners.WINS, 0) + 1);
		CompoundTag saved = save(level, v);
		return saved == null ? body : saved;
	}

	/** A paper member's power after a win (Andy's m1): one more, to {@link #PAPER_GROWS_TO} times their kind's. */
	static int grown(String kind, int power) {
		return Math.min(Math.max(power, BandKits.power(kind)) + 1, BandKits.power(kind) * PAPER_GROWS_TO);
	}

	/** The gear taken off the one saved in {@code body} (armour and what's in their hands), and them without it. */
	static CompoundTag stripped(ServerLevel level, CompoundTag body, List<ItemStack> taken) {
		Entity e = load(level, body);
		if (!(e instanceof LivingEntity living)) {
			return body;
		}
		strip(living, taken);
		CompoundTag saved = save(level, living);
		return saved == null ? body : saved;
	}

	/** {@code living}'s armour and hands emptied into {@code taken}. */
	static void strip(LivingEntity living, List<ItemStack> taken) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			ItemStack s = living.getItemBySlot(slot);
			if (!s.isEmpty()) {
				taken.add(s.copy());
				living.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
	}

	private static int sum(List<Board.Fighter> side) {
		int n = 0;
		for (Board.Fighter f : side) {
			n += Math.max(1, f.power());
		}
		return n;
	}

	// ---- a fight (m1-m3) ----------------------------------------------------------------------------------------------

	/** One record on a side of a fight: itself, its way of fighting, its people, and which of them fell. */
	private record Part(Board.Unseen u, Board.Fights fights, List<Board.Fighter> people, List<Integer> down) {
	}

	/**
	 * One side of a fight: {@code lead} and (for people) those keeping it company on the road who are friends of it (Andy's
	 * note on b1: those who travel together fight together), none of them already busy or the other side.
	 */
	private static List<Part> side(ServerLevel level, Board.Unseen lead, Role role, Board.Unseen foe, Set<String> busy) {
		List<Part> out = new ArrayList<>();
		if (!(lead.by() instanceof Board.Fights f)) {
			return out;
		}
		List<Board.Fighter> people = f.fighters(level, lead.id());
		if (people.isEmpty()) {
			return out;
		}
		out.add(new Part(lead, f, people, new ArrayList<>()));
		if (role == Role.CAMP || role == Role.MONSTER) {
			return out;
		}
		MinecraftServer server = level.getServer();
		for (Board.Unseen u : Board.unseen()) {
			if (u == lead || u == foe || busy.contains(u.key()) || Board.flat(u.at(), lead.at()) > Board.COMPANY || !(u.by() instanceof Board.Fights uf)) {
				continue;
			}
			Role ru = role(server, u), rf = role(server, foe);
			if (ru == null || rf == null || !friends(server, lead, role, u, ru) || friends(server, foe, rf, u, ru)) {
				continue;
			}
			List<Board.Fighter> theirs = uf.fighters(level, u.id());
			if (!theirs.isEmpty()) {
				out.add(new Part(u, uf, theirs, new ArrayList<>()));
			}
		}
		return out;
	}

	private static List<String> sides(List<Part> side) {
		List<String> out = new ArrayList<>();
		for (Part p : side) {
			out.add(p.u().side());
		}
		return out;
	}

	private static int power(List<Part> side) {
		int n = 0;
		for (Part p : side) {
			n += sum(p.people());
		}
		return n;
	}

	/** Who's still up on a side: {part, person} pairs. */
	private static List<int[]> up(List<Part> side) {
		List<int[]> out = new ArrayList<>();
		for (int i = 0; i < side.size(); i++) {
			for (int j = 0; j < side.get(i).people().size(); j++) {
				out.add(new int[] {i, j});
			}
		}
		return out;
	}

	/** {@code a} and {@code b} fight it out on paper at {@code at}: the keys of every record in it (empty if it didn't come to it). */
	private static List<String> fight(ServerLevel level, Board.Unseen a, Role ra, Board.Unseen b, Role rb, BlockPos at, Set<String> busy,
		@Nullable String as) {
		List<Part> sa = side(level, a, ra, b, busy), sb = side(level, b, rb, a, busy);
		if (sa.isEmpty() || sb.isEmpty()) {
			return List.of();
		}
		int pa = power(sa), pb = power(sb);
		// (bandits set only on those they can take: a patrol goes for them all the same)
		if (ra == Role.CAMP && rb != Role.PATROL && pa < DARE * pb || rb == Role.CAMP && ra != Role.PATROL && pb < DARE * pa) {
			return List.of();
		}
		RandomSource random = level.getRandom();
		List<int[]> upA = up(sa), upB = up(sb);
		// (those lying in wait have the first blow: LyingInWait)
		double firstA = LyingInWait.firstBlow(level.getServer(), a), firstB = LyingInWait.firstBlow(level.getServer(), b);
		int leftA = pa, leftB = pb, lost = -1, count = 0;
		for (int round = 0; round < ROUNDS && lost < 0; round++) {
			double rollA = leftA * (0.5 + random.nextDouble() * 0.5), rollB = leftB * (0.5 + random.nextDouble() * 0.5);
			if (round == 0) {
				rollA *= firstA;
				rollB *= firstB;
			}
			boolean aFalls = rollA < rollB;
			int[] pick = (aFalls ? upA : upB).remove(random.nextInt((aFalls ? upA : upB).size()));
			Part p = (aFalls ? sa : sb).get(pick[0]);
			p.down().add(pick[1]);
			count++;
			if (aFalls) {
				leftA -= Math.max(1, p.people().get(pick[1]).power());
			} else {
				leftB -= Math.max(1, p.people().get(pick[1]).power());
			}
			if (upA.isEmpty() || leftA < pa * FLEE) {
				lost = 0;
			} else if (upB.isEmpty() || leftB < pb * FLEE) {
				lost = 1;
			}
		}
		if (lost < 0) {
			// (neither broke: the worse worn draws off)
			lost = (double)leftA / pa < (double)leftB / pb ? 0 : 1;
		}
		boolean aWon = lost == 1;
		Board.Unseen w = aWon ? a : b, l = aWon ? b : a;
		Role rw = aWon ? ra : rb, rl = aWon ? rb : ra;
		List<Part> winners = aWon ? sa : sb, losers = aWon ? sb : sa;
		String beast = rw == Role.MONSTER ? winners.getFirst().people().getFirst().kind() : "";
		int camp = rw == Role.CAMP ? home(w.side()) : -1;
		Faction campF = camp >= 0 ? Factions.get(level.getServer(), camp) : null;
		long now = level.getGameTime();

		List<Aftermaths.Lost> left = new ArrayList<>();
		List<ItemStack> spilled = new ArrayList<>();
		List<ItemStack> takings = new ArrayList<>();
		List<Pending> bring = new ArrayList<>();
		boolean cart = false;
		for (Part p : winners) {
			for (Board.Fallen f : p.down().isEmpty() ? List.<Board.Fallen>of() : p.fights().fall(level, p.u().id(), p.down())) {
				// (the winners' own fallen are left down where they fell; a beast is dead)
				left.add(new Aftermaths.Lost(f.kind(), f.home(), f.body(), (rw == Role.MONSTER ? Fate.KILLED : Fate.DOWNED).name(), false));
				spilled.addAll(f.goods());
				cart |= f.kind().equals("carter");
			}
		}
		for (Part p : losers) {
			for (Board.Fallen f : p.down().isEmpty() ? List.<Board.Fallen>of() : p.fights().fall(level, p.u().id(), p.down())) {
				Fate fate = fate(rw, rl, f, random);
				if (fate == Fate.CAPTIVE && campF == null) {
					// (bandits of no camp have nowhere to keep anyone in chains)
					fate = Fate.DOWNED;
				}
				cart |= f.kind().equals("carter");
				switch (fate) {
					case CAPTIVE -> bring.add(new Pending(false, camp, f.home(), f.body(), f.kind(), now));
					case ARRESTED -> bring.add(new Pending(true, home(w.side()), f.home(), f.body(), f.kind(), now));
					default -> {
						boolean robbed = rw == Role.CAMP && fate == Fate.DOWNED;
						CompoundTag body = f.body();
						if (robbed && !body.isEmpty()) {
							body = stripped(level, body, takings);
						}
						left.add(new Aftermaths.Lost(f.kind(), f.home(), body, fate.name(), robbed));
					}
				}
				(rw == Role.CAMP ? takings : spilled).addAll(f.goods());
			}
			if (p.down().size() < p.people().size()) {
				if (rw == Role.CAMP) {
					takings.addAll(p.fights().robbed(level, p.u().id()));
				}
				p.fights().fled(level, p.u().id());
			}
		}
		if (campF != null) {
			for (ItemStack s : takings) {
				if (!s.isEmpty()) {
					Camps.deposit(level, campF, s);
				}
			}
		} else {
			spilled.addAll(takings);
		}
		if (!bring.isEmpty()) {
			List<Pending> all = new ArrayList<>(level.getAttachedOrElse(PENDING, List.of()));
			all.addAll(bring);
			level.setAttached(PENDING, List.copyOf(all));
		}
		String what = as != null ? as : rw == Role.MONSTER ? "mauled" : rl == Role.MONSTER ? "beasts_slain" : rw == Role.CAMP ? "ambush"
			: rl == Role.CAMP ? "bandits_hunted" : "border_clash";
		// (w1, w2) word of it goes out from here; someone of name dead is word of its own
		String word = RoadWord.fight(level, what, w, l, beast, at, count);
		// (n1) a named party that won takes its pick of the field and makes a name; one of them killed is word under their own name
		NamedParties.victory(level, w, l, rl, beast, spilled, at);
		String killers = rw == Role.MONSTER ? RoadWord.beasts(beast) : "";
		boolean namedDied = false;
		for (Aftermaths.Lost one : left) {
			if (one.fate().equals(Fate.KILLED.name()) && one.kind().startsWith("named:")) {
				namedDied |= NamedParties.killed(level, one.kind(), killers, at);
			}
		}
		for (Aftermaths.Lost one : namedDied ? List.<Aftermaths.Lost>of() : left) {
			if (one.fate().equals(Fate.KILLED.name()) && person(one.kind()) && !one.body().isEmpty()) {
				Entity dead = load(level, one.body());
				if (dead != null && (dead.hasCustomName() || McaCompat.isMca(dead))) {
					RoadWord.namedDead(level, CharacterNames.nameOf(dead).getString(), killers, at);
					break;
				}
			}
		}
		if (!left.isEmpty() || !spilled.isEmpty()) {
			Aftermaths.leave(level, at, left, spilled, cart, beast, w.by().kind(), now, word);
		}
		for (Part p : winners) {
			if (p.down().size() < p.people().size()) {
				p.fights().won(level, p.u().id());
			}
		}
		note(level, new Event(now, what, at, name(level.getServer(), w), w.side(), name(level.getServer(), l), l.side(), count));
		// (Andy's c3) realms' patrols coming to blows sour their realms; realms' people beating off bandits together warm them
		BoardLand.fought(level, what, sides(sa), ra, sides(sb), rb);
		fights++;
		fell += count;
		JaymosKingdoms.LOGGER.debug("[board] {} {} beat {} {} near {} {}: {} fell, {} records in it", w.by().kind(), w.id(), l.by().kind(), l.id(),
			at.getX(), at.getZ(), count, sa.size() + sb.size());
		List<String> keys = new ArrayList<>();
		for (Part p : sa) {
			keys.add(p.u().key());
		}
		for (Part p : sb) {
			keys.add(p.u().key());
		}
		return keys;
	}

	/** A record's name in a meeting: its board kind, and a band's own kind ({@code band:bandits}). */
	static String name(MinecraftServer server, Board.Unseen u) {
		if (u.by().kind().equals("band")) {
			Bands.Band b = Bands.bands(server).get(u.id());
			return "band:" + (b == null ? "" : b.kind());
		}
		return u.by().kind();
	}

	/** What becomes of one of the losers who fell (m3). */
	private static Fate fate(Role winner, Role loser, Board.Fallen f, RandomSource random) {
		if (loser == Role.MONSTER) {
			return Fate.KILLED;
		}
		return switch (winner) {
			case MONSTER -> Fate.KILLED;
			// (a beast or the dead aren't carried off in chains)
			case CAMP -> person(f.kind()) && random.nextFloat() < CAPTIVE ? Fate.CAPTIVE : Fate.DOWNED;
			case PATROL -> loser == Role.CAMP ? Fate.ARRESTED : Fate.DOWNED;
			default -> Fate.DOWNED;
		};
	}

	/** Whether one of {@code kind} is a person (not a beast or the dead walking, nor a pack animal). */
	static boolean person(String kind) {
		return switch (kind) {
			case "wolf", "cat", "zombie", "skeleton", Bands.PACK -> false;
			default -> true;
		};
	}

	// ---- friends (m4) ---------------------------------------------------------------------------------------------------

	private static void gather(ServerLevel level, Board.Unseen a, Role ra, Board.Unseen b, Role rb, BlockPos at, boolean spot) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		boolean aBand = a.by().kind().equals("band"), bBand = b.by().kind().equals("band");
		boolean dusk = Bands.evening(level);
		// (by day only those a good way along the road stop: Bands.wouldStop)
		boolean aStops = aBand && (dusk || Bands.wouldStop(level, a.id())), bStops = bBand && (dusk || Bands.wouldStop(level, b.id()));
		if (aStops && bStops || dusk || spot && (aStops || bStops)) {
			// a fire shared: bands stop together a while, and anyone met at dusk stops the night where they are; at a well, a
			// shrine, a crossroads fire (c4), a band stops a while with whoever it meets there
			long until = now + FIRE_LEAST + random.nextInt((int)FIRE_MORE + 1);
			boolean stopped = false;
			for (Board.Unseen u : List.of(a, b)) {
				if (u == a ? aStops : bStops) {
					stopped |= Bands.shareFire(level, u.id(), (u == a ? b : a).at(), dusk ? -1L : until);
				} else if (u.by().kind().equals("caravan") && dusk) {
					Caravans.restTheNight(level, Integer.parseInt(u.id()));
				}
			}
			// (only a stop made for it is a fire shared: not those already resting there)
			if (stopped) {
				note(level, new Event(now, "fire", at, name(server, a), a.side(), name(server, b), b.side(), 0));
				fires++;
			}
		}
		// a caravan does business with those it meets
		Board.Unseen caravan = ra == Role.CARAVAN ? a : rb == Role.CARAVAN ? b : null;
		Board.Unseen other = caravan == a ? b : a;
		if (caravan != null && other.by().kind().equals("band")) {
			Bands.Band band = Bands.bands(server).get(other.id());
			Bands.BandKind k = band == null ? null : band.kindOf();
			int id = Integer.parseInt(caravan.id());
			boolean done = false;
			if (k == Bands.BandKind.HUNTERS && band.load() > 0) {
				// hunters sell their game to the caravan, and are paid for it at home
				Map<String, Integer> game = Bands.game(level, band.load());
				if (Caravans.buy(level, id, game)) {
					Bands.put(server, band.load(0));
					pay(level, band.home(), band.load());
					done = true;
				}
			} else if (k == Bands.BandKind.ADVENTURERS || k == Bands.BandKind.NAMED || k == Bands.BandKind.MERCHANTS || k == Bands.BandKind.PILGRIMS || k == Bands.BandKind.PATROL) {
				// the caravan sells them provisions and goods, for coin to its home
				int sold = Caravans.sell(level, id, 1 + random.nextInt(SELL_MOST));
				if (sold > 0) {
					Caravans.Caravan c = Caravans.get(server, id);
					pay(level, c == null ? -1 : c.home(), sold);
					done = true;
				}
			}
			if (done) {
				note(level, new Event(now, "trade", at, name(server, caravan), caravan.side(), name(server, other), other.side(), 0));
				trades++;
			}
		}
		// (c4) at a well, a shrine or a crossroads fire, hunters sell their game to the band they share it with (paid at home)
		if (spot && aBand && bBand) {
			Bands.Band x = Bands.bands(server).get(a.id()), y = Bands.bands(server).get(b.id());
			Bands.Band hunters = x != null && x.kindOf() == Bands.BandKind.HUNTERS && x.load() > 0 ? x
				: y != null && y.kindOf() == Bands.BandKind.HUNTERS && y.load() > 0 ? y : null;
			Bands.Band buyer = hunters == x ? y : x;
			Bands.BandKind bk = buyer == null ? null : buyer.kindOf();
			if (hunters != null && bk != null && bk != Bands.BandKind.MONSTERS && bk != Bands.BandKind.BANDITS && bk != Bands.BandKind.HIGHWAYMEN && bk != Bands.BandKind.HUNTERS) {
				Bands.put(server, hunters.load(0));
				pay(level, hunters.home(), hunters.load());
				Board.Unseen h = hunters == x ? a : b, o = hunters == x ? b : a;
				note(level, new Event(now, "trade", at, name(server, h), h.side(), name(server, o), o.side(), 0));
				trades++;
			}
		}
	}

	/** Coin for {@code goods} goods sold (one for two) into faction {@code home}'s stores. */
	private static void pay(ServerLevel level, int home, int goods) {
		Faction f = home >= 0 ? Factions.get(level.getServer(), home) : null;
		if (f == null || f.fallen()) {
			return;
		}
		Map<String, Integer> coins = new HashMap<>();
		for (ItemStack s : Money.stacks(level.getServer(), f, Money.worth(Math.max(1, goods / 2)))) {
			coins.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
		}
		if (!coins.isEmpty()) {
			Caravans.deliver(level, f, coins);
		}
	}

	// ---- captives and crooks brought in (m3) ------------------------------------------------------------------------------

	/** Those waiting to be brought in, brought in where anyone is about to see it. */
	private static void bringIn(ServerLevel level, long now) {
		List<Pending> all = level.getAttachedOrElse(PENDING, List.of());
		if (all.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		List<Pending> next = new ArrayList<>();
		boolean changed = false;
		for (Pending p : all) {
			Faction to = Factions.get(server, p.to());
			if (to == null || to.fallen() || now - p.since() > PENDING_LONGEST) {
				changed = true;
				continue;
			}
			BlockPos spot = p.crook() ? to.seat() : campSpot(level, to);
			if (spot == null || !level.isPositionEntityTicking(spot)) {
				next.add(p);
				continue;
			}
			changed = true;
			try {
				if (p.crook()) {
					jail(level, p, to, spot);
				} else {
					chain(level, p, to, spot);
				}
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[board] one taken on the road couldn't be brought in to {}", to.name(), e);
			}
		}
		if (changed) {
			level.setAttached(PENDING, List.copyOf(next));
		}
	}

	private static @Nullable BlockPos campSpot(ServerLevel level, Faction camp) {
		Camps.CampData data = Camps.data(level.getServer(), camp.id());
		if (data == null || data.clearedAt() >= 0) {
			return null;
		}
		BlockPos cell = CampLayouts.captiveSpot(level, camp.id(), level.getRandom());
		return cell != null ? cell : data.center();
	}

	/** A bandit a patrol beat, put in its realm's cells for the next hearing. */
	private static void jail(ServerLevel level, Pending p, Faction realm, BlockPos seat) {
		Entity e = arrive(level, p, seat);
		if (e instanceof PathfinderMob crook) {
			Hearings.holdCrook(level, crook, realm, "robbing", 1, null, null);
		} else if (e != null) {
			e.discard();
		}
	}

	/** One the bandits carried off, in chains at their camp. */
	private static void chain(ServerLevel level, Pending p, Faction camp, BlockPos spot) {
		Faction home = p.home() >= 0 ? Factions.get(level.getServer(), p.home()) : null;
		Entity e = p.body().isEmpty() ? null : arrive(level, p, spot);
		if (e instanceof Villager v && home != null) {
			Captives.hold(level, v, home);
			return;
		}
		if (e != null) {
			// (one who can't be held as a captive is) taken as anyone from their home would be
			e.discard();
		}
		Captives.take(level, Construction.standable(level, spot, 2), home);
	}

	/** The one in {@code p} put in the world at {@code at}: their saved self, or one made for their name. */
	private static @Nullable Entity arrive(ServerLevel level, Pending p, BlockPos at) {
		BlockPos ground = Construction.standable(level, at, 2);
		if (p.body().isEmpty()) {
			return BandKits.make(level, p.home(), at, p.kind(), ground);
		}
		Entity e = load(level, p.body());
		if (e == null) {
			return null;
		}
		Aftermaths.unmark(e);
		e.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, e.getYRot(), e.getXRot());
		return level.addFreshEntity(e) ? e : null;
	}
}
