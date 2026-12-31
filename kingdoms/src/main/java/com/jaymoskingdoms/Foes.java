package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.PeopleLedger.Tie;
import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Anyone can become your foe (Andy's "Foes for every NPC" picks a1 to a10 and b1 to b5, 2026-12-23, after enRAGE's
 * strangers who keep a grudge and Perpetuity's rivals made of the ones who got away: their ideas, our own code and words).
 * It all sits on a person's tie to a player in the {@link PeopleLedger}.
 * <ul>
 * <li><b>The grudge</b> (a1): what you do to someone, or what they see you do, adds to it ({@link #WEIGH}), and kindness
 * takes it down. Each kind counts once a day.</li>
 * <li><b>The breaking point</b> (a2) is their temperament's ({@link #breaking}): low for the spiteful, hotheaded and proud,
 * high for the kind, timid and devout. Under it, each day they may let a little go ({@link #letGo}).</li>
 * <li><b>Three steps</b> (a3): Resentful (fists), Vengeful (a blade, and their bow if they carry one), Murderous (they
 * mean to kill, and finish you if they down you). A step lasts until the grudge drops, or they're beaten twice at it.</li>
 * <li><b>How they come</b> (a4): the hotheaded walk up and start it, the proud send a challenge by letter and have it cried,
 * the spiteful wait until you're alone at night or lying downed, the timid and greedy pay for a blade ({@link Assassins}).
 * Kin and friends who see it may join.</li>
 * <li><b>Words first</b> (a5): most stop in front of you and say it. Greet, defuse, apologise or stand down on the hail wheel
 * and they may back off; antagonize or draw a weapon and it starts.</li>
 * <li><b>Masks</b> (a6): one who only saw the mask holds it against the mask ({@link Recollections#key}), until you take it
 * off in front of them ({@link #unmasked}).</li>
 * <li><b>Word of a death</b> (a7): the kin and friends of someone you killed hear of it within hours or days
 * ({@link #word}), and by temperament some come for you at once.</li>
 * <li><b>The law</b> (a8): a foe who strikes first where a guard sees it is taken for assault, and your blows back are
 * self-defence ({@link SelfDefence}).</li>
 * <li><b>Ladders</b> (a10): townsfolk stay personal foes; an outlaw or one of a camp's side who kills you as a foe rises onto
 * that side's ladder ({@link Captains#riseFrom}).</li>
 * <li><b>Rivals</b> (b1, b2): one who beats you, or gets away from you twice, or once after you questioned them, you both
 * drew blood, you'd wounded them three times, you broke a truce with them or they saw a friend die.</li>
 * <li><b>Back stronger</b> (b3): up to three times a rival comes back with more health and better arms, and with the
 * answer to what beat them (a shield, a bow, proof against fire or spells), limping or scarred.</li>
 * <li><b>Nicknames</b> (b4) from how it went, said when they face you and shown on the People page.</li>
 * <li><b>Quiet meetings</b> (b5): now and then a rival only stares, says a line and walks off.</li>
 * </ul>
 * Cost: every {@link #SCAN} ticks, the people within {@link #NEAR} blocks of each player are looked up in the ledger (a map
 * read each); nothing is done for people nobody is near. The fights and stand-offs are kept in memory only.
 */
public final class Foes {
	// ---- tuning ----
	/** The steps of a foe's hate (a3). */
	public static final int RESENTFUL = 1, VENGEFUL = 2, MURDEROUS = 3;
	/** The most a grudge holds. */
	static final int MOST = 99;
	/** How often people near players are looked at (ticks), and how near (blocks). */
	static final int SCAN = 40;
	static final double NEAR = 20.0;
	/** A foe comes for the same player at most once in this long, and any foe for one player this often (ticks). */
	static final long COME_GAP = 24000L, PLAYER_GAP = 20L * 180;
	/** After backing off, they leave you be this long (ticks: two days). */
	static final long BACKED_GAP = 48000L;
	/** How many start with words (a5: "many"). */
	static final float WORDS_CHANCE = 0.7F;
	/** A stand-off: how long they wait for your answer (ticks), and how near they come to say it (blocks). */
	static final int STAND_TICKS = 20 * 14;
	static final double STAND_REACH = 5.0;
	/** A fight is over this long after its last blow (ticks); past this far from you they've got away (blocks). */
	static final int FIGHT_OVER = 20 * 20;
	static final double AWAY = 24.0;
	/** Beaten: under this share of their health when it ends, or put down. Twice at a step and the step is done. */
	static final float BEATEN_SHARE = 0.4F;
	static final int BEATEN_TWICE = 2;
	/** Kin and friends within this far who see it may join, this often; a friend is a neighbour who thinks this well of them. */
	static final double JOIN_RANGE = 12.0;
	static final float JOIN_CHANCE = 0.4F;
	static final int FRIEND_REGARD = 50;
	/** A guard within this far who sees a foe strike first takes him (a8). */
	static final double GUARD_SEES = 16.0;
	/** A Murderous foe by a downed player finishes them after this long (ticks), within this far (blocks). */
	static final int FINISH_TICKS = 20 * 4;
	static final double FINISH_REACH = 3.5;
	/** A rival comes back stronger at most this often (b3), with this much more health each time. */
	static final int RETURNS = 3;
	static final double RETURN_HEALTH = 6.0;
	/** A limp slows them this much. */
	static final double LIMP = -0.15;
	/** A quiet meeting (b5): its chance each look, once a day. */
	static final float QUIET_CHANCE = 0.15F;
	/** How many lines each thing they say has. */
	static final int LINES = 3;
	/** Word of a death (a7) reaches kin this many days on at most (seen: sooner), and is kept this long for one not yet found. */
	static final int WORD_DAYS = 3, WORD_KEPT = 14;
	/** Wounded this often, one escape makes a rival (b1). */
	static final int WOUNDED_THRICE = 3;

	/** What a tie remembers of the fights (bits of {@link Tie#marks}). */
	static final int QUESTIONED = 1, BOTH_BLED = 2, BROKE_TRUCE = 4, FRIEND_DIED = 8, SCAR = 16, LIMPS = 32, SHIELD = 64, BOW = 128, FIREPROOF = 256,
		WARDED = 512, CHALLENGED = 1024, HIRED = 2048, TRUCE = 4096, DOWNED_YOU = 8192, OWES = 16384;

	/** Dealings of ours (not memories of theirs): what the People page calls them is in the lang. */
	public static final String DOWNED = "downed", HOGTIED = "hogtied", PET_HURT = "pet_hurt", PET_KILLED = "pet_killed", HOME_ROBBED = "home_robbed",
		JAILED = "jailed", TRUCE_BROKEN = "broke_truce", DEFILED = "defiled", FRIEND_HURT = "friend_hurt", FRIEND_KILLED = "friend_killed",
		UNMASKED = "unmasked", GREETED = "greeted", DEFUSED = "defused", RESPECTS = "respects", PAID = "paid", ESCAPED = "escaped",
		BACKED = "backed_off", HEARD_DEATH = "heard_death", TRUCE_MADE = "truce", WATCHED = "watched", OWES_YOU = "owes_you", HEARD_OF = "heard_of",
		PURSE = "purse_taken", DESERTED = "deserted", WROTE_PEACE = "wrote_peace", WROTE_THREAT = "wrote_threat", WROTE_COIN = "wrote_coin",
		SHAMED = "shamed";
	/** One who's leaving their side for good (Questioning's f3): gone this long after they turn to go (ticks), from within this far (blocks). */
	static final int LEAVES_AFTER = 200;
	static final double LEAVES_WITH = 24.0;
	private static final Map<UUID, Long> LEAVING = new HashMap<>();

	/** What each dealing adds to (or takes from) the grudge, the first time it happens in a day (a1). */
	static final Map<String, Integer> WEIGH = Map.ofEntries(
		// slights and wrongs
		Map.entry("rude", 2), Map.entry("lied", 2), Map.entry("rebuffed", 1), Map.entry("threatened", 3), Map.entry("struck", 4),
		Map.entry("beat_you", 2), Map.entry("crime", 1), Map.entry("robbed", 5), Map.entry("killed_kin", 12), Map.entry("quest_failed", 2),
		Map.entry("threw", 5), Map.entry("questioned", 5), Map.entry("accused", 3), Map.entry("broke_word", 5), Map.entry("cut_down", 3),
		Map.entry("set_guard_on", 3), Map.entry("saw_turned", 2), Map.entry(DOWNED, 5), Map.entry(HOGTIED, 6), Map.entry(PET_HURT, 4),
		Map.entry(PET_KILLED, 8), Map.entry(HOME_ROBBED, 5), Map.entry(JAILED, 8), Map.entry(TRUCE_BROKEN, 8), Map.entry(DEFILED, 6),
		Map.entry(FRIEND_HURT, 3), Map.entry(FRIEND_KILLED, 8), Map.entry(HEARD_DEATH, 12), Map.entry(PURSE, 3), Map.entry(WROTE_THREAT, 2),
		Map.entry(SHAMED, 8),
		// kindness
		Map.entry("gift", -3), Map.entry("fed", -3), Map.entry("kind", -1), Map.entry("chatted", -1), Map.entry("hugged", -1),
		Map.entry("played", -1), Map.entry("saved", -8), Map.entry("mended", -3), Map.entry("freed", -6), Map.entry("home", -6),
		Map.entry("returned_kin", -6), Map.entry("quest_done", -3), Map.entry("apologised", -4), Map.entry("aired", -3),
		Map.entry("thanked", -1), Map.entry("carried", -4), Map.entry("got_up", -4), Map.entry("tended", -3), Map.entry("shielded", -4),
		Map.entry("kept_word", -3), Map.entry("cured_blight", -8), Map.entry("confessed", -2), Map.entry("paid_off", -2),
		Map.entry(GREETED, -1), Map.entry(DEFUSED, -2), Map.entry(RESPECTS, -4), Map.entry(PAID, -6), Map.entry(BACKED, -3),
		Map.entry(WROTE_PEACE, -3), Map.entry(WROTE_COIN, -6));

	/** How a foe comes for you (a4). */
	enum Way {
		/** Walks up and starts it. */
		WALK_UP,
		/** Sends a challenge first, then comes the day after. */
		CHALLENGE,
		/** Waits until you're alone at night, or lying downed. */
		AMBUSH,
		/** Pays for a blade and keeps away. */
		HIRE,
		/** Comes to say it, and that's all, unless you start it. */
		WORDS
	}

	/** What beat them in a fight, for what they bring next time (b3). */
	enum Cause {
		MELEE, RANGED, FIRE, MAGIC
	}

	/** A fight between one person and one player, while it lasts. */
	private static final class Fight {
		final UUID player;
		long last;
		boolean theyBled, youBled, down, friendDied, theirs, firstBlow, won;
		long finishAt;
		final EnumMap<Cause, Float> by = new EnumMap<>(Cause.class);

		Fight(UUID player, long now) {
			this.player = player;
			this.last = now;
		}
	}

	/** A stand-off: who they've stopped in front of, until when, and whether they've said it yet. */
	private static final class Stand {
		final UUID player;
		long until;
		boolean said;
		final Way way;

		Stand(UUID player, long until, Way way) {
			this.player = player;
			this.until = until;
			this.way = way;
		}
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
	private static final Map<UUID, Stand> STANDS = new HashMap<>();
	/** Person → when they may next come for anyone (game time); player → when any foe may next come for them. */
	private static final Map<UUID, Long> NEXT = new HashMap<>(), PLAYER_NEXT = new HashMap<>();
	/** Person → the player they just backed off from, and until when a truce can be offered them (game time). */
	private static final Map<UUID, Map<UUID, Long>> BACKED_OFF = new HashMap<>();
	/** Person → the day they last only stared (b5). */
	private static final Map<UUID, Long> STARED = new HashMap<>();

	private static final net.minecraft.resources.Identifier RETURN_ID = JaymosKingdoms.id("rival_return"), LIMP_ID = JaymosKingdoms.id("rival_limp");
	private static final String RETURNED_TAG = "jk_rival_back_";

	private Foes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Foes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FIGHTS.clear();
			STANDS.clear();
			NEXT.clear();
			PLAYER_NEXT.clear();
			BACKED_OFF.clear();
			STARED.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (blocked || taken <= 0.0F || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			long now = level.getGameTime();
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity npc && Recollections.rememberer(npc)) {
				Fight f = FIGHTS.computeIfAbsent(npc.getUUID(), k -> new Fight(player.getUUID(), now));
				if (f.player.equals(player.getUUID())) {
					if (!f.theyBled && !f.youBled && f.theirs && !f.firstBlow) {
						f.firstBlow = true;
						struckFirst(level, npc, player);
					}
					f.youBled = true;
					f.last = now;
				}
			} else if (source.getEntity() instanceof ServerPlayer player && Recollections.rememberer(entity) && entity != player) {
				Fight f = FIGHTS.computeIfAbsent(entity.getUUID(), k -> new Fight(player.getUUID(), now));
				if (f.player.equals(player.getUUID())) {
					f.theyBled = true;
					f.last = now;
					f.by.merge(cause(source), taken, Float::sum);
				}
				Stand stand = STANDS.remove(entity.getUUID());
				if (stand != null && entity instanceof Mob mob) {
					// (you struck first: it's on, and it's yours)
					begin(level, mob, player, false);
				}
				Truces.struck(level, entity, player);
				FoeHabits.ambushed(level, entity, player);
				petOrFriend(level, entity, player, false);
			} else if (players(source.getEntity()) instanceof ServerPlayer player && entity instanceof OwnableEntity pet && !(entity instanceof ServerPlayer)) {
				owner(level, pet, player, PET_HURT);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			ServerPlayer killer = players(source.getEntity());
			if (killer != null && entity instanceof OwnableEntity pet) {
				owner(level, pet, killer, PET_KILLED);
			}
			if (Recollections.rememberer(entity)) {
				FIGHTS.remove(entity.getUUID());
				STANDS.remove(entity.getUUID());
				if (killer != null) {
					petOrFriend(level, entity, killer, true);
					word(level, entity, killer);
				}
			}
		});
	}

	private static @Nullable ServerPlayer players(@Nullable Entity by) {
		if (by instanceof ServerPlayer p) {
			return p;
		}
		return by instanceof OwnableEntity own && own.getOwner() instanceof ServerPlayer p ? p : null;
	}

	private static Cause cause(DamageSource source) {
		if (source.is(DamageTypeTags.IS_FIRE)) {
			return Cause.FIRE;
		}
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			return Cause.RANGED;
		}
		return source.is(DamageTypeTags.WITCH_RESISTANT_TO) || source.is(DamageTypeTags.BYPASSES_ARMOR) ? Cause.MAGIC : Cause.MELEE;
	}

	// ---- the grudge (a1, a2, a3) ----------------------------------------------------------------------------------------

	/** The grudge at which {@code t} turns on you (a2); the next step at twice it, the last at three times. */
	static int breaking(@Nullable Temperament t) {
		if (t == null) {
			return 14;
		}
		return switch (t) {
			case SPITEFUL, HOTHEADED -> 8;
			case PROUD -> 10;
			case SUSPICIOUS -> 12;
			case GREEDY, GLOOMY, BRAVE -> 14;
			case DUTIFUL -> 16;
			case CHEERFUL -> 18;
			case DEVOUT, TIMID -> 20;
			case KINDHEARTED -> 22;
		};
	}

	/** How likely {@code t} is to let a point of a grudge go each day, while it's under their breaking point (a2). */
	static float forgiving(@Nullable Temperament t) {
		if (t == null) {
			return 0.3F;
		}
		return switch (t) {
			case SPITEFUL -> 0.05F;
			case PROUD, SUSPICIOUS -> 0.15F;
			case HOTHEADED, GREEDY, GLOOMY -> 0.25F;
			case BRAVE, DUTIFUL -> 0.35F;
			case TIMID -> 0.4F;
			case DEVOUT -> 0.5F;
			case CHEERFUL -> 0.6F;
			case KINDHEARTED -> 0.7F;
		};
	}

	static @Nullable Temperament temper(Person p) {
		return p.temper().isEmpty() ? null : Temperament.byKey(p.temper().toLowerCase(java.util.Locale.ROOT));
	}

	/** The step a grudge of {@code grudge} puts someone at whose breaking point is {@code breaking}. */
	static int step(int grudge, int breaking) {
		return Math.min(MURDEROUS, grudge / Math.max(1, breaking));
	}

	/**
	 * (From {@link PeopleLedger#dealt}) {@code who} has just had {@code kind} from {@code player}: their grudge moves by what
	 * it weighs (not {@code again} the same day), and their step with it.
	 */
	static Tie judge(LivingEntity who, ServerPlayer player, String kind, Tie t, boolean again) {
		int by = again ? 0 : WEIGH.getOrDefault(kind, 0);
		Tie out = t;
		if (kind.equals("questioned")) {
			out = out.marked(QUESTIONED);
		}
		if (by == 0 && out == t) {
			return t;
		}
		return weighed(out, by, breaking(Temperaments.of(who)));
	}

	/** {@code t} with {@code by} more grudge, and the step that goes with it. */
	static Tie weighed(Tie t, int by, int breaking) {
		int grudge = Math.clamp(t.grudge() + by, 0, MOST);
		int step = step(grudge, breaking);
		Tie out = t.withGrudge(grudge);
		return step == t.step() ? out : out.withFoe(step, 0, out.returns(), out.marks(), out.nick());
	}

	/** (The daily pass) Those in {@code p} with a grudge under their breaking point may let a point go today (a2). */
	static Person letGo(Person p, long today) {
		Temperament temper = temper(p);
		float chance = forgiving(temper);
		Person out = p;
		for (Map.Entry<UUID, Tie> e : p.ties().entrySet()) {
			Tie t = e.getValue();
			if (t.grudge() <= 0 || t.step() > 0 || t.has(TRUCE)) {
				continue;
			}
			// (the same answer whoever asks that day, with nothing kept)
			long roll = Math.floorMod((e.getKey().getLeastSignificantBits() ^ today * 0x9E3779B97F4A7C15L) >>> 7, 1000L);
			if (roll < chance * 1000.0F) {
				out = out.withTie(e.getKey(), t.withGrudge(t.grudge() - 1));
			}
		}
		return out;
	}

	/** {@code who} has something more against (or for) {@code player}: a dealing of ours ({@link #WEIGH}). A row is made for it. */
	public static void wronged(LivingEntity who, ServerPlayer player, String kind) {
		PeopleLedger.dealt(who, player, kind);
	}

	/** {@code who} thinks a little better of {@code player} for {@code kind}, if they've a tie at all (no row is made for a greeting). */
	static void eased(LivingEntity who, ServerPlayer player, String kind) {
		if (PeopleLedger.tie(who, player) != null) {
			PeopleLedger.dealt(who, player, kind);
		}
	}

	/** How far {@code who}'s hate of {@code player} has gone (0: none). */
	static int step(LivingEntity who, ServerPlayer player) {
		Tie t = PeopleLedger.tie(who, player);
		return t == null ? 0 : t.step();
	}

	/** Whether {@code who} is a foe of {@code player}'s by a grudge of their own. */
	static boolean is(LivingEntity who, ServerPlayer player) {
		return step(who, player) > 0;
	}

	// ---- pets, friends, home (a1) -------------------------------------------------------------------------------------

	private static void owner(ServerLevel level, OwnableEntity pet, ServerPlayer player, String kind) {
		if (pet.getOwner() instanceof LivingEntity owner && owner != player && Recollections.rememberer(owner) && owner.isAlive()) {
			wronged(owner, player, kind);
		}
	}

	/** {@code victim} was hurt or killed by {@code player}: the friends near who see it hold it against them (kin have their own memory of it). */
	private static void petOrFriend(ServerLevel level, LivingEntity victim, ServerPlayer player, boolean killed) {
		if (!(victim instanceof Villager dead)) {
			return;
		}
		long now = level.getGameTime();
		for (Villager v : level.getEntitiesOfClass(Villager.class, victim.getBoundingBox().inflate(JOIN_RANGE), v -> v.isAlive() && v != victim && !v.isBaby())) {
			if (McaCompat.kin(v, dead) != McaCompat.STRANGERS || Neighbours.regard(v, dead) < FRIEND_REGARD || !v.hasLineOfSight(victim)) {
				continue;
			}
			wronged(v, player, killed ? FRIEND_KILLED : FRIEND_HURT);
			if (killed) {
				Fight f = FIGHTS.get(v.getUUID());
				if (f != null && f.player.equals(player.getUUID())) {
					f.friendDied = true;
					f.last = now;
				}
			}
		}
	}

	/** (From {@link Theft}) {@code player} stole from a home in {@code f}: whoever lives nearest holds it against them, if they saw. */
	static void homeRobbed(ServerLevel level, ServerPlayer player, net.minecraft.core.BlockPos pos) {
		Villager nearest = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(pos).inflate(10.0), v -> v.isAlive() && !v.isBaby())) {
			if (v.hasLineOfSight(player) && (nearest == null || v.distanceToSqr(player) < nearest.distanceToSqr(player))) {
				nearest = v;
			}
		}
		if (nearest != null) {
			wronged(nearest, player, HOME_ROBBED);
		}
	}

	// ---- the scan -------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN != 0) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			long now = level.getGameTime();
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR), m -> m.isAlive() && Recollections.rememberer(m))) {
				Person p = ledger.person(mob.getUUID());
				if (p == null) {
					continue;
				}
				Tie t = p.ties().get(Recollections.key(player, mob));
				if (t == null) {
					continue;
				}
				if (p.is(PeopleLedger.RIVAL)) {
					strengthen(mob, t);
				}
				FoeHabits.seen(level, player, mob, p);
				if (t.step() > 0 || p.is(PeopleLedger.RIVAL)) {
					look(level, player, mob, p, t, now);
				}
			}
		}
		long now = server.overworld().getGameTime();
		stands(server, now);
		fights(server, ledger, now);
		if (!LEAVING.isEmpty()) {
			leaving(server, now);
		}
		if (server.getTickCount() % 1200 == 0) {
			NEXT.values().removeIf(at -> at < now);
			PLAYER_NEXT.values().removeIf(at -> at < now);
			BACKED_OFF.values().removeIf(m -> {
				m.values().removeIf(at -> at < now);
				return m.isEmpty();
			});
			Words.deliver(server, ledger);
		}
	}

	private static boolean busy(Mob mob, ServerPlayer player) {
		return mob.isBaby() || mob.isSleeping() || Downed.isDowned(mob) || STANDS.containsKey(mob.getUUID()) || FIGHTS.containsKey(mob.getUUID())
			|| Retaliation.brawling(mob) || Comrades.target(mob) != null || Approaches.talking(mob) || mob.isPassenger() || CaptorTalk.holds(player, mob);
	}

	/** A foe or a rival is near {@code player}: do they come, wait, or only stare? */
	private static void look(ServerLevel level, ServerPlayer player, Mob mob, Person p, Tie t, long now) {
		if (t.has(TRUCE) || Hails.truce(mob, player) || busy(mob, player) || !mob.hasLineOfSight(player)) {
			return;
		}
		RandomSource random = level.getRandom();
		long today = Deeds.today(level.getServer());
		if (t.step() <= 0) {
			// (a rival who's let it go for now: a quiet meeting, b5)
			quiet(level, player, mob, t, today, random);
			return;
		}
		if (NEXT.getOrDefault(mob.getUUID(), 0L) > now || PLAYER_NEXT.getOrDefault(player.getUUID(), 0L) > now) {
			if (p.is(PeopleLedger.RIVAL)) {
				quiet(level, player, mob, t, today, random);
			}
			return;
		}
		Temperament temper = Temperaments.of(mob);
		Way way = way(temper);
		boolean down = Downed.isDowned(player);
		if (down && way != Way.AMBUSH && t.step() < MURDEROUS) {
			// (only the spiteful and the murderous set on someone already down)
			return;
		}
		if (PowersCompat.inCombat(player) && !down) {
			return;
		}
		switch (way) {
			case HIRE -> {
				if (!t.has(HIRED)) {
					mark(level, mob, player, HIRED);
					Assassins.laidOn(player, "grudge");
					NEXT.put(mob.getUUID(), now + COME_GAP);
				}
				return;
			}
			case CHALLENGE -> {
				if (!t.has(CHALLENGED)) {
					challenge(level, player, mob, t);
					NEXT.put(mob.getUUID(), now + COME_GAP);
					return;
				}
			}
			case AMBUSH -> {
				if (!down && !(Approaches.night(level) && alone(level, player, mob))) {
					return;
				}
				NEXT.put(mob.getUUID(), now + COME_GAP);
				PLAYER_NEXT.put(player.getUUID(), now + PLAYER_GAP);
				begin(level, mob, player, true);
				return;
			}
			default -> {
			}
		}
		NEXT.put(mob.getUUID(), now + COME_GAP);
		PLAYER_NEXT.put(player.getUUID(), now + PLAYER_GAP);
		if (way == Way.WORDS || way == Way.CHALLENGE || random.nextFloat() < WORDS_CHANCE) {
			STANDS.put(mob.getUUID(), new Stand(player.getUUID(), now + STAND_TICKS * 2L, way));
			Approaches.walk(mob, player);
		} else {
			say(level, player, mob, "start." + t.step(), t);
			begin(level, mob, player, true);
		}
	}

	/** How {@code t} comes for someone (a4). */
	static Way way(@Nullable Temperament t) {
		if (t == null) {
			return Way.WALK_UP;
		}
		return switch (t) {
			case HOTHEADED, BRAVE, GLOOMY -> Way.WALK_UP;
			case PROUD, DUTIFUL, DEVOUT -> Way.CHALLENGE;
			case SPITEFUL, SUSPICIOUS -> Way.AMBUSH;
			case TIMID, GREEDY -> Way.HIRE;
			case KINDHEARTED, CHEERFUL -> Way.WORDS;
		};
	}

	/** Nobody else about: no other player, villager or folk within sight of {@code player} but {@code mob}. */
	private static boolean alone(ServerLevel level, ServerPlayer player, Mob mob) {
		return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(JOIN_RANGE),
			e -> e != player && e != mob && e.isAlive() && (e instanceof ServerPlayer || Recollections.rememberer(e)) && e.hasLineOfSight(player)).isEmpty();
	}

	private static void mark(ServerLevel level, LivingEntity who, ServerPlayer player, int mark) {
		PeopleLedger.get(level.getServer()).change(who.getUUID(), Recollections.key(player, who), t -> t.marked(mark));
	}

	/** (a4) The proud send word first: a letter by the post, and the town's crier has it too. They come the day after. */
	private static void challenge(ServerLevel level, ServerPlayer player, Mob mob, Tie t) {
		mark(level, mob, player, CHALLENGED);
		Component name = Component.literal(mob.getName().getString());
		Faction home = Approaches.home(level, mob);
		Component where = Component.literal(home == null ? mob.blockPosition().getX() + ", " + mob.blockPosition().getZ() : home.name());
		List<Component> lines = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			lines.add(Component.translatable("foe.jaymoskingdoms.challenge." + Math.min(t.step(), MURDEROUS) + "." + i, name, where));
		}
		Post.letter(player, name, lines, new net.minecraft.nbt.CompoundTag());
		if (home != null && Identities.maskedAs(player) == null) {
			TownCrier.town(level, home, "challenge", name, Post.nameOf(player));
		}
	}

	// ---- words first (a5) -----------------------------------------------------------------------------------------------

	private static void stands(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Stand>> it = STANDS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Stand> e = it.next();
			Stand s = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(s.player);
			Entity found = player == null ? null : ((ServerLevel)player.level()).getEntity(e.getKey());
			if (!(found instanceof Mob mob) || !mob.isAlive() || player == null || !player.isAlive() || mob.distanceTo(player) > NEAR * 1.5 || now > s.until) {
				it.remove();
				if (found instanceof Mob mob && mob.isAlive() && player != null && player.isAlive() && now > s.until && s.said) {
					// (no answer: those who came to fight start it; those who came only to say it go)
					ServerLevel level = (ServerLevel)player.level();
					if (s.way == Way.WORDS) {
						Hails.settle(mob, player);
					} else {
						begin(level, mob, player, true);
					}
				}
				continue;
			}
			ServerLevel level = (ServerLevel)player.level();
			mob.getLookControl().setLookAt(player);
			if (!s.said) {
				if (mob.distanceTo(player) <= STAND_REACH) {
					s.said = true;
					s.until = now + STAND_TICKS;
					mob.getNavigation().stop();
					Tie t = PeopleLedger.tie(mob, player);
					say(level, player, mob, "confront." + (t == null ? RESENTFUL : Math.max(RESENTFUL, t.step())), t);
					// (tense enough that the wheel offers to defuse it)
					Hails.nudge(mob, player, Hails.TENSE + 1.0F);
				} else {
					Approaches.walk(mob, player);
				}
			} else if (BladeClash.armed(player) && PowersCompat.fightingStance(player)) {
				// (a weapon drawn on them: that's an answer)
				it.remove();
				say(level, player, mob, "drawn", null);
				begin(level, mob, player, true);
			}
		}
	}

	/**
	 * (From {@link Hails#fromMenu}) {@code player} said {@code act} to {@code mob}. If they're in a stand-off it's the answer:
	 * true, and Hails does no more. Otherwise a greeting or an apology takes a little off a grudge, and Hails goes on.
	 */
	static boolean answer(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		Stand s = STANDS.get(mob.getUUID());
		if (s == null || !s.player.equals(player.getUUID()) || !s.said) {
			if (act == Hails.Act.GREET) {
				eased(mob, player, GREETED);
			} else if (act == Hails.Act.SAY_SORRY) {
				eased(mob, player, DEFUSED);
			}
			return false;
		}
		float base = switch (act) {
			case GREET, WAVE -> 0.25F;
			case DEFUSE -> 0.45F;
			case APOLOGISE, SAY_SORRY -> 0.6F;
			case STAND_DOWN -> 0.3F;
			case ANTAGONIZE, MOCK, RUDE_GESTURE, LAUGH -> -1.0F;
			default -> Float.NaN;
		};
		if (Float.isNaN(base)) {
			return false;
		}
		STANDS.remove(mob.getUUID());
		Tie t = PeopleLedger.tie(mob, player);
		int step = t == null ? RESENTFUL : Math.max(RESENTFUL, t.step());
		if (base < 0.0F) {
			say(level, player, mob, "start." + step, t);
			begin(level, mob, player, true);
			return true;
		}
		Temperament temper = Temperaments.of(mob);
		// (stand down is a threat: it works by how much they fear you)
		float fear = Math.max(0, Opinions.fright(mob, player)) / (float)Opinions.MOST;
		float chance = (base + (act == Hails.Act.STAND_DOWN ? fear * 0.6F : fear * 0.2F)) * yielding(temper) - 0.1F * (step - 1);
		if (level.getRandom().nextFloat() < chance) {
			say(level, player, mob, "back_off", t);
			eased(mob, player, act == Hails.Act.APOLOGISE || act == Hails.Act.SAY_SORRY ? "apologised" : BACKED);
			long now = level.getGameTime();
			NEXT.put(mob.getUUID(), now + BACKED_GAP);
			BACKED_OFF.computeIfAbsent(mob.getUUID(), k -> new HashMap<>()).put(player.getUUID(), now + 20L * 90);
			Hails.settle(mob, player);
		} else if (s.way == Way.WORDS) {
			say(level, player, mob, "unmoved", t);
			Hails.settle(mob, player);
		} else {
			say(level, player, mob, "start." + step, t);
			begin(level, mob, player, true);
		}
		return true;
	}

	/** How readily {@code t} backs off when answered well (a5). */
	static float yielding(@Nullable Temperament t) {
		if (t == null) {
			return 1.0F;
		}
		return switch (t) {
			case TIMID -> 1.4F;
			case KINDHEARTED -> 1.3F;
			case CHEERFUL -> 1.2F;
			case DEVOUT -> 1.1F;
			case DUTIFUL, GLOOMY, GREEDY -> 1.0F;
			case BRAVE, SUSPICIOUS -> 0.8F;
			case PROUD -> 0.6F;
			case HOTHEADED -> 0.5F;
			case SPITEFUL -> 0.4F;
		};
	}

	/** Whether {@code mob} has just backed off from {@code player}, so a truce can be offered ({@link Truces}). */
	static boolean backedOff(Mob mob, ServerPlayer player) {
		Map<UUID, Long> from = BACKED_OFF.get(mob.getUUID());
		Long until = from == null ? null : from.get(player.getUUID());
		return until != null && until > mob.level().getGameTime();
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob mob, String key, @Nullable Tie t) {
		Component nick = t == null || t.nick().isEmpty() ? null : nick(t.nick());
		Component line = Component.translatable("foe.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES));
		// (b4: a rival's byname is said when they face you)
		Speech.sayTo(level, mob, player, nick == null || !key.startsWith("confront") ? line
			: Component.translatable("foe.jaymoskingdoms.named", line, Component.literal(mob.getName().getString()), nick), Speech.RED);
	}

	// ---- the fight (a3, a4, a8) -----------------------------------------------------------------------------------------

	/** {@code mob} goes for {@code player}, as their step has it; {@code theirs}: they started it (a8). */
	private static void begin(ServerLevel level, Mob mob, ServerPlayer player, boolean theirs) {
		long now = level.getGameTime();
		Tie t = PeopleLedger.tie(mob, player);
		int step = t == null ? RESENTFUL : Math.max(RESENTFUL, t.step());
		Fight f = FIGHTS.computeIfAbsent(mob.getUUID(), k -> new Fight(player.getUUID(), now));
		f.last = now;
		f.theirs = theirs;
		if (step == RESENTFUL && Retaliation.provoked(player, level, mob)) {
			// (fists: Retaliation's brawl, one on one, no crime of yours)
		} else {
			if (step >= VENGEFUL) {
				arm(mob);
			}
			mob.setAggressive(true);
			Comrades.aim(mob, player);
		}
		if (!theirs) {
			return;
		}
		// (kin and friends who see it may join, a4)
		if (mob instanceof Villager me) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, mob.getBoundingBox().inflate(JOIN_RANGE),
				v -> v.isAlive() && v != mob && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !Downed.isGuard(v))) {
				boolean close = McaCompat.kin(v, me) != McaCompat.STRANGERS || Neighbours.regard(v, me) >= FRIEND_REGARD;
				if (!close || !v.hasLineOfSight(player) || level.getRandom().nextFloat() >= JOIN_CHANCE * Temperaments.escalation(v)) {
					continue;
				}
				if (step == RESENTFUL) {
					Retaliation.provoked(player, level, v);
				} else {
					Comrades.aim(v, player);
				}
			}
		}
	}

	/** A blade for one with nothing in hand (their bow, if they carry one, stays). */
	private static void arm(Mob mob) {
		if (!BladeClash.armed(mob) && !mob.getMainHandItem().is(Items.BOW) && !mob.getMainHandItem().is(Items.CROSSBOW)) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
	}

	/** (a8) A foe struck first: a guard who sees it takes him for assault, and says so. */
	private static void struckFirst(ServerLevel level, LivingEntity foe, ServerPlayer player) {
		if (!(foe instanceof Villager crook)) {
			return;
		}
		Faction law = Theft.lawAt(level, foe.blockPosition());
		if (law == null || Theft.wanted(player, law.id())) {
			return;
		}
		for (LivingEntity guard : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(GUARD_SEES),
			g -> g.isAlive() && g != foe && Downed.isGuard(g) && !Downed.isDowned(g) && g.hasLineOfSight(foe))) {
			if (Arrests.arrest(level, crook, law, "assault")) {
				Speech.say(level, guard, Component.translatable("foe.jaymoskingdoms.guard." + level.getRandom().nextInt(LINES),
					Component.literal(CharacterNames.nameOf(foe).getString())), Speech.YELLOW, 16.0);
				// (taken: it's over between them for now)
				FIGHTS.remove(foe.getUUID());
			}
			return;
		}
	}

	private static void fights(MinecraftServer server, PeopleLedger ledger, long now) {
		for (Iterator<Map.Entry<UUID, Fight>> it = FIGHTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Fight> e = it.next();
			Fight f = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(f.player);
			if (player == null) {
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel)player.level();
			Entity found = level.getEntity(e.getKey());
			LivingEntity mob = found instanceof LivingEntity l && l.isAlive() ? l : null;
			UUID key = mob != null ? Recollections.key(player, mob) : Recollections.life(player);
			if (mob != null) {
				if (Downed.isDowned(mob)) {
					if (!f.down) {
						f.down = true;
						wronged(mob, player, DOWNED);
					}
				}
				if (Downed.isDowned(player) || !player.isAlive()) {
					if (f.youBled && !f.won) {
						f.won = true;
						won(level, ledger, mob, player, key);
					}
					Tie t = PeopleLedger.tie(mob, player);
					if (t != null && t.step() >= MURDEROUS && player.isAlive() && mob instanceof Mob killer && mob.distanceTo(player) <= FINISH_REACH) {
						// (a3: the murderous finish it)
						if (f.finishAt == 0L) {
							f.finishAt = now + FINISH_TICKS;
							Speech.say(level, mob, Component.translatable("foe.jaymoskingdoms.finish." + level.getRandom().nextInt(LINES)), Speech.RED, 12.0);
						} else if (now >= f.finishAt) {
							PowersCompat.executeBy(level, player, killer);
							it.remove();
							continue;
						}
					}
					f.last = Math.max(f.last, now - FIGHT_OVER + SCAN * 2L);
				}
			}
			if (now - f.last < FIGHT_OVER) {
				continue;
			}
			it.remove();
			over(level, ledger, e.getKey(), mob, player, key, f);
		}
	}

	/**
	 * (Questioning's f3) {@code who}, scared and let go by {@code player}, leaves their side for good, and a kinsman (else a
	 * friend) of the same camp who's near goes with them. Captains don't: they've too much to lose.
	 */
	static void deserts(LivingEntity who, ServerPlayer player) {
		String ladder = Rivals.of(who);
		if (!(who.level() instanceof ServerLevel level) || Captains.is(who) || ladder == null || !Rivals.side(ladder).camps) {
			return;
		}
		LivingEntity with = null;
		int best = -1;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, who.getBoundingBox().inflate(LEAVES_WITH),
			x -> x != who && x.isAlive() && !Captains.is(x) && !Downed.isDowned(x) && ladder.equals(Rivals.of(x)))) {
			int close = who instanceof Villager a && e instanceof Villager b ? McaCompat.kin(a, b) : McaCompat.STRANGERS;
			if (close > best) {
				best = close;
				with = e;
			}
		}
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		PeopleLedger.dealt(who, player, DESERTED);
		PeopleLedger.get(server).news(Deeds.today(server), who.getUUID(), CharacterNames.nameOf(who).getString(), "deserted", Rivals.name(ladder).getString());
		Speech.sayTo(level, who, player, Component.translatable("foe.jaymoskingdoms.desert." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		LEAVING.put(who.getUUID(), now + LEAVES_AFTER);
		if (with != null) {
			LEAVING.put(with.getUUID(), now + LEAVES_AFTER);
			Speech.say(level, with, Component.translatable("foe.jaymoskingdoms.desert.with." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(who)), Speech.WHITE, 16.0);
		}
	}

	/** Those leaving their side walk off from whoever is near, and are gone when their time is up (or at once, out of anyone's sight). */
	private static void leaving(MinecraftServer server, long now) {
		for (java.util.Iterator<Map.Entry<UUID, Long>> it = LEAVING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			Entity body = null;
			for (ServerLevel level : server.getAllLevels()) {
				body = level.getEntity(e.getKey());
				if (body != null) {
					break;
				}
			}
			if (!(body instanceof Mob mob) || !mob.isAlive()) {
				it.remove();
				continue;
			}
			net.minecraft.world.entity.player.Player near = mob.level().getNearestPlayer(mob, 32.0);
			if (now >= e.getValue() || near == null) {
				if (mob.level() instanceof ServerLevel level) {
					level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, mob.getX(), mob.getY() + 1.0, mob.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
				}
				McaCompat.vanish(mob);
				it.remove();
			} else if (!Downed.isDowned(mob)) {
				net.minecraft.world.phys.Vec3 away = mob.position().subtract(near.position()).normalize().scale(16.0);
				mob.getNavigation().moveTo(mob.getX() + away.x, mob.getY(), mob.getZ() + away.z, 1.2);
			}
		}
	}

	/** They put {@code player} down (or killed them): that's beating you (b1), and one of a camp's side rises for it (a10). */
	private static void won(ServerLevel level, PeopleLedger ledger, LivingEntity mob, ServerPlayer player, UUID key) {
		PeopleLedger.dealt(mob, player, PeopleLedger.BEAT_BY);
		Faction here = Factions.at(level.getServer(), level, player.blockPosition());
		String place = here == null ? "" : here.name();
		ledger.change(mob.getUUID(), key, t -> t.marked(DOWNED_YOU).withFoe(t.step(), 0, t.returns(), t.marks() | DOWNED_YOU,
			t.nick().isEmpty() || !t.nick().startsWith("downed_you") ? "downed_you|" + place : t.nick()));
		rival(level, ledger, mob.getUUID(), key, mob);
		if (mob instanceof PathfinderMob body && !Captains.is(mob)) {
			String ladder = Rivals.of(mob);
			if (ladder != null) {
				Captains.riseFrom(level, ladder, body);
				if (Captains.is(mob)) {
					ledger.news(Deeds.today(level.getServer()), mob.getUUID(), mob.getName().getString(), "rose", Rivals.name(ladder).getString());
				}
			}
		}
	}

	/** A fight has gone quiet: were they beaten, and did they get away (b2)? */
	private static void over(ServerLevel level, PeopleLedger ledger, UUID id, @Nullable LivingEntity mob, ServerPlayer player, UUID key, Fight f) {
		Person p = ledger.person(id);
		Tie t = p == null ? null : p.ties().get(key);
		if (t == null || p.dead() || !f.theyBled) {
			return;
		}
		boolean beaten = f.down || mob != null && mob.getHealth() <= mob.getMaxHealth() * BEATEN_SHARE;
		// (got away: alive and unfinished, out of your sight or reach; put down and left to be carried off counts)
		boolean away = mob == null || mob.distanceTo(player) > AWAY || !mob.hasLineOfSight(player) || f.down && !Downed.isDowned(mob);
		Cause most = null;
		for (Map.Entry<Cause, Float> c : f.by.entrySet()) {
			if (most == null || c.getValue() > f.by.get(most)) {
				most = c.getKey();
			}
		}
		int answer = most == null ? 0 : switch (most) {
			case MELEE -> SHIELD;
			case RANGED -> BOW;
			case FIRE -> FIREPROOF;
			case MAGIC -> WARDED;
		};
		int breaking = breaking(temper(p));
		boolean hates = t.grudge() > 0;
		ledger.change(id, key, was -> {
			Tie out = was;
			if (f.youBled) {
				out = out.marked(BOTH_BLED);
			}
			if (f.friendDied) {
				out = out.marked(FRIEND_DIED);
			}
			if (beaten) {
				int times = out.beaten() + 1;
				int marks = out.marks() | answer | (f.down ? LIMPS : SCAR);
				if (times >= BEATEN_TWICE && out.step() > 0) {
					// (a3: beaten twice at a step, the step is done)
					int grudge = Math.max(0, out.step() * breaking - 1);
					out = out.withGrudge(grudge).withFoe(step(grudge, breaking), 0, out.returns(), marks, out.nick());
				} else {
					out = out.withFoe(out.step(), times, out.returns(), marks, out.nick());
				}
			}
			if (away && hates) {
				out = out.withCounts(out.grudge(), out.fights(), out.hurts(), out.wins(), out.escapes() + 1);
			}
			return out;
		});
		if (away && hates) {
			rival(level, ledger, id, key, mob);
		}
	}

	/** (From {@link Recollections}) {@code player} spared {@code who} or let them go: if they still hate them, that's getting away (b2). */
	static void spared(LivingEntity who, ServerPlayer player) {
		if (!(who.level() instanceof ServerLevel level)) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		UUID key = Recollections.key(player, who);
		Tie t = PeopleLedger.tie(who, player);
		if (t == null || t.grudge() <= 0) {
			return;
		}
		FIGHTS.remove(who.getUUID());
		ledger.change(who.getUUID(), key, was -> was.withCounts(was.grudge(), was.fights(), was.hurts(), was.wins(), was.escapes() + 1));
		rival(level, ledger, who.getUUID(), key, who);
	}

	/** ({@link SparedMemory}) A hotheaded or spiteful {@code who} was let live by {@code player}, and hates them for it: a foe from now on. */
	static void shamed(LivingEntity who, ServerPlayer player) {
		wronged(who, player, SHAMED);
	}

	/** They've found {@code player}: they start it. */
	static void come(Mob mob, ServerPlayer player) {
		if (mob.level() instanceof ServerLevel level && !busy(mob, player)) {
			long now = level.getGameTime();
			NEXT.put(mob.getUUID(), now + COME_GAP);
			PLAYER_NEXT.put(player.getUUID(), now + PLAYER_GAP);
			begin(level, mob, player, true);
		}
	}

	// ---- rivals (b1, b3, b4) --------------------------------------------------------------------------------------------

	/** Whether {@code t} has what makes a rival (b1). */
	static boolean rivalry(Tie t) {
		if (t.wins() > 0 || t.has(DOWNED_YOU)) {
			return true;
		}
		if (t.escapes() >= 2) {
			return true;
		}
		return t.escapes() >= 1 && (t.has(QUESTIONED) || t.has(BOTH_BLED) || t.hurts() >= WOUNDED_THRICE || t.has(BROKE_TRUCE) || t.has(FRIEND_DIED));
	}

	/** {@code id} may have become {@code key}'s rival, or (already one) got away again: marked, named, and back stronger next time. */
	private static void rival(ServerLevel level, PeopleLedger ledger, UUID id, UUID key, @Nullable LivingEntity mob) {
		Person p = ledger.person(id);
		Tie t = p == null ? null : p.ties().get(key);
		if (t == null || !rivalry(t)) {
			return;
		}
		boolean was = p.is(PeopleLedger.RIVAL);
		String nick = t.nick().isEmpty() ? byname(p, t) : t.nick();
		int returns = Math.min(RETURNS, t.returns() + 1);
		ledger.put(id, PeopleLedger.foeMarked(p.withTie(key, t.withFoe(t.step(), t.beaten(), returns, t.marks(), nick))).flagged(PeopleLedger.RIVAL, 0));
		if (!was) {
			ServerPlayer player = Truces.playerOf(level.getServer(), key);
			ledger.news(Deeds.today(level.getServer()), id, p.name(), "rival", "");
			JaymosKingdoms.LOGGER.debug("{} is now a rival ({})", p.name(), nick);
			if (player != null) {
				Crumbs.person(player, id.toString(), p.name(), Component.translatable("journal.jaymoskingdoms.people.rival", nick(nick)));
			}
		}
		if (mob instanceof Mob m && m.isAlive()) {
			Tie now = ledger.person(id).ties().get(key);
			strengthen(m, now);
		}
	}

	/** What {@code p} is called for how it went with {@code t} (b4). */
	static String byname(Person p, Tie t) {
		if (t.escapes() >= 3) {
			return "thrice_fled";
		}
		if (t.escapes() >= 2) {
			return "twice_fled";
		}
		if (t.has(QUESTIONED)) {
			return "tight_lipped";
		}
		if (t.has(LIMPS)) {
			return "lame";
		}
		if (t.has(FRIEND_DIED)) {
			return "bereft";
		}
		if (t.has(BROKE_TRUCE)) {
			return "forsworn";
		}
		return p.temper().isEmpty() ? "unforgiving" : "temper." + p.temper().toLowerCase(java.util.Locale.ROOT);
	}

	/** {@code nick} ({@link #byname}, or {@code downed_you|<place>}) in words. */
	static Component nick(String nick) {
		int bar = nick.indexOf('|');
		if (bar < 0) {
			return Component.translatable("foe.jaymoskingdoms.nick." + nick);
		}
		String place = nick.substring(bar + 1);
		return place.isEmpty() ? Component.translatable("foe.jaymoskingdoms.nick." + nick.substring(0, bar))
			: Component.translatable("foe.jaymoskingdoms.nick." + nick.substring(0, bar) + ".at", place);
	}

	/**
	 * (b3) {@code mob}, a rival, as strong as their {@code t} says: more health for each time they've come back, better arms,
	 * and the answer to what beat them. Done once for each return (a tag on them says which they're at).
	 */
	static void strengthen(Mob mob, Tie t) {
		int n = t.returns();
		if (n <= 0 || mob.entityTags().contains(RETURNED_TAG + n)) {
			return;
		}
		for (int i = 0; i <= RETURNS; i++) {
			mob.removeTag(RETURNED_TAG + i);
		}
		mob.addTag(RETURNED_TAG + n);
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.addOrReplacePermanentModifier(new AttributeModifier(RETURN_ID, RETURN_HEALTH * n, AttributeModifier.Operation.ADD_VALUE));
			mob.setHealth(mob.getMaxHealth());
		}
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null && t.has(LIMPS)) {
			speed.addOrReplacePermanentModifier(new AttributeModifier(LIMP_ID, LIMP, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		String ladder = Rivals.of(mob);
		if (ladder != null && !Captains.is(mob)) {
			// (their side's own arms, a rank better each time)
			Rivals.gear(mob, 1 + n, Rivals.side(ladder));
		} else if (!Captains.is(mob)) {
			wear(mob, EquipmentSlot.CHEST, n >= 2 ? Items.IRON_CHESTPLATE : Items.CHAINMAIL_CHESTPLATE);
			if (n >= 2) {
				wear(mob, EquipmentSlot.HEAD, Items.IRON_HELMET);
			}
			if (n >= 3) {
				wear(mob, EquipmentSlot.LEGS, Items.IRON_LEGGINGS);
				wear(mob, EquipmentSlot.FEET, Items.IRON_BOOTS);
			}
			if (!BladeClash.armed(mob) || n >= 2) {
				mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(n >= 3 ? Items.NETHERITE_SWORD : Items.IRON_SWORD));
				mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			}
		}
		// (the answer to what beat them)
		if (t.has(BOW) && !mob.getMainHandItem().is(Items.BOW)) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		} else if (t.has(SHIELD) && mob.getOffhandItem().isEmpty()) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			mob.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		if (t.has(FIREPROOF)) {
			mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, true, false));
		}
		if (t.has(WARDED)) {
			mob.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, true, false));
		}
	}

	private static void wear(Mob mob, EquipmentSlot slot, net.minecraft.world.item.Item item) {
		if (mob.getItemBySlot(slot).isEmpty()) {
			mob.setItemSlot(slot, new ItemStack(item));
			mob.setDropChance(slot, 0.0F);
		}
	}

	/** (b5) A rival who isn't coming for you just now only stares, says a line and walks off, once a day at most. */
	private static void quiet(ServerLevel level, ServerPlayer player, Mob mob, Tie t, long today, RandomSource random) {
		Long last = STARED.get(mob.getUUID());
		if (last != null && last == today || random.nextFloat() >= QUIET_CHANCE || mob.distanceTo(player) > JOIN_RANGE) {
			return;
		}
		STARED.put(mob.getUUID(), today);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(player);
		say(level, player, mob, "stare", t);
		Hails.settle(mob, player);
	}

	// ---- masks (a6) -------------------------------------------------------------------------------------------------------

	/**
	 * (From {@link Identities}) {@code witness} saw {@code player} take off the mask {@code mask}: what they held against the
	 * mask they hold against the face now.
	 */
	/** (From {@link Identities}) {@code player}'s mask (or hood) {@code mask} came off in view: everyone near who saw it knows whose face was under it (a6). */
	static void unmaskedSeen(ServerLevel level, ServerPlayer player, String mask) {
		for (LivingEntity w : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(NEAR),
			e -> e.isAlive() && Recollections.rememberer(e) && e.hasLineOfSight(player))) {
			unmasked(w, player, mask);
		}
	}

	static void unmasked(LivingEntity witness, ServerPlayer player, String mask) {
		if (!(witness.level() instanceof ServerLevel level) || !Recollections.rememberer(witness)) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		Person p = ledger.person(witness.getUUID());
		Tie masked = p == null ? null : p.ties().get(Identities.standIn(mask));
		if (masked == null || masked.grudge() <= 0) {
			return;
		}
		UUID life = Recollections.life(player);
		int grudge = masked.grudge();
		int marks = masked.marks();
		int breaking = breaking(Temperaments.of(witness));
		if (p.ties().get(life) == null) {
			PeopleLedger.dealt(witness, player, UNMASKED);
		}
		ledger.change(witness.getUUID(), life, t -> weighed(t.marked(marks), grudge, breaking));
		ledger.change(witness.getUUID(), Identities.standIn(mask), t -> weighed(t, -grudge, breaking));
	}

	// ---- word of a death (a7) -------------------------------------------------------------------------------------------

	/** {@code player} killed {@code dead}: their family hear of it in a few days (sooner if it was seen), and who did it if anyone saw. */
	private static void word(ServerLevel level, LivingEntity dead, ServerPlayer player) {
		List<String[]> family = McaCompat.family(dead);
		if (family.isEmpty()) {
			return;
		}
		boolean seen = Identities.maskedAs(player) == null && !level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(AWAY),
			e -> e != dead && e != player && e.isAlive() && Recollections.rememberer(e) && e.hasLineOfSight(dead)).isEmpty();
		long today = Deeds.today(level.getServer());
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		String name = CharacterNames.nameOf(dead).getString();
		for (String[] kin : family) {
			UUID id;
			try {
				id = UUID.fromString(kin[0]);
			} catch (IllegalArgumentException bad) {
				continue;
			}
			long due = today + (seen ? level.getRandom().nextInt(2) : 1 + level.getRandom().nextInt(WORD_DAYS));
			ledger.words().add(new Words.Word(id, kin[1], name, Recollections.life(player), player.getUUID(), due, seen, dead.blockPosition()));
		}
		ledger.setDirty();
	}

	// ---- the People page ------------------------------------------------------------------------------------------------

	/** What the People page adds for a foe or a rival: their byname, how they came back, and how the fights stand. */
	static List<Component> page(Person p, Tie t) {
		List<Component> out = new ArrayList<>();
		if (p.is(PeopleLedger.RIVAL) && !t.nick().isEmpty()) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.rival", nick(t.nick())));
		}
		if (t.has(TRUCE)) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.truce"));
		}
		if (t.returns() > 0) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.returns." + Math.min(RETURNS, t.returns())));
		}
		if (t.has(LIMPS)) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.limp"));
		} else if (t.has(SCAR)) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.scar"));
		}
		if (t.escapes() > 0) {
			out.add(Component.translatable("journal.jaymoskingdoms.people.escapes", t.escapes()));
		}
		return out;
	}
}
