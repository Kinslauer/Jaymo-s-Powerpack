package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-25, after working a rope knot loose at a stake and running for a walled city): "getting captured and
 * escaping/ returning to your village or kingdom should allow you to tell them what happened and allow you the chance to
 * lead a raid on the camp." His picks, the telling half (the march and the fight are {@code CampRaids}' to come):
 * <ul>
 * <li>Getting loose from a camp's chains ({@link StoryHard#free}, a pearl out of them too) is remembered ({@link #TAKEN}):
 * the camp, its chief or captain, how many of the band you saw about it, who was still in chains there, and their kin.
 * Broken out by others ({@link StoryHard#rescued}) there's nothing left to tell. Any kind of camp counts (barbarian,
 * bandit, illager, goblin, orc, pirate); a cellar or a crypt isn't a camp (o1).</li>
 * <li>Home is the realm you're sworn to, anywhere that thinks well of you (friendly or better), and anywhere your MCA family
 * lives (t3). The first guard there who sees you hails you: "Where've you been?" ({@link TalkThreads}, the bubble); or you
 * tell any guard, ruler or lord yourself ("Tell what happened", a hail, {@link Hails.Act#TELL_TAKEN}), or from the talk
 * screen ({@link #ANSWER}) (t1, t2). In a village with no guards of its own any grown villager hears you out (r3).</li>
 * <li>Friendly or better believe you; the neutral want proof (the rope marks showing, fresh wounds, one who got out with
 * you standing there, or the chief's name); the hostile laugh you off (t4). Anywhere that isn't home believes you and
 * sends nobody, and points you to the notice board or a tavern's sellswords (r4).</li>
 * <li>Believed, a guard walks you to whoever can send men ({@link Audiences#request}); the ruler hears you out when you
 * stand before them and answers by temper (r1): men, one for every two of the band you counted, four to ten ({@link #men});
 * a warlord sends more, a paranoid ruler keeps half home, a realm at war sends what it can spare, a tyrant or a reveller
 * wants paying or a favour owed, a purist won't help one not of his blood. A village raises a levy of up to six and sends
 * word to its overlord (r3). News older than three days is old news: half the men (t5).</li>
 * <li>What they'll send is kept ({@link #OFFER}) and comes out to the gate ({@link CampRaids}), and the camp goes on your
 * journal's map ({@link #journal}).</li>
 * <li>Home again (t6): your MCA family come to you, relieved; townsfolk talk of it; kin of those still held beg you.</li>
 * </ul>
 */
public final class TakenHome {
	public static final String KIND = "taken_home";
	/** It matters more than what's owed you, less than a rescue's thanks ({@link RescueTalk#WEIGHT}). */
	static final int WEIGHT = 70;
	static final String KEY = "talk_thread.jaymoskingdoms.taken_home.";
	/** "I was taken" in MCA's talk menu: shown only where {@link #offered}. */
	public static final String ANSWER = "jaymoskingdoms_taken_home";
	/** (t5) Fresh news for this long after you got loose (game ticks: three days); after, old news and half the men. */
	static final long FRESH_TICKS = 24000L * 3;
	/** How long it's worth telling at all (ten days); a camp that's fallen has nothing left to tell of. */
	static final long KEEP_TICKS = 24000L * 10;
	/** (t3, t4) From here up a settlement thinks well of you ({@link Reputation#word}: friendly). */
	static final int FRIENDLY = 100;
	/** Round the camp: the band you saw about it, the captives in chains there. */
	static final double COUNT_RANGE = 48.0;
	/** (t2) A home guard this near who sees you hails you; a ruler this near hears you out. */
	static final double SPOT_RANGE = 12.0, RULER_RANGE = 6.0;
	/** Your MCA family who come to you; kin of those still held who beg you; one who got out with you, standing by. */
	static final double FAMILY_RANGE = 32.0, KIN_RANGE = 16.0, FELLOW_RANGE = 12.0;
	/** Within this of a realm's seat its guards are its to send. */
	static final double GUARD_RANGE = 160.0;
	/** (r2) One man for every two of the band, at least this many, at most that; with no count, this many. */
	static final int MEN_LEAST = 4, MEN_MOST = 10, MEN_UNCOUNTED = 6;
	/** (r1) A warlord sends this many more; (r3) a village's levy, at most. */
	static final int WARLORD_MORE = 3, LEVY_MOST = 6;
	/** (r1) A tyrant's or a reveller's price for his men: silver coins a man. */
	static final int COST_PER_MAN = 3;
	/** A hug is this close; how long one of your family keeps coming to you. */
	static final double HUG_CLOSE = 2.0;
	static final int HUG_TICKS = 20 * 20;
	static final int EVERY = 20;
	static final int LINES = 3;

	/**
	 * What {@code player} saw of camp {@code camp} before getting loose of its chains at {@code at} (game time {@code freed}):
	 * its name, its chief or captain ("" not known), the band counted about it, those still in chains (UUID → name) and their
	 * MCA kin (UUID → the captive's name). {@code told}: the settlements that have heard it out; {@code hailed}: where a
	 * guard has asked; {@code welcomed}: where home has had you back; {@code reported}: the home realm that believed it and
	 * will answer (-1); {@code answered}: the one that did (-1).
	 */
	record Taken(int camp, String place, String chief, BlockPos at, long freed, int fighters, Map<String, String> held,
		Map<String, String> kin, List<Integer> told, List<Integer> hailed, List<Integer> welcomed, int reported, int answered) {
		static final Codec<Taken> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Taken::camp),
				Codec.STRING.optionalFieldOf("place", "").forGetter(Taken::place),
				Codec.STRING.optionalFieldOf("chief", "").forGetter(Taken::chief),
				BlockPos.CODEC.fieldOf("at").forGetter(Taken::at),
				Codec.LONG.fieldOf("freed").forGetter(Taken::freed),
				Codec.INT.optionalFieldOf("fighters", 0).forGetter(Taken::fighters),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("held", Map.of()).forGetter(Taken::held),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("kin", Map.of()).forGetter(Taken::kin),
				Codec.INT.listOf().optionalFieldOf("told", List.of()).forGetter(Taken::told),
				Codec.INT.listOf().optionalFieldOf("hailed", List.of()).forGetter(Taken::hailed),
				Codec.INT.listOf().optionalFieldOf("welcomed", List.of()).forGetter(Taken::welcomed),
				Codec.INT.optionalFieldOf("reported", -1).forGetter(Taken::reported),
				Codec.INT.optionalFieldOf("answered", -1).forGetter(Taken::answered))
			.apply(i, Taken::new));

		Taken withTold(int f) {
			return new Taken(camp, place, chief, at, freed, fighters, held, kin, add(told, f), hailed, welcomed, reported, answered);
		}

		Taken withHailed(int f) {
			return new Taken(camp, place, chief, at, freed, fighters, held, kin, told, add(hailed, f), welcomed, reported, answered);
		}

		Taken withWelcomed(int f) {
			return new Taken(camp, place, chief, at, freed, fighters, held, kin, told, hailed, add(welcomed, f), reported, answered);
		}

		Taken withReported(int f) {
			return new Taken(camp, place, chief, at, freed, fighters, held, kin, told, hailed, welcomed, f, answered);
		}

		Taken withAnswered(int f) {
			return new Taken(camp, place, chief, at, freed, fighters, held, kin, told, hailed, welcomed, reported, f);
		}

		Taken withoutKin(String id) {
			Map<String, String> left = new HashMap<>(kin);
			left.remove(id);
			return new Taken(camp, place, chief, at, freed, fighters, held, Map.copyOf(left), told, hailed, welcomed, reported, answered);
		}

		private static List<Integer> add(List<Integer> list, int f) {
			if (list.contains(f)) {
				return list;
			}
			List<Integer> out = new ArrayList<>(list);
			out.add(f);
			return List.copyOf(out);
		}
	}

	/**
	 * What realm {@code realm} said it would send against camp {@code camp} (game time {@code made}): {@code men} of its
	 * guards, or for a village ({@code levy}) that many of its own raised; {@code aid}, the overlord a village sent word to
	 * (-1); {@code old}, told after the news was old. The camp, at {@code at}, is known to the realm from then on.
	 */
	public record Offer(int realm, int camp, BlockPos at, int men, boolean levy, int aid, long made, boolean old) {
		static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("realm").forGetter(Offer::realm),
				Codec.INT.fieldOf("camp").forGetter(Offer::camp),
				BlockPos.CODEC.fieldOf("at").forGetter(Offer::at),
				Codec.INT.fieldOf("men").forGetter(Offer::men),
				Codec.BOOL.optionalFieldOf("levy", false).forGetter(Offer::levy),
				Codec.INT.optionalFieldOf("aid", -1).forGetter(Offer::aid),
				Codec.LONG.fieldOf("made").forGetter(Offer::made),
				Codec.BOOL.optionalFieldOf("old", false).forGetter(Offer::old))
			.apply(i, Offer::new));
	}

	/** On a player: what they saw of the camp they last got loose from, while it's worth telling. Saved, kept through death. */
	static final AttachmentType<Taken> TAKEN = AttachmentRegistry.create(JaymosKingdoms.id("taken_home"),
		builder -> builder.persistent(Taken.CODEC).copyOnDeath());
	/** On a player: the men a realm said it would send against that camp. Saved, kept through death. */
	public static final AttachmentType<Offer> OFFER = AttachmentRegistry.create(JaymosKingdoms.id("raid_offer"),
		builder -> builder.persistent(Offer.CODEC).copyOnDeath());

	/**
	 * (Andy's camp raid pick a3) A raid on camp {@code camp} lost: a new one may be raised from game time {@code after}, with
	 * fewer men for each one lost ({@code tries}).
	 */
	record Retry(int camp, long after, int tries) {
		static final Codec<Retry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Retry::camp),
				Codec.LONG.fieldOf("after").forGetter(Retry::after),
				Codec.INT.fieldOf("tries").forGetter(Retry::tries))
			.apply(i, Retry::new));
	}

	static final AttachmentType<Retry> RETRY = AttachmentRegistry.create(JaymosKingdoms.id("raid_retry"),
		builder -> builder.persistent(Retry.CODEC).copyOnDeath());
	/** (a3) Three days before another raid can be raised on a camp that beat one. */
	static final long RETRY_TICKS = 24000L * 3;

	/** Who's hearing you out. */
	enum Mode {
		/** A guard: hears you, then takes you to whoever can send men. */
		GUARD,
		/** A ruler or lord: hears you and answers. */
		RULER,
		/** One of a village (its guard, or with none, any of its grown people): hears you, and the village answers then and there. */
		VILLAGE;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Player → the one of their family coming to them, and until when (server ticks). */
	private static final Map<UUID, Hug> HUGS = new HashMap<>();

	private record Hug(UUID who, int until) {
	}

	private TakenHome() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerTickEvents.END_SERVER_TICK.register(TakenHome::tick);
	}

	// ---- getting loose -------------------------------------------------------------------------------------------------

	/**
	 * ({@link StoryHard#free}, a pearl out too) {@code player} got loose of camp {@code camp}'s chains at {@code at}: what
	 * they saw of it is theirs to tell. Anything they had to tell of an earlier camp gives way to this.
	 */
	static void escaped(ServerPlayer player, int camp, BlockPos at) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, camp);
		if (f == null || f.fallen() || f.type() != FactionType.BARBARIAN) {
			return;
		}
		// (c1) the camp that lost them doubles its watch and keeps its other captives tighter
		CampWatch.lost(server, camp);
		Camps.CampData data = Camps.data(server, camp);
		BlockPos center = data != null ? data.center() : f.seat();
		AABB round = new AABB(center).inflate(COUNT_RANGE);
		int fighters = level.getEntitiesOfClass(Mob.class, round, m -> CampNights.ofCamp(m, camp)).size();
		Map<String, String> held = new LinkedHashMap<>();
		Map<String, String> kin = new HashMap<>();
		for (Villager v : level.getEntitiesOfClass(Villager.class, round, Captives::bound)) {
			String name = CharacterNames.nameOf(v).getString();
			held.put(v.getUUID().toString(), name);
			for (String[] k : McaCompat.family(v)) {
				kin.put(k[0], name);
			}
		}
		player.setAttached(TAKEN, new Taken(camp, f.name(), chief(server, level, f), center, level.getGameTime(), fighters, Map.copyOf(held),
			Map.copyOf(kin), List.of(), List.of(), List.of(), -1, -1));
	}

	/** Who leads camp {@code f}: its chief among the captains posted there, else its strongest captain there, else whoever's at its head; "" if nobody's known. */
	private static String chief(MinecraftServer server, ServerLevel level, Faction f) {
		Captains.Captain best = null;
		for (Captains.Captain c : Captains.all(server).values()) {
			if (c.fallen() || c.post() != f.id()) {
				continue;
			}
			if (best == null || c.chief() && !best.chief() || c.chief() == best.chief() && c.rank() > best.rank()) {
				best = c;
			}
		}
		if (best != null) {
			return best.name();
		}
		PathfinderMob head = Rulers.of(level, f);
		return head == null ? "" : CharacterNames.nameOf(head).getString();
	}

	/**
	 * {@code player} has camp {@code camp} still to tell of at home, or a realm's answer on it: a guard's "Which camp?"
	 * ({@link WoreTheRope}) leaves it to this.
	 */
	static boolean covers(ServerPlayer player, int camp) {
		Taken k = taken(player);
		return k != null && k.camp() == camp;
	}

	static @Nullable Taken taken(ServerPlayer player) {
		return player.getAttached(TAKEN);
	}

	// ---- who hears it --------------------------------------------------------------------------------------------------

	/**
	 * (t3) {@code f} is home to {@code player}: they're sworn to it, it thinks well of them (friendly or better), or their MCA
	 * family lives there.
	 */
	static boolean home(ServerPlayer player, @Nullable Faction f) {
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			return false;
		}
		if (f.members().containsKey(player.getUUID()) || Reputation.get(player, f.id()) >= FRIENDLY) {
			return true;
		}
		ServerLevel level = player.level();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(GUARD_RANGE / 2), v -> McaCompat.family(v, player))) {
			Faction theirs = Approaches.home(level, v);
			if (theirs != null && theirs.id() == f.id()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (t1, r3) The settlement {@code who} would hear an account for: a realm's guard, its ruler or lord; or, in a village with no
	 * guards of its own, any of its grown people. Null for anyone else.
	 */
	static @Nullable Faction listener(ServerLevel level, LivingEntity who) {
		if (!(who instanceof PathfinderMob mob) || !who.isAlive() || who.isBaby() || Downed.isDowned(who) || Captives.bound(who)) {
			return null;
		}
		MinecraftServer server = level.getServer();
		if (who instanceof Worker w && w.factionId() >= 0) {
			Faction f = Factions.get(server, w.factionId());
			if (f != null && !f.fallen() && f.type() != FactionType.BARBARIAN
				&& (Rulers.is(who) || guard(w))) {
				return f;
			}
		}
		Faction f = Approaches.home(level, mob);
		if (f == null) {
			return null;
		}
		if (McaCompat.isGuard(mob)) {
			return f;
		}
		return who instanceof Villager && f.type() == FactionType.VILLAGE && !guarded(level, f) ? f : null;
	}

	private static boolean guard(Worker w) {
		return w.role() == Folk.GUARD || w.role() == Folk.ARCHER || w.mob() instanceof Folk folk && folk.combatant() && !folk.leader();
	}

	/** A village has guards of its own to hear you out (its iron golems don't count: they don't talk). */
	private static boolean guarded(ServerLevel level, Faction f) {
		return !Workers.near(level, new AABB(f.seat()).inflate(GUARD_RANGE / 2), g -> g.isAlive() && g.factionId() == f.id() && guard(g)).isEmpty();
	}

	private static Mode mode(ServerLevel level, LivingEntity who, Faction f) {
		if (Rulers.is(who)) {
			return Mode.RULER;
		}
		return f.type() == FactionType.VILLAGE ? Mode.VILLAGE : Mode.GUARD;
	}

	/**
	 * ("Tell what happened", {@link Hails.Act#TELL_TAKEN}; "I was taken", {@link #ANSWER}) Whether {@code player} has an
	 * escape to tell {@code who}: they hear such things, and their settlement hasn't heard it yet (a ruler, or a village,
	 * that believed it and hasn't answered yet takes it up again, to answer).
	 */
	public static boolean offered(ServerPlayer player, LivingEntity who) {
		Taken k = taken(player);
		if (k == null || StoryHard.shackled(player) || TalkThreads.has(who, player, KIND)) {
			return false;
		}
		Faction f = listener(player.level(), who);
		if (f == null) {
			return false;
		}
		return !k.told().contains(f.id()) || k.reported() == f.id() && k.answered() < 0 && ready(player, k) && (Rulers.is(who) || f.type() == FactionType.VILLAGE);
	}

	/** (a3) No raid lost on {@code k}'s camp lately: it's been three days since, if one was. */
	private static boolean ready(ServerPlayer player, Taken k) {
		Retry r = player.getAttached(RETRY);
		return r == null || r.camp() != k.camp() || player.level().getGameTime() >= r.after();
	}

	/** (a3) How many raids on {@code k}'s camp {@code player} has lost. */
	private static int tries(ServerPlayer player, Taken k) {
		Retry r = player.getAttached(RETRY);
		return r == null || r.camp() != k.camp() ? 0 : r.tries();
	}

	/** (a3) Fewer men for each raid lost: half, then a quarter, never none. */
	static int fewer(int men, int tries) {
		return tries <= 0 || men <= 0 ? men : Math.max(1, men >> Math.min(tries, 4));
	}

	/**
	 * (a3, {@link CampRaids}) {@code player}'s raid on camp {@code camp} was lost: the realm may be asked again after
	 * {@link #RETRY_TICKS}, for fewer men, and what's known of it is kept that long at least.
	 */
	static void lost(ServerPlayer player, int camp) {
		Taken k = taken(player);
		if (k == null || k.camp() != camp) {
			return;
		}
		Retry was = player.getAttached(RETRY);
		int tries = was != null && was.camp() == camp ? was.tries() + 1 : 1;
		player.setAttached(RETRY, new Retry(camp, player.level().getGameTime() + RETRY_TICKS, tries));
		player.setAttached(TAKEN, k.withAnswered(-1));
	}

	/** ({@link Hails.Act#TELL_TAKEN}) {@code player} tells {@code mob} they were taken: they hear it out now. */
	static void tell(ServerLevel level, ServerPlayer player, Mob mob) {
		if (offered(player, mob) && start(player, mob, false)) {
			TalkThreads.bringUp(mob, player, null);
		}
	}

	/** ({@link #ANSWER}, MCA's talk menu) as {@link #tell}, on the talk screen: true if the talk carries on with it. */
	public static boolean tellInTalk(ServerPlayer player, LivingEntity villager) {
		return offered(player, villager) && start(player, villager, false) && McaCompat.threadOpening(villager, player);
	}

	/** {@code who} means to hear {@code player}'s account ({@code hailed}: they asked first, "Where've you been?"). */
	private static boolean start(ServerPlayer player, LivingEntity who, boolean hailed) {
		ServerLevel level = player.level();
		Faction f = listener(level, who);
		Taken k = taken(player);
		if (f == null || k == null) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, who, player, WEIGHT);
		if (t == null) {
			return false;
		}
		Mode mode = mode(level, who, f);
		t.data.put("realm", f.id());
		t.data.put("mode", mode);
		t.data.put("hailed", hailed);
		t.data.put("line", who.getRandom().nextInt(LINES));
		if (mode != Mode.GUARD && k.reported() == f.id()) {
			// (their guard believed it and brought you, or you're back for the answer: straight to what they'll do about it)
			t.step = mode == Mode.RULER ? "heard" : "answer";
		}
		return true;
	}

	// ---- watching for you coming home ------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Taken k = player.getAttached(TAKEN);
			if (k == null) {
				continue;
			}
			ServerLevel level = player.level();
			Faction camp = Factions.get(server, k.camp());
			Retry retry = player.getAttached(RETRY);
			long since = retry != null && retry.camp() == k.camp() ? Math.max(k.freed(), retry.after()) : k.freed();
			if (camp == null || camp.fallen() || level.getGameTime() - since > KEEP_TICKS) {
				// (the camp's gone, or it's long past telling)
				player.removeAttached(TAKEN);
				HUGS.remove(player.getUUID());
				continue;
			}
			if (!player.isAlive() || player.isSpectator() || StoryHard.shackled(player) || level != Factions.level(server)) {
				continue;
			}
			hug(level, player, tick);
			begged(level, player, k);
			Faction here = Factions.at(server, level, player.blockPosition());
			// (home is looked into only while there's something left to do there: it can mean a look round for your family)
			if (here != null && (!k.welcomed().contains(here.id()) || !k.told().contains(here.id()) && !k.hailed().contains(here.id()))
				&& home(player, here)) {
				k = welcome(level, player, k, here, tick);
				if (!k.told().contains(here.id()) && !k.hailed().contains(here.id())) {
					LivingEntity spotter = spotter(level, player, here);
					if (spotter != null && start(player, spotter, true)) {
						player.setAttached(TAKEN, k.withHailed(here.id()));
					}
				}
			}
			k = player.getAttached(TAKEN);
			if (k != null && k.reported() >= 0 && k.answered() < 0 && ready(player, k)) {
				Faction realm = Factions.get(server, k.reported());
				PathfinderMob ruler = realm == null ? null : Rulers.of(level, realm);
				if (ruler != null && ruler.distanceTo(player) <= RULER_RANGE && ruler.hasLineOfSight(player) && !ruler.isSleeping()
					&& TalkThreads.of(ruler, player) == null) {
					start(player, ruler, false);
				}
			}
		}
	}

	/** (t2) The first of {@code f}'s guards (in a guardless village, its grown people) to see {@code player} come home, or null. */
	private static @Nullable LivingEntity spotter(ServerLevel level, ServerPlayer player, Faction f) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(SPOT_RANGE))) {
			if (mob.getTarget() != null || TalkThreads.of(mob, player) != null || Conversations.busy(mob) || !mob.hasLineOfSight(player)) {
				continue;
			}
			Faction theirs = listener(level, mob);
			if (theirs == null || theirs.id() != f.id() || Rulers.is(mob)) {
				continue;
			}
			double d = mob.distanceToSqr(player);
			if (d < bestD) {
				bestD = d;
				best = mob;
			}
		}
		return best;
	}

	/** (t6) Home again, the first time since: your family who live there come to you. */
	private static Taken welcome(ServerLevel level, ServerPlayer player, Taken k, Faction f, int tick) {
		if (k.welcomed().contains(f.id())) {
			return k;
		}
		Villager nearest = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(FAMILY_RANGE),
			v -> v.isAlive() && !Captives.bound(v) && !Downed.isDowned(v) && McaCompat.family(v, player))) {
			double d = v.distanceToSqr(player);
			if (d < bestD) {
				bestD = d;
				nearest = v;
			}
		}
		Taken now = k.withWelcomed(f.id());
		player.setAttached(TAKEN, now);
		if (nearest != null) {
			HUGS.put(player.getUUID(), new Hug(nearest.getUUID(), tick + HUG_TICKS));
		}
		return now;
	}

	/** One of your family coming to you: once they're close, they hold you, glad you're back. */
	private static void hug(ServerLevel level, ServerPlayer player, int tick) {
		Hug h = HUGS.get(player.getUUID());
		if (h == null) {
			return;
		}
		if (!(level.getEntity(h.who()) instanceof Villager v) || !v.isAlive()) {
			HUGS.remove(player.getUUID());
			return;
		}
		if (tick > h.until()) {
			// (they couldn't get to you: they call it out instead)
			HUGS.remove(player.getUUID());
			if (v.distanceTo(player) <= FAMILY_RANGE) {
				Speech.sayTo(level, v, player, Component.translatable(KEY + "family." + v.getRandom().nextInt(LINES), Recollections.nameTo(player, v)), Speech.GOLD);
			}
			return;
		}
		if (v.distanceTo(player) > HUG_CLOSE) {
			v.getNavigation().moveTo(player, 0.7);
			return;
		}
		HUGS.remove(player.getUUID());
		v.getNavigation().stop();
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, v, player, Component.translatable(KEY + "family." + v.getRandom().nextInt(LINES), Recollections.nameTo(player, v)), Speech.GOLD);
		level.sendParticles(ParticleTypes.HEART, v.getX(), v.getEyeY() + 0.4, v.getZ(), 4, 0.4, 0.2, 0.4, 0.0);
	}

	/** (t6) Kin of those still in that camp's chains, near you: each begs you, once. */
	private static void begged(ServerLevel level, ServerPlayer player, Taken k) {
		if (k.kin().isEmpty()) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(KIN_RANGE),
			v -> v.isAlive() && !Captives.bound(v) && k.kin().containsKey(v.getUUID().toString()))) {
			if (!v.hasLineOfSight(player) || Conversations.busy(v)) {
				continue;
			}
			String id = v.getUUID().toString();
			String captive = k.kin().get(id);
			player.setAttached(TAKEN, k.withoutKin(id));
			v.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Speech.sayTo(level, v, player, Component.translatable(KEY + "kin." + v.getRandom().nextInt(LINES), Recollections.nameTo(player, v), captive, k.place()),
				Speech.WHITE);
			return;
		}
	}

	/** (t6) Word gets round: one of {@code f}'s people near the telling (not the one told) talks of it. */
	private static void gossip(ServerLevel level, ServerPlayer player, LivingEntity told, Taken k) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, told.getBoundingBox().inflate(SPOT_RANGE),
			v -> v != told && v.isAlive() && !v.isBaby() && !Captives.bound(v) && !Conversations.busy(v))) {
			Speech.say(level, v, Component.translatable(KEY + "gossip." + v.getRandom().nextInt(LINES), CharacterNames.nameOf(player), k.place()),
				Speech.WHITE, SPOT_RANGE);
			return;
		}
	}

	// ---- the answer ----------------------------------------------------------------------------------------------------

	/**
	 * (r1, r2, t5) How many men a realm sends against a camp of {@code fighters} counted: one for every two, {@link #MEN_LEAST}
	 * to {@link #MEN_MOST} ({@link #MEN_UNCOUNTED} with no count); a warlord sends {@link #WARLORD_MORE} more; a paranoid
	 * ruler keeps half home; at war, half (what it can spare); old news, half. Never under one.
	 */
	static int men(int fighters, boolean old, Tempers.@Nullable Temper temper, boolean atWar) {
		int men = fighters <= 0 ? MEN_UNCOUNTED : Mth.clamp((fighters + 1) / 2, MEN_LEAST, MEN_MOST);
		if (temper == Tempers.Temper.WARLORD) {
			men += WARLORD_MORE;
		}
		if (temper == Tempers.Temper.PARANOID) {
			men = (men + 1) / 2;
		}
		if (atWar) {
			men = (men + 1) / 2;
		}
		if (old) {
			men = (men + 1) / 2;
		}
		return Math.max(1, men);
	}

	/** (r3) A village's levy: its grown people round its seat who can be spared, at most {@link #LEVY_MOST}. */
	private static int levy(ServerLevel level, Faction f) {
		int grown = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(GUARD_RANGE / 2), v -> v.isAlive() && !v.isBaby() && !Captives.bound(v))) {
			Faction theirs = Approaches.home(level, v);
			if (theirs != null && theirs.id() == f.id()) {
				grown++;
			}
		}
		// (half stay to work the fields and mind the young)
		return Math.min(LEVY_MOST, grown / 2);
	}

	private static boolean old(ServerLevel level, Taken k) {
		return level.getGameTime() - k.freed() > FRESH_TICKS;
	}

	/** They'll send what they said: kept for the muster, the camp on your map, and it's answered. */
	private static void grant(TalkThreads.Thread t, ServerPlayer player, Faction f, int men, boolean levy, int aid) {
		Taken k = taken(player);
		if (k == null) {
			t.end(null);
			return;
		}
		ServerLevel level = player.level();
		boolean old = old(level, k);
		Offer offer = new Offer(f.id(), k.camp(), k.at(), men, levy, aid, level.getGameTime(), old);
		player.setAttached(OFFER, offer);
		// (they come out to the gate: CampRaids)
		CampRaids.begin(player, offer);
		player.setAttached(TAKEN, k.withAnswered(f.id()));
		t.end(line(t, player, (men <= 0 ? "send.word" : levy ? "send.levy" : "send.men") + "." + t.<Integer>get("line"), men, k.place()));
	}

	/** They won't help: answered (nothing will come of asking them again), with what's said, and where else to look (r4). */
	private static void refuse(TalkThreads.Thread t, ServerPlayer player, Faction f, String why) {
		Taken k = taken(player);
		if (k != null) {
			player.setAttached(TAKEN, k.withAnswered(f.id()));
		}
		t.end(line(t, player, why).copy().append(" ").append(line(t, player, "elsewhere")));
		// (r4) and paper to write it up for a notice board
		if (k != null) {
			RaidNotices.hand(player, k.camp());
		}
	}

	// ---- the talk ------------------------------------------------------------------------------------------------------

	private static Component line(TalkThreads.Thread t, ServerPlayer player, String key, Object... args) {
		Object[] all = new Object[args.length + 1];
		all[0] = Recollections.nameTo(player, t.who);
		System.arraycopy(args, 0, all, 1, args.length);
		return Dialects.trShared(t.who, KEY + key, all);
	}

	private static @Nullable Faction realm(TalkThreads.Thread t) {
		Integer id = t.get("realm");
		MinecraftServer server = t.who.level().getServer();
		return id == null || server == null ? null : Factions.get(server, id);
	}

	/** Who answers for {@code f}, as the guard would say it: their King, their Lady, their elder. */
	private static Component title(ServerLevel level, Faction f) {
		if (f.type() == FactionType.VILLAGE) {
			return Component.translatable(KEY + "elder");
		}
		PathfinderMob ruler = Rulers.of(level, f);
		int role = ruler != null ? Rulers.role(ruler) : f.type() == FactionType.FIEFDOM ? Folk.LORD : Folk.KING;
		return Rulers.title(level.getServer(), f, role, Rulers.queen(f));
	}

	/** Your account, as you give it: where, which way and how far, how many, who's still there. */
	private static Object[] account(ServerPlayer player, Taken k) {
		Vec3 from = player.position();
		Vec3 to = Vec3.atCenterOf(k.at());
		double blocks = Math.sqrt(from.distanceToSqr(to.x, from.y, to.z));
		Component far = blocks <= Directions.FAR ? Directions.distance(blocks)
			: Component.translatable("directions.jaymoskingdoms.dist.paces", Math.round(blocks / 50.0) * 50);
		Component count = k.fighters() <= 0 ? Component.translatable(KEY + "count.none") : Component.translatable(KEY + "count", k.fighters());
		Component held;
		if (k.held().isEmpty()) {
			held = Component.translatable(KEY + "held.none");
		} else {
			List<String> names = new ArrayList<>(k.held().values());
			String list = names.size() == 1 ? names.getFirst() : String.join(", ", names.subList(0, names.size() - 1)) + " & " + names.getLast();
			held = Component.translatable(names.size() == 1 ? KEY + "held.one" : KEY + "held.many", list);
		}
		return new Object[] {k.place(), Directions.heading(from, to), far, count, held};
	}

	/** One who got out of that camp with {@code player}, standing by (following them home, or once in its chains and loose now), or null. */
	private static @Nullable Villager fellow(ServerPlayer player, Taken k) {
		for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(FELLOW_RANGE),
			v -> v.isAlive() && !Captives.bound(v) && (Captives.rescuedBy(v, player) || k.held().containsKey(v.getUUID().toString())))) {
			return v;
		}
		return null;
	}

	/** Fresh hurts: well short of whole. */
	private static boolean hurt(ServerPlayer player) {
		return player.getHealth() < player.getMaxHealth() * 0.75F;
	}

	/** (t4) What comes of telling it: believed, asked for proof, or laughed off. */
	private static void judge(TalkThreads.Thread t, ServerPlayer player) {
		Faction f = realm(t);
		if (f == null) {
			t.end(null);
			return;
		}
		int rep = Reputation.get(player, f.id());
		if (rep <= Reputation.HOSTILE) {
			told(player, f);
			t.end(line(t, player, "laugh." + t.<Integer>get("line")));
			// (r4) not believed: you can still write it up for a notice board
			Taken k = taken(player);
			if (k != null) {
				RaidNotices.hand(player, k.camp());
			}
		} else if (f.members().containsKey(player.getUUID()) || rep >= FRIENDLY) {
			believed(t, player, f, null);
		} else {
			t.go("proof");
		}
	}

	private static void told(ServerPlayer player, Faction f) {
		Taken k = taken(player);
		if (k != null) {
			player.setAttached(TAKEN, k.withTold(f.id()));
		}
	}

	/** They believe it ({@code lead}: what they say first, if anything). Home sends word on; anywhere else wishes you well. */
	private static void believed(TalkThreads.Thread t, ServerPlayer player, Faction f, @Nullable Component lead) {
		told(player, f);
		Taken k = taken(player);
		if (k != null) {
			gossip(player.level(), player, t.who, k);
		}
		Mode mode = t.get("mode");
		if (!home(player, f)) {
			Component last = line(t, player, "stranger." + t.<Integer>get("line")).copy().append(" ").append(line(t, player, "elsewhere"));
			t.end(lead == null ? last : lead.copy().append(" ").append(last));
			if (k != null) {
				RaidNotices.hand(player, k.camp());
			}
			return;
		}
		if (k != null) {
			// (theirs to answer now: asked again, or walked off on, it's taken up where it stopped)
			player.setAttached(TAKEN, taken(player).withReported(f.id()));
		}
		if (mode == Mode.GUARD) {
			String step = f.leader().isPresent() ? "escort" : "answer";
			if (lead != null) {
				t.go(step, lead);
			} else {
				t.go(step);
			}
		} else if (lead != null) {
			t.go("answer", lead);
		} else {
			t.go("answer");
		}
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			Taken k = taken(player);
			Faction f = realm(t);
			if (k == null || f == null || f.fallen()) {
				return null;
			}
			int n = t.<Integer>get("line") == null ? 0 : t.<Integer>get("line");
			Mode mode = t.get("mode");
			ServerLevel level = player.level();
			return switch (t.step) {
				case "start" -> t.is("hailed")
					? TalkThreads.Step.of(line(t, player, "where." + n),
						TalkThreads.Answer.of(KEY + "a.taken", x -> x.go("listen")),
						TalkThreads.Answer.of(KEY + "a.not_now", x -> x.end(line(x, player, "not_now." + n))))
					: listen(t, player, k, mode, n);
				case "listen" -> listen(t, player, k, mode, n);
				case "proof" -> proof(t, player, k, n);
				case "escort" -> {
					TalkThreads.Answer self = TalkThreads.Answer.of(KEY + "a.go_myself", x -> x.end(line(x, player, "go_yourself." + n, title(level, f))));
					if (!Audiences.canAsk(t.who)) {
						// (one who can't leave his post, or isn't the kind to lead you in: he sends word, you go)
						yield TalkThreads.Step.of(line(t, player, "escort.post." + n, title(level, f)), self);
					}
					yield TalkThreads.Step.of(line(t, player, "escort." + n, title(level, f)),
						TalkThreads.Answer.of(KEY + "a.take_me", x -> {
							x.end(null);
							if (x.who instanceof PathfinderMob guard) {
								Audiences.request(player, guard);
							}
						}), self);
				}
				case "heard" -> TalkThreads.Step.of(line(t, player, "heard." + n, k.place()),
					TalkThreads.Answer.of(KEY + "a.its_true", x -> x.go("answer")));
				case "answer" -> answer(t, player, k, f, mode, n);
				default -> null;
			};
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public boolean chases(TalkThreads.Thread t) {
			// (a guard who's asked where you've been wants an answer)
			return t.is("hailed") && "start".equals(t.step);
		}
	}

	/** They hear you out: your account, or never mind. */
	private static TalkThreads.Step listen(TalkThreads.Thread t, ServerPlayer player, Taken k, Mode mode, int n) {
		return TalkThreads.Step.of(line(t, player, "listen." + mode.key() + "." + n),
			TalkThreads.Answer.of(KEY + "a.tell", x -> judge(x, player), account(player, k)),
			TalkThreads.Answer.of(KEY + "a.never_mind", x -> x.end(line(x, player, "never_mind." + n))));
	}

	/** (t4) They want proof: what you can show or name, each tried once, or that's all you have. */
	private static TalkThreads.Step proof(TalkThreads.Thread t, ServerPlayer player, Taken k, int n) {
		List<TalkThreads.Answer> answers = new ArrayList<>();
		Faction f = realm(t);
		if (!t.is("looked")) {
			answers.add(TalkThreads.Answer.of(KEY + "a.look", x -> {
				x.data.put("looked", true);
				if (f != null && (RopeMarks.shows(player) || hurt(player))) {
					believed(x, player, f, line(x, player, RopeMarks.shows(player) ? "proof.marks" : "proof.wounds"));
				} else {
					x.go("proof", line(x, player, "proof.nothing"));
				}
			}));
		}
		Villager fellow = fellow(player, k);
		if (fellow != null && !t.is("asked")) {
			Component name = CharacterNames.nameOf(fellow);
			answers.add(TalkThreads.Answer.of(KEY + "a.fellow", x -> {
				x.data.put("asked", true);
				if (f != null && fellow.isAlive()) {
					Speech.say(player.level(), fellow, Component.translatable(KEY + "fellow." + fellow.getRandom().nextInt(LINES), k.place()), Speech.WHITE, SPOT_RANGE);
					believed(x, player, f, line(x, player, "proof.fellow", name));
				} else {
					x.go("proof");
				}
			}, name));
		}
		if (!k.chief().isEmpty() && !t.is("named")) {
			answers.add(TalkThreads.Answer.of(KEY + "a.chief", x -> {
				x.data.put("named", true);
				if (f != null) {
					believed(x, player, f, line(x, player, "proof.chief", k.chief()));
				}
			}, k.chief()));
		}
		answers.add(TalkThreads.Answer.of(KEY + "a.thats_all", x -> {
			x.end(line(x, player, "unconvinced." + n));
			// (r4) not believed: you can still write it up for a notice board
			RaidNotices.hand(player, k.camp());
		}));
		String doubt = t.is("looked") || t.is("asked") || t.is("named") ? "doubt.still" : "doubt." + n;
		return new TalkThreads.Step(line(t, player, doubt), List.of(), List.copyOf(answers));
	}

	/** (r1, r3, t5) What they'll do about it: men, a levy, a price, or no. */
	private static TalkThreads.Step answer(TalkThreads.Thread t, ServerPlayer player, Taken k, Faction f, @Nullable Mode mode, int n) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		boolean old = old(level, k);
		List<Component> more = old ? List.of(line(t, player, "old_news")) : List.of();
		if (Purists.outsider(f, player)) {
			// (a purist won't spend his blood on yours)
			return TalkThreads.Step.of(line(t, player, "refuse.purist." + n),
				TalkThreads.Answer.of(KEY + "a.so_be_it", x -> refuse(x, player, f, "refuse.purist.end")));
		}
		if (mode == Mode.VILLAGE || f.type() == FactionType.VILLAGE) {
			int guards = Rulers.guards(level, f, new AABB(f.seat()).inflate(GUARD_RANGE / 2));
			if (guards > 0) {
				// (a village with guards of its own sends them, as a realm would; it sends word to its overlord all the same)
				int sent = fewer(Math.min(men(k.fighters(), old, null, false), guards), tries(player, k));
				Faction lord = f.overlord() >= 0 ? Factions.get(server, f.overlord()) : null;
				int help = lord != null && !lord.fallen() ? lord.id() : -1;
				return TalkThreads.Step.of(line(t, player, "grant.plain." + n, sent, k.place()), more,
					TalkThreads.Answer.of(KEY + "a.lead", x -> grant(x, player, f, sent, false, help)),
					TalkThreads.Answer.of(KEY + "a.thanks", x -> grant(x, player, f, sent, false, help)));
			}
			int levy = fewer(old ? (levy(level, f) + 1) / 2 : levy(level, f), tries(player, k));
			Faction over = f.overlord() >= 0 ? Factions.get(server, f.overlord()) : null;
			int aid = over != null && !over.fallen() ? over.id() : -1;
			if (levy <= 0 && aid < 0) {
				return TalkThreads.Step.of(line(t, player, "village.nobody." + n),
					TalkThreads.Answer.of(KEY + "a.so_be_it", x -> refuse(x, player, f, "village.nobody.end")));
			}
			if (levy <= 0) {
				// (nobody here can fight, but word goes to their overlord)
				return TalkThreads.Step.of(line(t, player, "village.word_only." + n, k.place(), over.name()),
					TalkThreads.Answer.of(KEY + "a.thanks", x -> grant(x, player, f, 0, true, aid)));
			}
			Component words = aid >= 0 ? line(t, player, "village.word." + n, levy, k.place(), over.name()) : line(t, player, "village." + n, levy, k.place());
			return TalkThreads.Step.of(words, more,
				TalkThreads.Answer.of(KEY + "a.lead", x -> grant(x, player, f, levy, true, aid)),
				TalkThreads.Answer.of(KEY + "a.thanks", x -> grant(x, player, f, levy, true, aid)));
		}
		Tempers.Temper temper = Tempers.of(f);
		boolean war = !Wars.warsOf(server, f.id()).isEmpty();
		int men = fewer(Math.min(men(k.fighters(), old, temper, war), Rulers.guards(level, f, new AABB(f.seat()).inflate(GUARD_RANGE))), tries(player, k));
		if (men <= 0) {
			return TalkThreads.Step.of(line(t, player, "none." + n),
				TalkThreads.Answer.of(KEY + "a.so_be_it", x -> refuse(x, player, f, "none.end")));
		}
		String why = war ? "war" : temper == null ? "plain" : temper.key();
		if (temper == Tempers.Temper.TYRANT || temper == Tempers.Temper.REVELER) {
			int cost = men * COST_PER_MAN;
			Component price = Money.text(f, Money.worth(cost));
			return TalkThreads.Step.of(line(t, player, "price." + temper.key() + "." + n, men, price),
				TalkThreads.Answer.of(KEY + "a.pay", x -> {
					if (player.isCreative() || Money.charge(player, f, Money.worth(cost))) {
						Factions.update(server, f.id(), r -> r.withTreasury(r.treasury() + cost));
						grant(x, player, f, men, false, -1);
					} else {
						x.go("answer", line(x, player, "cant_pay"));
					}
				}, price),
				TalkThreads.Answer.of(KEY + "a.owe", x -> {
					Captives.indebt(player, f);
					grant(x, player, f, men, false, -1);
				}),
				TalkThreads.Answer.of(KEY + "a.keep_them", x -> refuse(x, player, f, "price.refused")));
		}
		return TalkThreads.Step.of(line(t, player, "grant." + why + "." + n, men, k.place()), more,
			TalkThreads.Answer.of(KEY + "a.lead", x -> grant(x, player, f, men, false, -1)),
			TalkThreads.Answer.of(KEY + "a.thanks", x -> grant(x, player, f, men, false, -1)));
	}

	// ---- the journal ---------------------------------------------------------------------------------------------------

	/** (The journal) the camp that held you, while it's worth telling: where it lies (marked on the map), and how the telling stands. */
	static List<Journal.Entry> journal(ServerPlayer player) {
		Taken k = taken(player);
		if (k == null) {
			return List.of();
		}
		MinecraftServer server = player.level().getServer();
		Object[] said = account(player, k);
		Component text = Component.translatable("journal.jaymoskingdoms.taken_home.text", k.place(), said[3], said[4]);
		Offer o = player.getAttached(OFFER);
		Component objective;
		if (o != null && o.camp() == k.camp() && k.answered() == o.realm() && o.men() <= 0 && o.aid() >= 0) {
			Faction realm = Factions.get(server, o.realm());
			Faction aid = Factions.get(server, o.aid());
			objective = Component.translatable("journal.jaymoskingdoms.taken_home.objective.aid", realm == null ? "" : realm.name(), aid == null ? "" : aid.name());
		} else if (o != null && o.camp() == k.camp() && k.answered() == o.realm()) {
			Faction realm = Factions.get(server, o.realm());
			objective = Component.translatable(o.levy() ? "journal.jaymoskingdoms.taken_home.objective.levy" : "journal.jaymoskingdoms.taken_home.objective.men",
				realm == null ? "" : realm.name(), o.men());
		} else if (k.reported() >= 0 && k.answered() < 0) {
			Faction realm = Factions.get(server, k.reported());
			objective = Component.translatable("journal.jaymoskingdoms.taken_home.objective.ruler", realm == null ? "" : realm.name());
		} else {
			objective = Component.translatable("journal.jaymoskingdoms.taken_home.objective.tell");
		}
		return List.of(new Journal.Entry(false, false, Component.translatable("journal.jaymoskingdoms.taken_home.title", k.place()),
			Component.translatable("journal.jaymoskingdoms.taken_home.giver"), text, objective, Optional.of(k.at())));
	}
}
