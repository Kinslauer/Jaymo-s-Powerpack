package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-18): "you should be able to ask them the way to their home, there is a chance they dont know". Ask the
 * Way has a "Your Home" row ({@link Directions.Place#HOME}), for anyone (pick h1):
 * <ul>
 * <li>in their own town they point you to their house, or walk you there ({@link Directions#find});</li>
 * <li>away from it (a freed captive, a wayfarer, someone met on the road) they tell you which way their home town lies
 * and how far;</li>
 * <li>(h2) a freed captive can be lost: sure of the way within {@link #SURE} of home, less likely the farther they were
 * taken, most not past {@link #LOST_FAR}, and a child seldom. They say they don't know the way from here; asked again
 * nearer home they know the land, and say so of their own accord as you walk ({@link #onTheWay});</li>
 * <li>(h3) a lost one brought into any town asks a local, who knows the towns of their own land, and tells you the way;</li>
 * <li>(h4) pointing needs no words: one who doesn't share your tongue turns and points (a gesture anyone follows), and
 * the rest is in their tongue, heard word by word ({@link Languages#heard}).</li>
 * </ul>
 */
final class HomeWay {
	/** Ask the Way's place, and its command ({@code way.home}). */
	static final String KEY = "home";
	/** Further than this from their bed (blocks), they're away from home: they tell you which way their town lies. */
	static final double AWAY = 192.0;
	/** A freed captive is sure of the way home within this (blocks); a child only within this. */
	static final double SURE = 300.0, CHILD_SURE = 64.0;
	/** Past this (blocks) only this share still know the way; a child's chance is this share of a grown one's. */
	static final double LOST_FAR = 1500.0;
	static final float FAR_CHANCE = 0.1F, CHILD_SHARE = 0.2F;
	/** A local knows the way to towns of their own realm, and to any whose seat is within this of their town's (blocks). */
	static final double LOCAL_KNOWS = 1500.0;
	/** How near (blocks) a local must be for a lost one to ask them. */
	static final double LOCAL_RANGE = 24.0;
	/** The local answers this long after being asked, and the lost one turns to you this long after that (ticks). */
	static final long ANSWER_AFTER = 40L, TELL_AFTER = 50L;
	/** How far their words carry when they ask in the street (blocks). */
	static final double ASK_RANGE = 16.0;
	/** Past {@link Directions#FAR}, how far home is, in paces, is rounded to this. */
	static final int FAR_ROUND = 50;
	static final int LINES = 3;

	/** A lost one asking the way in a town: who they asked, of what town, whether they knew, and when. */
	private record Asking(UUID local, int town, boolean knows, long at, int step) {
	}

	/** Lost ones asking in a town now; the town each last asked in (so once a town); who has been lost on the way. */
	private static final Map<UUID, Asking> ASKING = new HashMap<>();
	private static final Map<UUID, Integer> ASKED_IN = new HashMap<>();
	private static final Set<UUID> WERE_LOST = new HashSet<>();

	private HomeWay() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKING.clear();
			ASKED_IN.clear();
			WERE_LOST.clear();
		});
	}

	// ---- asked "Your Home" ------------------------------------------------------------------------------------------

	/**
	 * {@code player} asked {@code v} the way to their home: what they say, or null when they're in their own town (then
	 * {@link Directions} points or walks you to their house, {@link #house}).
	 */
	static @Nullable Component answer(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		MinecraftServer server = level.getServer();
		Captives.Captive c = v.getAttached(Captives.CAPTIVE);
		if (c != null) {
			Faction home = c.home() >= 0 ? Factions.get(server, c.home()) : null;
			if (home == null || home.fallen()) {
				return gestured(player, v, Component.translatable("directions.jaymoskingdoms.home.gesture.none"), Component.translatable(line("gone", random)));
			}
			return away(level, player, v, home, home.seat(), true, random);
		}
		BlockPos bed = bed(level, v);
		Faction town = bed != null ? Factions.around(server, level, bed, Directions.FIND_RANGE) : null;
		if (town == null && v instanceof Worker w && w.factionId() >= 0) {
			town = Factions.get(server, w.factionId());
		}
		if (town != null && town.fallen()) {
			town = null;
		}
		if (bed == null && town == null) {
			return gestured(player, v, Component.translatable("directions.jaymoskingdoms.home.gesture.none"), Component.translatable(line("none", random)));
		}
		BlockPos to = bed != null ? bed : town.seat();
		if (flat(v.position(), Vec3.atCenterOf(to)) <= AWAY) {
			// (at home: their house, pointed at or walked to)
			return null;
		}
		return away(level, player, v, town, to, false, random);
	}

	/** Their house (their bed) in their own town, for {@link Directions#find}; null if they've none. */
	static Directions.@Nullable Found house(ServerLevel level, Villager v) {
		BlockPos bed = bed(level, v);
		return bed == null ? null : new Directions.Found(bed, null, Component.translatable("directions.jaymoskingdoms.the.home"));
	}

	/**
	 * Away from home: which way {@code town} (or, with none, their lone house at {@code to}) lies and how far, or (a freed
	 * captive, {@code lostable}) that they don't know the way from here.
	 */
	private static Component away(ServerLevel level, ServerPlayer player, Villager v, @Nullable Faction town, BlockPos to, boolean lostable,
		RandomSource random) {
		Vec3 at = Vec3.atCenterOf(to);
		double far = flat(v.position(), at);
		if (lostable && town != null && !knows(v, far)) {
			WERE_LOST.add(v.getUUID());
			return gestured(player, v, Component.translatable("directions.jaymoskingdoms.home.gesture.lost"),
				Component.translatable(line("lost", random), town.name()));
		}
		Component heading = Directions.heading(v.position(), at);
		Directions.pointAt(v, at);
		Component words = town != null ? Component.translatable(line("away", random), town.name(), far(far), heading)
			: Component.translatable(line("away.house", random), Component.empty(), far(far), heading);
		return gestured(player, v, Component.translatable("directions.jaymoskingdoms.home.gesture", heading), words);
	}

	/**
	 * (h4) To one who doesn't follow all their words, the gesture goes first, in *stars*: seen by anyone, while the words
	 * after it are heard word by word ({@code TonguePartialMixin}).
	 */
	static Component gestured(ServerPlayer player, Villager v, Component gesture, Component words) {
		if (Languages.followsAll(player, v)) {
			return words;
		}
		return Component.empty().append(gesture).append(" ").append(words);
	}

	// ---- knowing the way ----------------------------------------------------------------------------------------------

	/** (h2) Whether freed captive {@code v}, {@code far} blocks from home, knows the way from here. */
	static boolean knows(Villager v, double far) {
		if (Boolean.TRUE.equals(v.getAttached(Captives.KNOWS_WAY))) {
			return true;
		}
		double sure = v.isBaby() ? CHILD_SURE : SURE;
		if (far <= sure) {
			return true;
		}
		double chance = far >= LOST_FAR ? FAR_CHANCE : Mth.lerp((far - sure) / (LOST_FAR - sure), 1.0, FAR_CHANCE);
		if (v.isBaby()) {
			chance *= CHILD_SHARE;
		}
		return sense(v) < chance;
	}

	/**
	 * Their own sense of direction, the same every time it's asked (0 to 1, lower is better): so nearer home they know
	 * the land, and once they know it they don't lose it again going the same way.
	 */
	private static double sense(Villager v) {
		UUID id = v.getUUID();
		long h = (id.getMostSignificantBits() ^ id.getLeastSignificantBits()) * 0x9E3779B97F4A7C15L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 11) * 0x1.0p-53;
	}

	/**
	 * Each think of a freed captive following {@code p} home ({@link Captives}): (h3) lost in a town not their own, they
	 * ask a local the way; (h2) lost on the way and come near enough to know the land, they say so.
	 */
	static void onTheWay(ServerLevel level, Villager v, Faction home, @Nullable Faction here, ServerPlayer p, long now) {
		UUID id = v.getUUID();
		Asking asking = ASKING.get(id);
		if (asking != null) {
			ask(level, v, home, p, asking, now);
			return;
		}
		if (Boolean.TRUE.equals(v.getAttached(Captives.KNOWS_WAY))) {
			return;
		}
		Vec3 seat = Vec3.atCenterOf(home.seat());
		double far = flat(v.position(), seat);
		if (knows(v, far)) {
			v.setAttached(Captives.KNOWS_WAY, true);
			if (WERE_LOST.remove(id)) {
				// (they know the land now)
				Directions.pointAt(v, seat);
				Speech.tell(level, v, p, Component.translatable(line("recognise", level.getRandom()), home.name(), far(far),
					Directions.heading(v.position(), seat)), Speech.WHITE);
			}
			return;
		}
		WERE_LOST.add(id);
		if (here == null || here.id() == home.id() || Integer.valueOf(here.id()).equals(ASKED_IN.get(id))) {
			return;
		}
		Villager local = local(level, v);
		if (local == null) {
			return;
		}
		ASKED_IN.put(id, here.id());
		boolean knows = sameRealm(level.getServer(), here, home) || flat(Vec3.atCenterOf(here.seat()), seat) <= LOCAL_KNOWS;
		ASKING.put(id, new Asking(local.getUUID(), here.id(), knows, now, 0));
		Captives.face(v, local);
		Speech.say(level, v, Component.translatable(line("ask_local", level.getRandom()), home.name()), Speech.WHITE, ASK_RANGE);
	}

	/** The asking goes on: the local answers, then the lost one tells you what they heard. */
	private static void ask(ServerLevel level, Villager v, Faction home, ServerPlayer p, Asking asking, long now) {
		UUID id = v.getUUID();
		RandomSource random = level.getRandom();
		net.minecraft.world.entity.Entity local = level.getEntity(asking.local());
		Vec3 seat = Vec3.atCenterOf(home.seat());
		if (asking.step() == 0) {
			if (now - asking.at() < ANSWER_AFTER) {
				return;
			}
			if (!(local instanceof Villager l) || !l.isAlive() || l.distanceTo(v) > LOCAL_RANGE * 1.5) {
				// (they walked off before answering: ask someone else)
				ASKING.remove(id);
				ASKED_IN.remove(id);
				return;
			}
			l.getLookControl().setLookAt(v, 30.0F, 30.0F);
			Component said = asking.knows()
				? Component.translatable(line("local.knows", random), home.name(), far(flat(l.position(), seat)), Directions.heading(l.position(), seat))
				: Component.translatable(line("local.unknown", random), home.name());
			if (asking.knows()) {
				Directions.pointAt(l, seat);
			}
			Speech.say(level, l, said, Speech.WHITE, ASK_RANGE);
			ASKING.put(id, new Asking(asking.local(), asking.town(), asking.knows(), now, 1));
			return;
		}
		if (now - asking.at() < TELL_AFTER) {
			return;
		}
		ASKING.remove(id);
		Captives.face(v, p);
		if (asking.knows()) {
			v.setAttached(Captives.KNOWS_WAY, true);
			WERE_LOST.remove(id);
			Directions.pointAt(v, seat);
			Speech.tell(level, v, p, Component.translatable(line("learned", random), home.name(), far(flat(v.position(), seat)),
				Directions.heading(v.position(), seat)), Speech.WHITE);
		} else {
			Speech.tell(level, v, p, Component.translatable(line("learned.none", random), home.name()), Speech.WHITE);
		}
	}

	/** The nearest grown townsperson to {@code v} who can be asked (not a captive, not downed, not asleep), or null. */
	private static @Nullable Villager local(ServerLevel level, Villager v) {
		Villager best = null;
		double bestD = LOCAL_RANGE * LOCAL_RANGE;
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(LOCAL_RANGE))) {
			if (o == v || !o.isAlive() || o.isBaby() || o.isSleeping() || Downed.isDowned(o) || o.hasAttached(Captives.CAPTIVE)) {
				continue;
			}
			double d = o.distanceToSqr(v);
			if (d < bestD) {
				best = o;
				bestD = d;
			}
		}
		return best;
	}

	/** {@code a} and {@code b} answer to the same crown (each one's topmost overlord, or itself). */
	private static boolean sameRealm(MinecraftServer server, Faction a, Faction b) {
		return top(server, a) == top(server, b);
	}

	private static int top(MinecraftServer server, Faction f) {
		Faction at = f;
		for (int i = 0; i < 8 && at.overlord() >= 0; i++) {
			Faction up = Factions.get(server, at.overlord());
			if (up == null) {
				break;
			}
			at = up;
		}
		return at.id();
	}

	// ---- their words ----------------------------------------------------------------------------------------------------

	/** Their bed, if it's in this level. */
	private static @Nullable BlockPos bed(ServerLevel level, Villager v) {
		return McaCompat.home(v).filter(g -> g.dimension() == level.dimension()).map(GlobalPos::pos).orElse(null);
	}

	/** Distance along the ground (blocks). */
	static double flat(Vec3 a, Vec3 b) {
		double dx = b.x - a.x, dz = b.z - a.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** How far, as they'd say it: a stone's throw, or about so many paces (rounded to {@link #FAR_ROUND} past a long walk). */
	static Component far(double blocks) {
		if (blocks <= Directions.FAR) {
			return Directions.distance(blocks);
		}
		return Component.translatable("directions.jaymoskingdoms.dist.paces", Math.round(blocks / FAR_ROUND) * FAR_ROUND);
	}

	private static String line(String kind, RandomSource random) {
		return "directions.jaymoskingdoms.home." + kind + "." + random.nextInt(LINES);
	}
}
