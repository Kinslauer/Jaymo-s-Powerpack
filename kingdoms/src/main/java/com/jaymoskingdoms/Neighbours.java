package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.player.faith.Faiths;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.19) Villagers have feelings about each other, not just about you. Every pair of grown townsfolk has a regard,
 * -100 (can't stand each other) to +100 (devoted): where it starts comes from who they are (some people just rub each
 * other up the wrong way; MCA's partners and kin start close, its crabby and greedy sorts start sour, its friendly ones
 * warm), and it drifts with every meeting. Now and then two of a realm's free villagers who are near each other meet,
 * and what they do depends on it:
 * <ul>
 * <li>low: they argue, snub one another, shove, and at the bottom come to blows (a scuffle; no one is hurt, but the
 * village gathers round to watch, and a guard nearby breaks it up); a rare apology mends things a little;</li>
 * <li>middling: a greeting, small talk, a joke, the odd spat;</li>
 * <li>high: gifts, a shared bite to eat, hugs; unattached sweethearts court, partners are affectionate, and (with MCA)
 * two who come to adore each other may marry.</li>
 * </ul>
 * Every meeting moves the regard (and an MCA villager's mood) its way, so friendships grow and feuds deepen. Their talk
 * floats over their heads ({@link Speech}). A meeting takes its two out of their {@link Routines} while it lasts.
 * <p>
 * Andy (2026-12-03): "NPC interactions should also be more readable, they should stop and talk to each other, instead of
 * the quick lines in passing while on their way to an objective. chats to each other should have the overhead box colored
 * in the same matching random color ... they should emote". So the two stand face to face for the whole of it, a remark
 * every {@link #BEAT} (long enough to read), and linger a moment at the end ({@link #LINGER}) before going on their way;
 * a greeting between two who don't mind each other mostly goes on into a chat ({@link #GREET_TO_CHAT}); each meeting draws
 * its own colour ({@link Chats#colour}) and both of their words stand in boxes of it; and they act out what they say
 * ({@link #emote}): hands going as they talk, a laugh at a joke, a clap for a gift, a finger jabbed in a quarrel, the
 * head shaken, the back of the head rubbed. Hurt by one (a fight lost, a snub), one brought low weeps ({@link Chats#sorrow}).
 */
public final class Neighbours {
	/** How often pairs are thought about (ticks); how often a meeting under way is (ticks). */
	static final int EVERY = 20, STEP = 2;
	/**
	 * The chance each think that a realm's folk start a meeting; the fewest a realm may have under way at once. Andy's pace
	 * picks (2026-12-15, t1: "many more: up to about 1 in 4 free townsfolk talking at a time, in twos and threes"): more
	 * often, and as many as keep a quarter of a realm's free grown folk talking ({@link #room}); it was three a realm.
	 */
	static final float MEET_CHANCE = 0.35F;
	static final int MOST_AT_ONCE = 3;
	/** (t1) The share of a realm's free grown folk that may be talking at once (meetings, sit-down talks). */
	static final int TALKING_SHARE = 3;
	/**
	 * (t1) "two who know each other and cross paths stop for a short word (2 or 3 lines) more often than not": this near,
	 * this likely; a pair that passed (word or no word) isn't asked again for this long (ticks).
	 */
	static final double PASS_NEAR = 3.5;
	static final float PASS_CHANCE = 0.65F;
	static final int PASS_AGAIN = 2400;
	/** (t1) A friend of both joins a friendly meeting as its third this likely, from this near. */
	static final float THIRD_CHANCE = 0.4F;
	static final double THIRD_NEAR = 10.0;
	/** How far from a seat its villagers are looked at; how near two must be to meet; how far apart ends it. */
	static final double WATCHED = 96.0, MEET_RANGE = 14.0, APART = 28.0;
	/** After a meeting, each of the two is left be for this long, and a bit (ticks). */
	static final int REST_MIN = 900, REST_MORE = 1500;
	/** How long the opener tries to reach the other (ticks); how close is close enough to talk (a hug, closer). */
	static final int REACH_TICKS = 300;
	static final double CLOSE = 2.2, HUG_CLOSE = 1.3;
	/** Walking pace over; the time between one remark and the answer (ticks), and between blows in a fight. */
	static final float WALK = 0.55F;
	static final int BEAT = 60, BLOW = 12;
	/** After the last word they stay a moment, still face to face, before going (ticks). */
	static final int LINGER = 30;
	/** The chance a greeting between two who don't mind each other goes on into a chat. */
	static final float GREET_TO_CHAT = 0.7F;
	/** What losing a fight, and being snubbed, takes off an MCA mood (over the meeting's own). */
	static final int LOST_GLOOM = 2, SNUBBED_GLOOM = 1;
	/** Speech is heard this far; a fight is watched from this far; a guard breaks one up from this far. */
	static final double SPEECH_RANGE = 12.0, WATCH_RANGE = 12.0, GUARD_RANGE = 16.0;
	/** A shove's knock; a blow's. */
	static final double SHOVE_KNOCK = 0.55, BLOW_KNOCK = 0.35;

	/** Regard runs between these; where it starts is drawn from START_LOW..START_HIGH (the pair's own draw, always the same). */
	static final int LEAST = -100, MOST = 100, START_LOW = -40, START_HIGH = 60;
	/** The regard's bands: below HATE they fight; below DISLIKE they bicker; from LIKE they're friends; from LOVE close. */
	static final int HATE = -50, DISLIKE = -15, LIKE = 15, LOVE = 50;
	/** (MCA) two unattached grown-ups of this regard or more may marry, this likely each time they court. */
	static final int MARRY = 88;
	static final float PROPOSE_CHANCE = 0.35F;
	/** Where partners and kin start, at the least; how much each step of temper (MCA's personality) adds to a start. */
	static final int PARTNER_START = 70, KIN_START = 35, TEMPER_STEP = 10;
	/** A glum (or cheery) MCA villager acts as if their regard were this much lower (higher). */
	static final int MOOD_LEAN = 15, MOOD_LOW = -5, MOOD_HIGH = 5;
	/** A grudge escalates: an argument to a shove, a shove to a fight, this likely (only below HATE). */
	static final float ESCALATE = 0.4F;
	/** The most others' regard each villager remembers. */
	static final int REMEMBERED = 48;
	/** Lines each meeting has (lang {@code neighbours.jaymoskingdoms.<kind>.<open|answer>.N}). */
	static final int LINES = 8;

	/** Whom each villager has a regard for, and how much. */
	static final AttachmentType<Map<UUID, Integer>> REGARD = AttachmentRegistry.create(JaymosKingdoms.id("neighbour_regard"),
		builder -> builder.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT)));

	enum Kind {
		GREET(1, 2, Speech.WHITE), CHAT(2, 4, Speech.WHITE), JOKE(2, 2, Speech.WHITE), GIFT(4, 2, Speech.GOLD), MEAL(3, 4, Speech.WHITE),
		HUG(3, 2, Speech.GOLD), COURT(4, 3, Speech.GOLD), AFFECTION(3, 2, Speech.GOLD), PROPOSE(10, 2, Speech.GOLD),
		MAKEUP(10, 2, Speech.WHITE), SPAT(-2, 2, Speech.YELLOW), SNUB(-2, 2, Speech.YELLOW), ARGUE(-4, 4, Speech.RED),
		SHOVE(-3, 2, Speech.RED), FIGHT(-8, 7, Speech.RED),
		/** (t1) A short word in passing between two who know each other: two or three lines, then on their way. */
		PASS(1, 2, Speech.WHITE);

		/** What the meeting does to the regard; how many remarks (or blows) it lasts; the colour of its talk. */
		final int regard, beats, color;

		Kind(int regard, int beats, int color) {
			this.regard = regard;
			this.beats = beats;
			this.color = color;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		boolean sour() {
			return regard < 0;
		}
	}

	private static final class Meeting {
		final Villager a, b;
		final int faction;
		Kind kind;
		final long started;
		long arrived = -1L, next;
		int beat;
		/** Blows landed in a fight, by the opener and by the other. */
		int aHits, bHits;
		/** (0.7.21) An ambush: the opener lands every blow. */
		boolean ambush;
		/** (0.7.102) A hug that burned one of them ({@link EmberHugs}): it ends there and comes to nothing (no regard, no mood). */
		boolean burned;
		/** The talk's colour: both their words stand in boxes of it ({@link Chats}). */
		final int colour;
		/** Done talking: they go once the game time reaches it (-1 while it goes on). */
		long parting = -1L;
		/** (t1) How many remarks it lasts (a passing word two or three). */
		int beats;
		/** (t1) A friend of both who joined in, standing with them and putting in a word now and then; null if none. */
		@Nullable Villager c;
		boolean cArrived;

		Meeting(Villager a, Villager b, int faction, Kind kind, long now) {
			this.a = a;
			this.b = b;
			this.faction = faction;
			this.kind = kind;
			this.started = now;
			this.colour = Chats.colour(a.getRandom());
			this.beats = kind.beats;
		}
	}

	private static final Map<UUID, Meeting> MEETING = new HashMap<>();
	private static final Map<UUID, Long> RESTING = new HashMap<>();
	/** (t1) Pairs that crossed paths lately (both UUIDs' bits mixed), and until when they're left be. */
	private static final Map<Long, Long> PASSED = new HashMap<>();
	/** Each line family's lines, dealt as a shuffled deck so the same one doesn't come round again soon. */
	private static final Map<String, ArrayDeque<Integer>> DECKS = new HashMap<>();

	private Neighbours() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Neighbours::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEETING.clear();
			RESTING.clear();
			PASSED.clear();
		});
	}

	/** {@code v} is meeting someone just now (an argument, a hug...). */
	public static boolean meeting(Villager v) {
		return MEETING.containsKey(v.getUUID());
	}

	/**
	 * (t1) {@code v} has stopped in passing for a short word: what they were on their way to is waited on, not dropped
	 * ({@link Routines}).
	 */
	static boolean passing(Villager v) {
		Meeting m = MEETING.get(v.getUUID());
		return m != null && m.kind == Kind.PASS;
	}

	/** (t1) How many of realm {@code faction}'s folk are talking just now: in a meeting (a third too), or sat down to talk. */
	static int talking(int faction) {
		java.util.Set<Meeting> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		int n = 0;
		for (Meeting m : MEETING.values()) {
			if (m.faction == faction && seen.add(m)) {
				n += m.c != null ? 3 : 2;
			}
		}
		return n + SitDownTalks.talking(faction);
	}

	/**
	 * (t1) How many more of a realm's folk may start talking: up to a quarter of its free grown folk ({@code free}), never
	 * fewer than {@link #MOST_AT_ONCE} pairs' worth.
	 */
	static int room(int faction, int free) {
		return Math.max(MOST_AT_ONCE * 2, free / TALKING_SHARE) - talking(faction);
	}

	// ---- regard ------------------------------------------------------------------------------------------------------

	/** What {@code a} thinks of {@code b}, -100..100 (where they'd start, if they've never met). */
	static int regard(Villager a, Villager b) {
		Integer known = a.getAttachedOrElse(REGARD, Map.of()).get(b.getUUID());
		if (known == null) {
			known = b.getAttachedOrElse(REGARD, Map.of()).get(a.getUUID());
		}
		return known != null ? known : start(a, b);
	}

	/** Where {@code a} and {@code b} start: their own draw, warmed or soured by their tempers; partners and kin start close. */
	private static int start(Villager a, Villager b) {
		long seed = a.getUUID().getLeastSignificantBits() ^ b.getUUID().getLeastSignificantBits()
			^ a.getUUID().getMostSignificantBits() * 31 ^ b.getUUID().getMostSignificantBits() * 31;
		int r = START_LOW + (int)Math.floorMod(seed * 0x9E3779B97F4A7C15L >>> 17, (long)(START_HIGH - START_LOW + 1));
		r += TEMPER_STEP * (McaCompat.temper(a) + McaCompat.temper(b));
		// ((0.7.186) and by their own temperaments: the cheerful warm to people, the spiteful sour on them)
		r += TEMPER_STEP * (Temperaments.warmth(a) + Temperaments.warmth(b));
		// ((0.7.221) and cooler where one looks down on the other's blood)
		r -= Prejudice.neighbourLean(a, b);
		// ((0.7.509) and where their faiths clash)
		r -= Faiths.neighbourLean(a, b);
		int kin = McaCompat.kin(a, b);
		if (kin == McaCompat.PARTNER) {
			r = Math.max(r, PARTNER_START);
		} else if (kin == McaCompat.KIN) {
			r = Math.max(r, KIN_START);
		}
		return Mth.clamp(r, LEAST, MOST);
	}

	/** {@code a} and {@code b} feel {@code by} more (or less) for each other. */
	static void shift(Villager a, Villager b, int by) {
		int r = Mth.clamp(regard(a, b) + by, LEAST, MOST);
		remember(a, b.getUUID(), r);
		remember(b, a.getUUID(), r);
	}

	private static void remember(Villager v, UUID other, int r) {
		Map<UUID, Integer> mine = new HashMap<>(v.getAttachedOrElse(REGARD, Map.of()));
		mine.put(other, r);
		while (mine.size() > REMEMBERED) {
			// (the one they feel least about either way is forgotten)
			UUID dullest = Collections.min(mine.entrySet(), (x, y) -> Integer.compare(Math.abs(x.getValue()), Math.abs(y.getValue()))).getKey();
			if (dullest.equals(other)) {
				break;
			}
			mine.remove(dullest);
		}
		v.setAttached(REGARD, mine);
	}

	// ---- meeting -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % STEP == 0 && !MEETING.isEmpty()) {
			for (Meeting m : new java.util.LinkedHashSet<>(MEETING.values())) {
				if (MEETING.get(m.a.getUUID()) == m && !step(level, m, now)) {
					end(level, m, now);
				}
			}
		}
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t >= Routines.NIGHT) {
			return;
		}
		RESTING.values().removeIf(until -> until < now);
		PASSED.values().removeIf(until -> until < now);
		RandomSource random = level.getRandom();
		for (Faction f : Steadings.withAll(server)) {
			if (f.fallen() || !Steadings.lived(f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Villager> all = Steadings.folk(level, f, WATCHED);
			// ((t1) free grown folk: not at work; a quarter of them may be talking at once)
			int free = 0;
			for (Villager v : all) {
				if (!v.isBaby() && (Routines.free(v, t) || MEETING.containsKey(v.getUUID()) || SitDownTalks.busy(v))) {
					free++;
				}
			}
			int room = room(f.id(), free);
			if (room >= 2) {
				room -= passing(level, f, all, t, now, room);
			}
			if (room < 2 || random.nextFloat() >= MEET_CHANCE) {
				continue;
			}
			List<Villager> folk = new java.util.ArrayList<>(all);
			folk.removeIf(v -> !free(v, t));
			if (folk.size() < 2) {
				continue;
			}
			Collections.shuffle(folk, new java.util.Random(random.nextLong()));
			Villager a = folk.getFirst();
			Villager b = null;
			for (Villager o : folk) {
				if (o != a && o.distanceToSqr(a) < MEET_RANGE * MEET_RANGE) {
					b = o;
					break;
				}
			}
			if (b != null) {
				begin(level, f.id(), a, b, choose(level, a, b, t), now);
			}
		}
	}

	/**
	 * (t1) Two of realm {@code f}'s folk who know each other cross paths (one of them, at least, on the move; neither late, nor
	 * at work, nor already talking): more often than not they stop for a short word ({@link Kind#PASS}), two or three lines,
	 * and go on their way, while there's {@code room} for more talking. How many began.
	 */
	private static int passing(ServerLevel level, Faction f, List<Villager> all, long t, long now, int room) {
		RandomSource random = level.getRandom();
		List<Villager> about = new ArrayList<>();
		for (Villager v : all) {
			if (!v.isBaby() && !MEETING.containsKey(v.getUUID()) && !RESTING.containsKey(v.getUUID()) && Routines.free(v, t) && still(v)
				&& !SitDownTalks.busy(v) && !Meals.eating(v) && !NpcStamina.late(v) && !Tag.playing(v)) {
				about.add(v);
			}
		}
		int began = 0;
		for (int i = 0; i < about.size() && began + 2 <= room; i++) {
			Villager a = about.get(i);
			if (MEETING.containsKey(a.getUUID())) {
				continue;
			}
			for (int j = i + 1; j < about.size(); j++) {
				Villager b = about.get(j);
				if (MEETING.containsKey(b.getUUID()) || a.distanceToSqr(b) > PASS_NEAR * PASS_NEAR
					|| a.getNavigation().isDone() && b.getNavigation().isDone() || !knows(a, b)) {
					continue;
				}
				long pair = a.getUUID().getLeastSignificantBits() ^ b.getUUID().getLeastSignificantBits()
					^ (a.getUUID().getMostSignificantBits() ^ b.getUUID().getMostSignificantBits()) * 31;
				if (PASSED.containsKey(pair)) {
					continue;
				}
				PASSED.put(pair, now + PASS_AGAIN);
				if (random.nextFloat() >= PASS_CHANCE || regard(a, b) <= DISLIKE || !a.hasLineOfSight(b)) {
					// (some days they only nod; and two who can't abide each other walk on by)
					continue;
				}
				begin(level, f.id(), a, b, Kind.PASS, now);
				Meeting m = MEETING.get(a.getUUID());
				m.beats = 2 + random.nextInt(2);
				began += 2;
				break;
			}
		}
		return began;
	}

	/** (t1) {@code a} and {@code b} know each other: they've met (a regard kept), or they're family. */
	private static boolean knows(Villager a, Villager b) {
		return a.getAttachedOrElse(REGARD, Map.of()).containsKey(b.getUUID()) || b.getAttachedOrElse(REGARD, Map.of()).containsKey(a.getUUID())
			|| McaCompat.kin(a, b) != McaCompat.STRANGERS;
	}

	/**
	 * Free to meet someone: grown, awake, out of work, not resting from the last meeting. A pastime ({@link Routines}) is
	 * broken off for a meeting once they've done the heart of it (Andy's pick b1: an errand under way is finished first;
	 * {@link Routines#interruptible}): since boredom has them take one up within seconds ({@link Needs}), waiting for two with
	 * none meant they hardly ever met.
	 */
	private static boolean free(Villager v, long t) {
		return !v.isBaby() && !MEETING.containsKey(v.getUUID()) && !RESTING.containsKey(v.getUUID()) && Routines.free(v, t) && Routines.interruptible(v);
	}

	/** What {@code a} and {@code b} do, meeting: it hangs on what they think of each other (and {@code a}'s mood). */
	static Kind choose(ServerLevel level, Villager a, Villager b, long t) {
		RandomSource random = level.getRandom();
		int r = regard(a, b);
		int mood = McaCompat.mood(a);
		if (mood <= MOOD_LOW) {
			r -= MOOD_LEAN;
		} else if (mood >= MOOD_HIGH) {
			r += MOOD_LEAN;
		}
		int kin = McaCompat.kin(a, b);
		boolean courting = McaCompat.courtable(a, b);
		boolean lunch = t >= Routines.LUNCH_FROM && t < Routines.LUNCH_TO;
		if (r <= DISLIKE && Peoples.brawls(a, b, random)) {
			// ((0.7.490) peoples that despise each other come to blows sooner: Peoples)
			return Kind.FIGHT;
		}
		List<Kind> deck = new ArrayList<>();
		if (r <= HATE) {
			add(deck, Kind.FIGHT, 3, Kind.ARGUE, 4, Kind.SHOVE, 3, Kind.SNUB, 2, Kind.MAKEUP, 1);
		} else if (r <= DISLIKE) {
			add(deck, Kind.ARGUE, 4, Kind.SNUB, 4, Kind.SHOVE, 2, Kind.SPAT, 2, Kind.MAKEUP, 1, Kind.GREET, 1);
		} else if (r < LIKE) {
			add(deck, Kind.GREET, 4, Kind.CHAT, 4, Kind.JOKE, 2, Kind.SPAT, 2, Kind.SNUB, 1, Kind.MEAL, lunch ? 2 : 0);
		} else if (r < LOVE) {
			add(deck, Kind.GREET, 2, Kind.CHAT, 3, Kind.JOKE, 2, Kind.GIFT, 2, Kind.MEAL, lunch ? 4 : 1, Kind.HUG, 1, Kind.SPAT, 1);
		} else {
			add(deck, Kind.CHAT, 2, Kind.JOKE, 1, Kind.GIFT, 2, Kind.MEAL, lunch ? 4 : 1, Kind.HUG, 3);
			if (kin == McaCompat.PARTNER) {
				add(deck, Kind.AFFECTION, 4);
			} else if (courting) {
				add(deck, Kind.COURT, 3);
				if (r >= MARRY && random.nextFloat() < PROPOSE_CHANCE) {
					return Kind.PROPOSE;
				}
			}
		}
		Kind kind = deck.get(random.nextInt(deck.size()));
		if ((kind == Kind.HUG || kind == Kind.AFFECTION) && EmberHugs.burned(a, b) != null && random.nextFloat() >= EmberHugs.TRY_ANYWAY) {
			// (0.7.102) one of them is Emberborn and the other can't take the heat: they mostly know better than to try
			kind = Kind.CHAT;
		}
		return kind;
	}

	private static void add(List<Kind> deck, Object... kindsAndWeights) {
		for (int i = 0; i < kindsAndWeights.length; i += 2) {
			for (int n = 0; n < (Integer)kindsAndWeights[i + 1]; n++) {
				deck.add((Kind)kindsAndWeights[i]);
			}
		}
	}

	/**
	 * (0.7.21) {@code a} falls on {@code b}, lured to where they lay in wait: a fight where only {@code a} lands blows. Whatever
	 * either was about is dropped.
	 */
	static void ambush(ServerLevel level, int faction, Villager a, Villager b, long now) {
		for (Villager v : List.of(a, b)) {
			Meeting old = MEETING.get(v.getUUID());
			if (old != null) {
				end(level, old, now);
			}
		}
		begin(level, faction, a, b, Kind.FIGHT, now);
		Meeting m = MEETING.get(a.getUUID());
		m.ambush = true;
		m.arrived = now;
		m.next = now;
	}

	/** {@code a} goes over to {@code b} to {@code kind}. */
	private static void begin(ServerLevel level, int faction, Villager a, Villager b, Kind kind, long now) {
		Meeting m = new Meeting(a, b, faction, kind, now);
		MEETING.put(a.getUUID(), m);
		MEETING.put(b.getUUID(), m);
		a.getNavigation().stop();
		b.getNavigation().stop();
	}

	/** One think of a meeting; false once it's over (or can't go on). */
	private static boolean step(ServerLevel level, Meeting m, long now) {
		Villager a = m.a, b = m.b;
		if (!still(a) || !still(b) || a.level() != level || b.level() != level || a.distanceToSqr(b) > APART * APART) {
			return false;
		}
		if (m.arrived < 0) {
			double close = m.kind == Kind.HUG || m.kind == Kind.AFFECTION || m.kind == Kind.PROPOSE ? HUG_CLOSE : CLOSE;
			if (a.distanceTo(b) > close) {
				if (now - m.started > REACH_TICKS) {
					return false;
				}
				BehaviorUtils.setWalkAndLookTargetMemories(a, b, WALK, 1);
				hold(b, a);
				return true;
			}
			m.arrived = now;
			m.next = now;
			third(level, m);
		}
		hold(a, b);
		if (m.kind != Kind.SNUB || m.beat < 2) {
			hold(b, a);
		}
		if (m.c != null) {
			joining(m);
		}
		if (m.parting >= 0L) {
			return now < m.parting;
		}
		if (now < m.next) {
			return true;
		}
		if (m.beat >= m.beats) {
			if (finish(level, m, now)) {
				return true;
			}
			if (m.kind == Kind.FIGHT || m.kind == Kind.SNUB || m.kind == Kind.SHOVE || m.burned) {
				return false;
			}
			m.parting = now + LINGER;
			return true;
		}
		beat(level, m, now);
		if (m.burned) {
			// (0.7.102) a hug that burned: they let go at once, so the burned one is free to pull away
			return false;
		}
		m.beat++;
		m.next = now + (m.kind == Kind.FIGHT ? BLOW : BEAT);
		return true;
	}

	/** Still able to carry on: alive, awake, unafraid, not set on by anything, not talking to a player. */
	private static boolean still(Villager v) {
		return v.isAlive() && !v.isSleeping() && !v.isPassenger() && v.getTarget() == null && !Frights.afraid(v.getUUID()) && !Theft.rioting(v)
			&& !Approaches.talking(v) && !SceneMood.held(v) && !Quests.listening(v) && !McaCompat.busy(v) && !McaCompat.panicking(v);
	}

	/** {@code v} stands where they are, facing {@code other}. */
	private static void hold(Villager v, Villager other) {
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(other, true));
		v.getLookControl().setLookAt(other, 30.0F, 30.0F);
	}

	/** One remark (and what goes with it): the opener on even beats, the other answering on odd ones. */
	private static void beat(ServerLevel level, Meeting m, long now) {
		RandomSource random = level.getRandom();
		boolean opener = m.beat % 2 == 0;
		Villager speaker = opener ? m.a : m.b, other = opener ? m.b : m.a;
		switch (m.kind) {
			case FIGHT -> {
				if (m.beat == 0) {
					say(level, m.a, m.b, m, "open");
					onlookers(level, m);
				}
				// (blows trade back and forth, the angrier one, the opener, swinging more)
				boolean aSwings = m.ambush || random.nextFloat() < 0.6F;
				Villager hitter = aSwings ? m.a : m.b, hit = aSwings ? m.b : m.a;
				blow(level, hitter, hit, BLOW_KNOCK);
				if (aSwings) {
					m.aHits++;
				} else {
					m.bHits++;
				}
				if (m.beat > 0 && random.nextFloat() < 0.3F) {
					say(level, hit, hitter, m, "answer");
				}
				if (guard(level, m) != null) {
					m.beat = m.kind.beats;
				}
				return;
			}
			case SHOVE -> {
				if (opener) {
					blow(level, m.a, m.b, SHOVE_KNOCK);
				}
			}
			case GREET, MAKEUP, COURT -> speaker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			case CHAT -> sound(level, speaker, SoundEvents.VILLAGER_AMBIENT, 0.5F);
			case JOKE -> {
				if (!opener) {
					sound(level, speaker, SoundEvents.VILLAGER_CELEBRATE, 0.6F);
					particles(level, speaker, ParticleTypes.HAPPY_VILLAGER, 4);
				}
			}
			case GIFT -> {
				if (opener) {
					m.a.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					Item gift = List.of(Items.POPPY, Items.DANDELION, Items.CORNFLOWER, Items.BREAD, Items.APPLE, Items.COOKIE, Currencies.at(level, m.a.blockPosition()).item(), Items.CAKE)
						.get(random.nextInt(8));
					Vec3 mid = m.a.position().add(m.b.position()).scale(0.5);
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, gift), mid.x, m.a.getEyeY() - 0.4, mid.z, 6, 0.15, 0.1, 0.15, 0.03);
				} else {
					particles(level, m.b, ParticleTypes.HAPPY_VILLAGER, 5);
					sound(level, m.b, SoundEvents.VILLAGER_YES, 0.6F);
				}
			}
			case MEAL -> {
				for (Villager v : List.of(m.a, m.b)) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, random.nextInt(3) == 0 ? Items.APPLE : Items.BREAD), v.getX(),
						v.getEyeY() - 0.2, v.getZ(), 4, 0.1, 0.1, 0.1, 0.05);
				}
				level.playSound(null, m.a.getX(), m.a.getY(), m.a.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
			}
			case HUG, AFFECTION -> {
				LivingEntity burned = opener ? null : EmberHugs.burned(m.a, m.b);
				if (burned != null) {
					// (0.7.102) an Emberborn is too hot to hold: the other is burned and pulls away, and that's the end of it
					EmberHugs.burn(level, burned == m.a ? m.b : m.a, burned);
					say(level, burned, "ember_hug", Speech.YELLOW, burned == m.a ? m.b : m.a);
					m.burned = true;
					return;
				}
				if (!opener) {
					m.a.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					m.b.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					particles(level, m.a, ParticleTypes.HEART, 2);
					particles(level, m.b, ParticleTypes.HEART, 2);
				}
			}
			case PROPOSE -> {
				if (!opener) {
					particles(level, m.a, ParticleTypes.HEART, 5);
					particles(level, m.b, ParticleTypes.HEART, 5);
					sound(level, m.b, SoundEvents.VILLAGER_CELEBRATE, 0.8F);
				}
			}
			case ARGUE, SPAT -> {
				particles(level, speaker, ParticleTypes.ANGRY_VILLAGER, m.kind == Kind.ARGUE ? 2 : 1);
				sound(level, speaker, SoundEvents.VILLAGER_NO, 0.6F);
			}
			case SNUB -> {
				if (!opener) {
					// (they turn their back and walk off)
					Vec3 away = m.b.position().subtract(m.a.position()).multiply(1, 0, 1);
					away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
					BehaviorUtils.setWalkAndLookTargetMemories(m.b, BlockPos.containing(m.b.position().add(away.scale(7))), WALK, 1);
				}
			}
		}
		if (!opener && m.c != null && m.cArrived && m.kind != Kind.GREET && random.nextBoolean()) {
			// ((t1) the third puts in their word now and then, in the talk's colour)
			speaker = m.c;
		}
		emote(level, m, speaker, other, opener);
		Component read = m.kind == Kind.CHAT && opener && m.beat == 0 ? ErrandWork.readLine(speaker) : null;
		if (read != null) {
			// ((Andy's pick e7) what they read lately is what they open with)
			Speech.chat(level, speaker, read, Speech.WHITE, m.colour, SPEECH_RANGE);
			return;
		}
		// ((t1) a word in passing ends on a parting line)
		say(level, speaker, other, m, m.kind == Kind.PASS && m.beat >= 2 ? "close" : opener ? "open" : "answer");
	}

	/** What {@code speaker}'s body does with its words in a meeting of {@code m.kind} ({@link Chats.Emote}). */
	private static void emote(ServerLevel level, Meeting m, Villager speaker, Villager other, boolean opener) {
		RandomSource random = level.getRandom();
		Chats.Emote e = switch (m.kind) {
			case GREET, PASS -> opener ? Chats.Emote.GESTURE : Chats.Emote.NOD;
			case CHAT -> {
				float r = random.nextFloat();
				yield r < 0.55F ? Chats.Emote.GESTURE : r < 0.7F ? Chats.Emote.POINT : r < 0.85F ? Chats.Emote.RUB_HEAD : Chats.Emote.NOD;
			}
			case JOKE -> opener ? Chats.Emote.GESTURE : Chats.Emote.LAUGH;
			case GIFT, PROPOSE -> opener ? Chats.Emote.PLEAD : Chats.Emote.CLAP;
			case COURT -> opener ? Chats.Emote.RUB_HEAD : Chats.Emote.LAUGH;
			case MAKEUP -> opener ? Chats.Emote.RUB_HEAD : Chats.Emote.NOD;
			case SPAT, ARGUE -> opener ? Chats.Emote.POINT : Chats.Emote.SHAKE;
			case SNUB -> opener ? Chats.Emote.GESTURE : Chats.Emote.SHAKE;
			default -> null;
		};
		if (e != null) {
			Chats.emote(level, speaker, e);
		}
		if (m.kind == Kind.JOKE && !opener) {
			// (the one who told it laughs along)
			Chats.emote(level, other, Chats.Emote.LAUGH);
		}
	}

	/** {@code hitter} strikes (or shoves) {@code hit}: a swing, a knock back, the sound of it; no one is hurt. */
	private static void blow(ServerLevel level, Villager hitter, Villager hit, double knock) {
		hitter.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		hit.knockback(knock, hitter.getX() - hit.getX(), hitter.getZ() - hit.getZ(), level.damageSources().mobAttack(hitter), 0.0F);
		hit.syncVelocity = true;
		sound(level, hit, knock >= SHOVE_KNOCK ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_WEAK, 0.7F);
		if (level.getRandom().nextBoolean()) {
			sound(level, hit, SoundEvents.VILLAGER_HURT, 0.6F);
		}
		level.sendParticles(ParticleTypes.CRIT, hit.getX(), hit.getY() + 1.2, hit.getZ(), 4, 0.2, 0.3, 0.2, 0.1);
	}

	/** A fight draws a crowd: those free about it stop to watch and call out. */
	private static void onlookers(ServerLevel level, Meeting m) {
		List<Villager> about = level.getEntitiesOfClass(Villager.class, m.a.getBoundingBox().inflate(WATCH_RANGE),
			v -> v != m.a && v != m.b && v.isAlive() && !v.isSleeping() && !MEETING.containsKey(v.getUUID()));
		RandomSource random = level.getRandom();
		int calls = 0;
		for (Villager v : about) {
			v.getNavigation().stop();
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(m.a, true));
			if (calls < 2 && random.nextFloat() < 0.5F) {
				say(level, v, v.isBaby() ? "watch.child" : "watch", Speech.YELLOW, m.a);
				calls++;
			}
		}
	}

	/** A guard of the realm near enough to see a fight steps in: they're told to break it up. */
	private static @Nullable LivingEntity guard(ServerLevel level, Meeting m) {
		if (Unrest.looksAway(m.faction)) {
			// (a night when anger spills over: the guards have somewhere else to be)
			return null;
		}
		List<LivingEntity> guards = level.getEntitiesOfClass(LivingEntity.class, m.a.getBoundingBox().inflate(GUARD_RANGE),
			e -> e.isAlive() && e instanceof Worker w && w.role() == Folk.GUARD && w.factionId() == m.faction && e.hasLineOfSight(m.a));
		if (guards.isEmpty()) {
			return null;
		}
		LivingEntity g = guards.getFirst();
		say(level, g, "guard", Speech.GOLD, m.a);
		return g;
	}

	/** The meeting's done: they think the more (or less) of each other for it, and a grudge may come to more. */
	private static boolean finish(ServerLevel level, Meeting m, long now) {
		RandomSource random = level.getRandom();
		shift(m.a, m.b, m.kind.regard);
		if (!m.kind.sour()) {
			// (0.7.109) friends talk: of what they've seen players do, too
			Recollections.share(m.a, m.b, random);
			Recollections.share(m.b, m.a, random);
		}
		if (m.kind.sour() && !m.ambush) {
			// (0.7.21) a bitter enough grudge looks for someone to settle it
			Grudges.brew(level, m.a, m.b, m.faction);
		}
		int moodBy = m.kind == Kind.FIGHT ? -3 : m.kind.sour() ? -1 : m.kind.regard >= 4 ? 2 : 1;
		McaCompat.cheer(m.a, moodBy);
		McaCompat.cheer(m.b, moodBy);
		if (m.c != null && m.cArrived) {
			// ((t1) the third warms to the other two a little, as they to each other)
			shift(m.c, m.a, 1);
			shift(m.c, m.b, 1);
			McaCompat.cheer(m.c, 1);
		}
		switch (m.kind) {
			case FIGHT -> {
				// (whoever took the more blows has the last, sore word; brought low by it, tears)
				Villager loser = m.aHits >= m.bHits ? m.b : m.a;
				if (!Chats.sorrow(level, loser, LOST_GLOOM)) {
					Speech.chat(level, loser, Component.translatable(Rulers.herHere("neighbours.jaymoskingdoms.fight.lost." + deal("fight.lost", random), loser),
						(loser == m.a ? m.b : m.a).getDisplayName()), Speech.RED, m.colour, SPEECH_RANGE);
				}
			}
			case SNUB -> Chats.sorrow(level, m.a, SNUBBED_GLOOM);
			case GREET -> {
				if (random.nextFloat() < GREET_TO_CHAT) {
					m.kind = Kind.CHAT;
					m.beats = m.kind.beats;
					m.beat = 0;
					m.next = now + BEAT;
					return true;
				}
			}
			case PROPOSE -> {
				if (McaCompat.marry(m.a, m.b)) {
					say(level, m.a, "wed", Speech.GOLD, m.b);
					// a wedding in a realm's town: its sky is lit that night
					Celebrations.hold(level, Factions.around(level.getServer(), level, m.a.blockPosition(), Economy.POPULATION_RANGE),
						Celebrations.WEDDING_TICKS);
					level.sendParticles(ParticleTypes.HEART, m.a.getX(), m.a.getY() + 2.0, m.a.getZ(), 10, 0.6, 0.4, 0.6, 0.0);
				}
			}
			case ARGUE, SHOVE -> {
				if (regard(m.a, m.b) <= HATE && random.nextFloat() < ESCALATE * Math.max(Temperaments.escalation(m.a), Temperaments.escalation(m.b))) {
					m.kind = m.kind == Kind.ARGUE ? Kind.SHOVE : Kind.FIGHT;
					m.beats = m.kind.beats;
					m.beat = 0;
					m.next = now + BEAT / 2;
					return true;
				}
			}
			default -> {
			}
		}
		return false;
	}

	private static void end(ServerLevel level, Meeting m, long now) {
		MEETING.remove(m.a.getUUID(), m);
		MEETING.remove(m.b.getUUID(), m);
		RandomSource random = level.getRandom();
		// ((t1) a word in passing leaves them free again sooner: it was hardly a meeting)
		int least = m.kind == Kind.PASS ? REST_MIN / 3 : REST_MIN;
		RESTING.put(m.a.getUUID(), now + least + random.nextInt(REST_MORE));
		RESTING.put(m.b.getUUID(), now + least + random.nextInt(REST_MORE));
		if (m.c != null) {
			MEETING.remove(m.c.getUUID(), m);
			RESTING.put(m.c.getUUID(), now + least + random.nextInt(REST_MORE));
		}
	}

	/**
	 * (t1) "in twos and threes": a friendly meeting (a greeting, a chat, a joke, a bite together) that has just come
	 * together draws, now and then, a free friend of both from near by, who comes and stands with them.
	 */
	private static void third(ServerLevel level, Meeting m) {
		if (m.kind != Kind.GREET && m.kind != Kind.CHAT && m.kind != Kind.JOKE && m.kind != Kind.MEAL || level.getRandom().nextFloat() >= THIRD_CHANCE) {
			return;
		}
		long t = Royals.timeOfDay(level);
		Villager best = null;
		double bestD = THIRD_NEAR * THIRD_NEAR;
		for (Villager o : level.getEntitiesOfClass(Villager.class, m.a.getBoundingBox().inflate(THIRD_NEAR), o -> o != m.a && o != m.b && o.isAlive())) {
			double d = o.distanceToSqr(m.a);
			if (d < bestD && free(o, t) && still(o) && regard(o, m.a) >= 0 && regard(o, m.b) >= 0) {
				best = o;
				bestD = d;
			}
		}
		if (best != null) {
			m.c = best;
			MEETING.put(best.getUUID(), m);
			best.getNavigation().stop();
		}
	}

	/** (t1) The third comes to stand with the two, the three of them in a ring; once there, still, and turned to the talk. */
	private static void joining(Meeting m) {
		Villager c = m.c;
		if (c == null) {
			return;
		}
		if (!still(c) || c.distanceToSqr(m.a) > APART * APART) {
			MEETING.remove(c.getUUID(), m);
			m.c = null;
			return;
		}
		Vec3 mid = m.a.position().add(m.b.position()).scale(0.5);
		Vec3 across = m.b.position().subtract(m.a.position()).multiply(1, 0, 1);
		across = across.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : across.normalize();
		Vec3 side = new Vec3(-across.z, 0, across.x);
		if (side.dot(c.position().subtract(mid)) < 0) {
			side = side.scale(-1);
		}
		Vec3 spot = mid.add(side.scale(1.5));
		if (!m.cArrived) {
			if (c.position().distanceToSqr(spot) > 1.2 * 1.2) {
				BehaviorUtils.setWalkAndLookTargetMemories(c, BlockPos.containing(spot), WALK, 0);
				return;
			}
			m.cArrived = true;
		}
		hold(c, m.beat % 2 == 0 ? m.a : m.b);
	}

	// ---- talk --------------------------------------------------------------------------------------------------------

	private static void say(ServerLevel level, Villager speaker, Villager to, Meeting m, String part) {
		String family = m.kind.key() + "." + part;
		Speech.chat(level, speaker, Component.translatable(Rulers.herHere("neighbours.jaymoskingdoms." + family + "." + deal(family, level.getRandom()), speaker),
			to.getDisplayName()), m.kind.sour() ? m.kind.color : Speech.WHITE, m.colour, SPEECH_RANGE);
	}

	/** {@code speaker} says one of family {@code family}'s lines (to {@code to}, whose name a line may use). */
	static void say(ServerLevel level, LivingEntity speaker, String family, int color, LivingEntity to) {
		Speech.say(level, speaker, Component.translatable(Rulers.herHere("neighbours.jaymoskingdoms." + family + "." + deal(family, level.getRandom()), speaker),
			to.getDisplayName()), color, SPEECH_RANGE);
	}

	/** The next of {@code family}'s lines, a fresh shuffle when the deck runs out. */
	private static int deal(String family, RandomSource random) {
		ArrayDeque<Integer> deck = DECKS.computeIfAbsent(family, k -> new ArrayDeque<>());
		if (deck.isEmpty()) {
			List<Integer> all = new ArrayList<>();
			for (int i = 0; i < LINES; i++) {
				all.add(i);
			}
			Collections.shuffle(all, new java.util.Random(random.nextLong()));
			deck.addAll(all);
		}
		return deck.poll();
	}

	private static void sound(ServerLevel level, LivingEntity v, SoundEvent sound, float volume) {
		level.playSound(null, v.getX(), v.getY(), v.getZ(), sound, SoundSource.NEUTRAL, volume, v.isBaby() ? 1.5F : 0.9F + level.getRandom().nextFloat() * 0.2F);
	}

	private static void particles(ServerLevel level, LivingEntity v, ParticleOptions particle, int count) {
		level.sendParticles(particle, v.getX(), v.getY() + v.getBbHeight() + 0.3, v.getZ(), count, 0.3, 0.2, 0.3, 0.0);
	}

	// ---- the test command --------------------------------------------------------------------------------------------

	/**
	 * {@code /kingdom neighbours [kind]} (ops): the two grown villagers nearest you meet now ({@code kind}, if given, else
	 * what their regard makes it), and you're told what they think of each other.
	 */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("neighbours").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> force(c.getSource(), null))
			.then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests((c, b) -> {
				for (Kind k : Kind.values()) {
					b.suggest(k.key());
				}
				b.suggest("grudge_beat");
				b.suggest("grudge_lure");
				return b.buildFuture();
			}).executes(c -> {
				String name = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind").toUpperCase(Locale.ROOT);
				if (name.startsWith("GRUDGE_")) {
					return grudge(c.getSource(), name.equals("GRUDGE_BEAT"));
				}
				for (Kind k : Kind.values()) {
					if (k.name().equals(name)) {
						return force(c.getSource(), k);
					}
				}
				c.getSource().sendFailure(Component.translatable("neighbours.jaymoskingdoms.command.unknown", name.toLowerCase(Locale.ROOT)));
				return 0;
			}));
	}

	/** (0.7.21) The nearest grown villager comes to hate the next nearest, and has a grudge quest for you. */
	private static int grudge(CommandSourceStack source, boolean beating) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		if (!(player.level() instanceof ServerLevel level)) {
			return 0;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(MEET_RANGE), v -> v.isAlive() && !v.isBaby());
		near.sort((x, y) -> Double.compare(x.distanceToSqr(player), y.distanceToSqr(player)));
		if (near.size() < 2 || !Grudges.force(level, near.get(0), near.get(1), beating)) {
			source.sendFailure(Component.translatable("neighbours.jaymoskingdoms.command.nobody"));
			return 0;
		}
		source.sendSuccess(() -> Component.translatable("neighbours.jaymoskingdoms.command.grudge", near.get(0).getDisplayName(), near.get(1).getDisplayName())
			.withStyle(ChatFormatting.GRAY), false);
		return 1;
	}

	private static int force(CommandSourceStack source, @Nullable Kind kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		if (!(player.level() instanceof ServerLevel level)) {
			return 0;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(MEET_RANGE),
			v -> v.isAlive() && !v.isBaby() && !MEETING.containsKey(v.getUUID()));
		near.sort((x, y) -> Double.compare(x.distanceToSqr(player), y.distanceToSqr(player)));
		if (near.size() < 2) {
			source.sendFailure(Component.translatable("neighbours.jaymoskingdoms.command.nobody"));
			return 0;
		}
		Villager a = near.get(0), b = near.get(1);
		Faction f = Factions.around(level.getServer(), level, a.blockPosition(), Villages.VILLAGE_RADIUS);
		Kind k = kind != null ? kind : choose(level, a, b, Royals.timeOfDay(level));
		RESTING.remove(a.getUUID());
		RESTING.remove(b.getUUID());
		begin(level, f != null ? f.id() : -1, a, b, k, level.getGameTime());
		int r = regard(a, b);
		source.sendSuccess(() -> Component.translatable("neighbours.jaymoskingdoms.command.meet", a.getDisplayName(), b.getDisplayName(), r, k.key())
			.withStyle(ChatFormatting.GRAY), false);
		return 1;
	}
}
