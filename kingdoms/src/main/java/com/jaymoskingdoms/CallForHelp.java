package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Pilgrims;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import com.mojang.serialization.Codec;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks, wave 6): calling for help from a camp's chains, and the road patrols that
 * might hear it.
 * <ul>
 * <li><b>Who can hear or see you</b>: anyone passing near the camp: a realm's guards (a patrol, or any of its guards about),
 * a caravan's guards, or travellers (a drifter, a pilgrim, a road trader, an adventurer).</li>
 * <li><b>Road patrols</b> ({@link #patrols}): every few days a handful of the nearest realm's guards walk the road past a
 * camp that lies near one, while it holds a player in chains. They come from up the road, walk past and go on.</li>
 * <li><b>How you call</b>: a <b>wave</b> (the ] wheel's Wave, {@link #waved}), silent, to someone within
 * {@link #WAVE_SEEN} blocks who can see you and whom you face; or a <b>shout</b> ("Help!" on the hail wheel, {@link #shouted}),
 * heard within {@link #SHOUT_HEARD} blocks. The camp hears a shout too: its sleepers may wake, and a captor near gags you
 * for it ({@link CaptiveConduct}).</li>
 * <li><b>Who comes</b>: a realm's guards, unless that realm hates you (at war with you, or at {@link Reputation#HOSTILE}).
 * A caravan's guards, if the camp's band is small ({@link #BAND_SMALL}); a big one, they go on and tell the nearest realm,
 * whose guards come within the day ({@link Word}). Travellers ask what it's worth to them, and come if you call again,
 * which is your promise of a reward ({@link #REWARD}).</li>
 * <li><b>The fight</b> ({@link Rescue}): they go at the camp as a band. If they win (none of its people left on their feet
 * near), every captive's chain is broken, and you owe them: realm guards (or a village's caravan's), a favour to their
 * realm ({@link Captives#indebt}); travellers, the reward, taken on the spot. If they lose (all of them down), the camp
 * is angry and you're beaten for it.</li>
 * </ul>
 * A realm told where a camp is by one who got away marches on it ({@link #march}); that is saved, on whoever told it.
 * Rescues, words and patrols aren't saved: after a restart those called men that are left go home (they vanish when loaded).
 */
public final class CallForHelp {
	/** A wave is seen this far; a shout heard this far. */
	static final double WAVE_SEEN = 32.0, SHOUT_HEARD = 48.0;
	/** You face someone you wave at if they're within this of the middle of your view (cosine of the angle off it). */
	static final double FACING = 0.7;
	/** The camp's reach about its middle: its people this near fight, and a band of at most this many on their feet is small. */
	static final double CAMP_REACH = 40.0;
	static final int BAND_SMALL = 4;
	/** Calls this close together count as one (ticks). */
	static final int CALL_GAP = 60;
	/** Travellers wait this long for your promise (ticks), and take this much for their trouble (emeralds' worth). */
	static final int PROMISE_WAIT = 1200, REWARD = 6;
	/** Word carried to the nearest realm arrives this long after (ticks); a realm this far from the camp is too far to send. */
	static final int WORD_LEAST = 4000, WORD_MOST = 20000;
	static final double REALM_REACH = 1024.0;
	/** Word not acted on within a day is dropped. */
	static final long WORD_LAPSE = 24000L;
	/** A realm sends this many guards on word of a captive; they set out this far from the camp's middle. */
	static final int SENT_LEAST = 4, SENT_MOST = 5;
	static final double SENT_FROM = 56.0;
	/** A rescue gives up after this long (ticks); a rescuer looks for a fight this far round himself. */
	static final long RESCUE_TICKS = 6000L;
	static final double FIGHT_RANGE = 24.0;
	/** Road patrols: looked for this often (ticks), the chance each look for each camp holding a player, how near the road must pass. */
	static final int PATROL_EVERY = 1200;
	static final float PATROL_CHANCE = 0.02F;
	static final double ROAD_NEAR = 80.0;
	/** A patrol's walk: from this many road points before the nearest to as many after (a road's points are {@link Roads#STEP} apart). */
	static final int PATROL_SPAN = 15, PATROL_EVERY_POINT = 3;
	static final int PATROL_LEAST = 3, PATROL_MOST = 4;
	/** A patrol gives up its walk after this long, and its men are gone only with no player this near. */
	static final long PATROL_TICKS = 6000L, GIVE_UP_TICKS = 12000L;
	static final double VANISH_RANGE = 32.0;
	/** Driven this often (ticks). */
	static final int TICK = 10;
	/** The tasks of the men a rescue or a patrol brings. */
	static final String RESCUE_TASK = "rescue", PATROL_TASK = "patrol";
	/** Lines for each. */
	static final int LINES = 2;
	static final double WALK_SPEED = 0.6, RUN_SPEED = 1.0, WAYPOINT = 12.0;

	enum Kind {
		GUARDS("guards"), CARAVAN("caravan"), TRAVELLERS("travellers");

		final String key;

		Kind(String key) {
			this.key = key;
		}
	}

	/** Those who answered a call, going at camp {@code camp}: men, and which of them were brought only for this (they go after). */
	private static final class Rescue {
		final int camp;
		final BlockPos center;
		final Kind kind;
		/** The realm (or village) they serve, or -1 (travellers). */
		final int faction;
		final UUID caller;
		final List<UUID> men = new ArrayList<>();
		final Set<UUID> brought = new HashSet<>();
		/** Where each man's own home was, to give it back. */
		final Map<UUID, Home> homes = new HashMap<>();
		final long started;
		boolean roused;
		/** A realm's march on a camp it was told of ({@link #march}). */
		boolean told;
		/** Over: the men going home ({@link #home}, set) or gone. */
		@Nullable BlockPos home;
		long endedAt;

		Rescue(int camp, BlockPos center, Kind kind, int faction, UUID caller, long now) {
			this.camp = camp;
			this.center = center;
			this.kind = kind;
			this.faction = faction;
			this.caller = caller;
			this.started = now;
		}
	}

	private record Home(@Nullable BlockPos at, int radius) {
	}

	/**
	 * A caravan's word of a captive, on its way to realm {@code realm}: due at {@code at}. {@code told}: one who got away told its
	 * guards where the camp is ({@link #march}), and it goes whether or not anyone is still in its chains.
	 */
	private record Word(int camp, int realm, UUID caller, long at, long lapse, boolean told) {
	}

	/** On whoever told a realm's guards where a camp is: camp, realm, when they set out and by when they've been (game time). Saved, so a restart doesn't undo it. */
	private static final AttachmentType<List<Long>> MARCH = AttachmentRegistry.create(JaymosKingdoms.id("camp_march"),
		builder -> builder.persistent(Codec.LONG.listOf()).copyOnDeath());
	/** The guards are on the camp this long after they're told, wait about a day for you to be there, and come in this number. */
	static final int MARCH_LEAST = 12000, MARCH_MOST = 20000, MARCH_FEW = 6, MARCH_MANY = 8;
	/** With nobody there to see it: the chance they beat the camp, and the share of its fighters it loses then. */
	static final float MARCH_WON = 0.65F, MARCH_FALLEN = 0.5F;
	/** The realm's thanks when a camp someone told it of is beaten with them there (reputation). */
	static final int MARCH_REP = 40;

	/** Travellers asked what it's worth to them, waiting on {@code player}'s promise until {@code until}. */
	private record Asked(int camp, List<UUID> who, long until) {
	}

	/** A realm's guards walking the road past camp {@code camp}. */
	private static final class Patrol {
		final int camp;
		final int realm;
		final List<BlockPos> path;
		final List<UUID> men = new ArrayList<>();
		final long started;
		int next;

		Patrol(int camp, int realm, List<BlockPos> path, long now) {
			this.camp = camp;
			this.realm = realm;
			this.path = path;
			this.started = now;
		}
	}

	private static final Map<Integer, Rescue> RESCUES = new HashMap<>();
	private static final List<Word> WORDS = new ArrayList<>();
	private static final Map<UUID, Asked> ASKED = new HashMap<>();
	private static final Map<Integer, Patrol> PATROLS = new HashMap<>();
	private static final Map<UUID, Long> LAST_CALL = new HashMap<>();
	private static final List<Entity> STRAYS = new ArrayList<>();

	private CallForHelp() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("camp march attachment: {}", MARCH);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> marching(handler.player));
		ServerTickEvents.END_SERVER_TICK.register(CallForHelp::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Worker w && (RESCUE_TASK.equals(w.task()) || PATROL_TASK.equals(w.task())) && !ours(entity.getUUID())) {
				STRAYS.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RESCUES.clear();
			WORDS.clear();
			ASKED.clear();
			PATROLS.clear();
			LAST_CALL.clear();
			STRAYS.clear();
		});
	}

	private static boolean ours(UUID id) {
		for (Rescue r : RESCUES.values()) {
			if (r.men.contains(id)) {
				return true;
			}
		}
		for (Patrol p : PATROLS.values()) {
			if (p.men.contains(id)) {
				return true;
			}
		}
		return false;
	}

	/** {@code mob} is one of those answering a call for help, or of a road patrol. */
	static boolean member(Entity mob) {
		return ours(mob.getUUID());
	}

	// ---- calling ---------------------------------------------------------------------------------------------------------

	/** {@code player} waved (the ] wheel's Wave): in chains, a silent call to whoever sees it and is faced. */
	public static void waved(ServerPlayer player) {
		if (StoryHard.shackled(player)) {
			call(player, false);
		}
	}

	/** {@code player} shouted for help ({@link Hails.Act#HELP}): the camp hears it too. */
	static void shouted(ServerPlayer player) {
		if (!StoryHard.shackled(player)) {
			return;
		}
		ServerLevel level = player.level();
		CampNights.noise(level, player.position(), true);
		call(player, true);
		// (a captor near hears it: gagged for it)
		CaptiveConduct.actUp(player, "shouted");
	}

	private static void call(ServerPlayer player, boolean shout) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST_CALL.get(player.getUUID());
		int camp = StoryHard.shackleCamp(player);
		if (camp < 0 || last != null && now - last < CALL_GAP || Downed.isDowned(player)) {
			return;
		}
		LAST_CALL.put(player.getUUID(), now);
		if (RESCUES.containsKey(camp)) {
			// (they're on their way already)
			return;
		}
		MinecraftServer server = level.getServer();
		List<Mob> heard = hearers(player, camp, shout);
		// a realm's guards first
		Map<Integer, List<Mob>> guards = new HashMap<>();
		List<Mob> caravan = new ArrayList<>();
		List<Mob> travellers = new ArrayList<>();
		for (Mob m : heard) {
			if (m instanceof Worker w && w.role() == Folk.GUARD) {
				Faction f = Factions.get(server, w.factionId());
				if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
					continue;
				}
				if (Caravans.TASK.equals(w.task())) {
					caravan.add(m);
				} else if (f.type().isRealm() || f.type() == FactionType.VILLAGE) {
					guards.computeIfAbsent(f.id(), k -> new ArrayList<>()).add(m);
				}
			} else if (traveller(m)) {
				travellers.add(m);
			}
		}
		RandomSource random = level.getRandom();
		BlockPos center = center(server, camp);
		for (Map.Entry<Integer, List<Mob>> e : guards.entrySet()) {
			Faction f = Factions.get(server, e.getKey());
			Mob captain = e.getValue().getFirst();
			if (f == null) {
				continue;
			}
			if (hates(player, f)) {
				say(level, captain, "refuse.guards." + random.nextInt(LINES), Speech.YELLOW);
				continue;
			}
			say(level, captain, "coming.guards." + random.nextInt(LINES), Speech.GOLD);
			start(level, camp, center, Kind.GUARDS, f.id(), player, e.getValue(), Set.of(), now);
			return;
		}
		if (!caravan.isEmpty()) {
			Mob captain = caravan.getFirst();
			int faction = captain instanceof Worker w ? w.factionId() : -1;
			if (band(level, camp, center) <= BAND_SMALL) {
				say(level, captain, "coming.caravan." + random.nextInt(LINES), Speech.GOLD);
				start(level, camp, center, Kind.CARAVAN, faction, player, caravan, Set.of(), now);
				return;
			}
			// (too many of them: they go on, and tell the nearest realm)
			Faction realm = nearestRealm(server, center, player);
			if (realm == null) {
				say(level, captain, "word.none." + random.nextInt(LINES), Speech.YELLOW);
			} else {
				Speech.say(level, captain, Component.translatable("speech.jaymoskingdoms.rescue.word.realm." + random.nextInt(LINES), realm.name()), Speech.YELLOW, SHOUT_HEARD);
				WORDS.removeIf(w -> w.camp() == camp && w.caller().equals(player.getUUID()));
				WORDS.add(new Word(camp, realm.id(), player.getUUID(), now + WORD_LEAST + random.nextInt(WORD_MOST - WORD_LEAST), now + WORD_LAPSE, false));
			}
			return;
		}
		if (!travellers.isEmpty()) {
			Asked asked = ASKED.get(player.getUUID());
			if (asked != null && asked.camp() == camp && asked.until() >= now) {
				// (called again: that's a promise)
				List<Mob> coming = new ArrayList<>();
				for (Mob m : travellers) {
					if (asked.who().contains(m.getUUID())) {
						coming.add(m);
					}
				}
				if (!coming.isEmpty()) {
					ASKED.remove(player.getUUID());
					say(level, coming.getFirst(), "promised.travellers." + random.nextInt(LINES), Speech.GOLD);
					start(level, camp, center, Kind.TRAVELLERS, -1, player, coming, Set.of(), now);
					return;
				}
			}
			ASKED.put(player.getUUID(), new Asked(camp, travellers.stream().map(Entity::getUUID).toList(), now + PROMISE_WAIT));
			say(level, travellers.getFirst(), "ask.travellers." + random.nextInt(LINES), Speech.YELLOW);
		}
	}

	/**
	 * Who hears {@code player}'s call: those on their feet and awake, not the camp's own nor in chains; a shout within
	 * {@link #SHOUT_HEARD}; a wave within {@link #WAVE_SEEN}, only by one who can see them and whom they face.
	 */
	private static List<Mob> hearers(ServerPlayer player, int camp, boolean shout) {
		double range = shout ? SHOUT_HEARD : WAVE_SEEN;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(range), m -> {
			if (!m.isAlive() || m.isNoAi() || m.isSleeping() || Downed.isDowned(m) || Captives.bound(m) || m.isBaby()
				|| CaptiveConduct.captor(m, camp) || member(m) && !PATROL_TASK.equals(task(m)) || m.distanceToSqr(player) > range * range) {
				return false;
			}
			if (shout) {
				return true;
			}
			Vec3 to = m.getEyePosition().subtract(eye);
			return to.lengthSqr() > 0.0 && to.normalize().dot(look) >= FACING && Exposure.sees(m, player, WAVE_SEEN);
		});
	}

	private static String task(Mob m) {
		return m instanceof Worker w ? w.task() : "";
	}

	/** {@code m} is a traveller of the roads: a drifter, a pilgrim, a road trader, an adventurer. */
	private static boolean traveller(Mob m) {
		return Drifters.is(m) || Pilgrims.is(m) || RoadTraders.is(m) || Adventurers.is(m);
	}

	/** Realm {@code f} won't lift a finger for {@code player}: at war with them, or hating them. */
	private static boolean hates(ServerPlayer player, Faction f) {
		return Wars.enemy(player, f) || Reputation.get(player, f.id()) <= Reputation.HOSTILE;
	}

	/** The nearest realm to {@code at}, within {@link #REALM_REACH}, that doesn't hate {@code player}; or null. */
	private static @Nullable Faction nearestRealm(MinecraftServer server, BlockPos at, @Nullable ServerPlayer player) {
		Faction best = null;
		double bestD = REALM_REACH * REALM_REACH;
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen() || player != null && hates(player, f)) {
				continue;
			}
			double d = f.seat().distSqr(at);
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	/** Camp {@code camp}'s middle. */
	private static BlockPos center(MinecraftServer server, int camp) {
		Camps.CampData data = Camps.data(server, camp);
		if (data != null) {
			return data.center();
		}
		Faction f = Factions.get(server, camp);
		return f == null ? BlockPos.ZERO : f.seat();
	}

	/** Camp {@code camp}'s people on their feet about its middle (asleep or not). */
	private static List<Mob> campers(ServerLevel level, int camp, BlockPos center) {
		return level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(CAMP_REACH), m -> m.isAlive() && !m.isNoAi()
			&& !Downed.isDowned(m) && !Captives.bound(m) && CaptiveConduct.captor(m, camp) && !member(m));
	}

	/** How many of camp {@code camp}'s people are up and awake about its middle: its band, as a passer-by would count it. */
	private static int band(ServerLevel level, int camp, BlockPos center) {
		int n = 0;
		for (Mob m : campers(level, camp, center)) {
			if (!m.isSleeping() && !CampNights.asleep(m)) {
				n++;
			}
		}
		return n;
	}

	private static void say(ServerLevel level, Mob who, String key, int color) {
		Speech.urgent(level, who, Component.translatable("speech.jaymoskingdoms.rescue." + key), color, SHOUT_HEARD, CutTalks.Cause.ALARM);
	}

	// ---- the rescue -------------------------------------------------------------------------------------------------------

	private static void start(ServerLevel level, int camp, BlockPos center, Kind kind, int faction, ServerPlayer caller, List<Mob> men,
		Set<UUID> brought, long now) {
		Rescue r = new Rescue(camp, center, kind, faction, caller.getUUID(), now);
		for (Mob m : men) {
			r.men.add(m.getUUID());
			if (m instanceof PathfinderMob pm) {
				r.homes.put(m.getUUID(), new Home(pm.hasHome() ? pm.getHomePosition() : null, pm.hasHome() ? (int)pm.getHomeRadius() : 0));
			}
		}
		r.brought.addAll(brought);
		// (a patrol that answers is no longer walking the road)
		for (Iterator<Patrol> it = PATROLS.values().iterator(); it.hasNext();) {
			Patrol p = it.next();
			for (UUID id : r.men) {
				if (p.men.remove(id)) {
					r.brought.add(id);
				}
			}
			if (p.men.isEmpty()) {
				it.remove();
			}
		}
		RESCUES.put(camp, r);
		JaymosKingdoms.LOGGER.info("{} called for help at camp {}: {} {} come", caller.getScoreboardName(), camp, r.men.size(), kind.key);
	}

	private static void drive(ServerLevel level, Rescue r, long now) {
		List<PathfinderMob> men = new ArrayList<>();
		for (UUID id : List.copyOf(r.men)) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
				men.add(m);
			} else if (level.getEntity(id) == null && !r.brought.contains(id)) {
				// (unloaded or gone: one of the passers-by who's no longer about)
				r.men.remove(id);
			}
		}
		if (r.home != null) {
			goHome(level, r, men, now);
			return;
		}
		List<PathfinderMob> standing = men.stream().filter(m -> !Downed.isDowned(m)).toList();
		if (standing.isEmpty()) {
			lost(level, r);
			end(level, r, men, now);
			return;
		}
		List<Mob> campers = campers(level, r.camp, r.center);
		if (campers.isEmpty()) {
			won(level, r, standing.getFirst());
			end(level, r, men, now);
			return;
		}
		if (now - r.started > RESCUE_TICKS) {
			// (they couldn't get at them: they give it up)
			end(level, r, men, now);
			return;
		}
		for (PathfinderMob m : standing) {
			m.setHomeTo(r.center, Raids.RAID_HOME_RADIUS);
			if (!r.roused && Raids.horizontal(m.blockPosition(), r.center) < FIGHT_RANGE) {
				// (they're on the camp: it wakes to them)
				r.roused = true;
				CampNights.noise(level, Vec3.atCenterOf(r.center), true);
				level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 0.8F, 1.4F);
			}
			LivingEntity foe = Rulers.target(m);
			if (foe == null || !foe.isAlive() || Downed.isDowned(foe)) {
				Mob near = campers.stream().filter(c -> c.distanceToSqr(m) < FIGHT_RANGE * FIGHT_RANGE)
					.min(Comparator.comparingDouble(c -> c.distanceToSqr(m))).orElse(null);
				if (near != null) {
					Rulers.charge(m, near);
				} else {
					walk(m, r.center, RUN_SPEED);
				}
			}
		}
	}

	/** The camp beaten: every captive's chain broken, and the one who called owes those who came. */
	private static void won(ServerLevel level, Rescue r, PathfinderMob captain) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		ServerPlayer caller = server.getPlayerList().getPlayer(r.caller);
		ServerPlayer freer = null;
		// ((Andy's pick, 2026-12-08) those who came bandage the freed on the spot: guards to their realm's standard, travellers clean rags)
		String keeper = r.kind == Kind.TRAVELLERS ? CaptiveCare.TRAVELLER
			: CaptiveCare.realmKeeper(server, r.faction >= 0 ? Factions.get(server, r.faction) : null);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.level() == level && StoryHard.shackled(p) && StoryHard.shackleCamp(p) == r.camp) {
				StoryHard.rescued(p);
				CaptiveCare.dressBy(p, keeper);
				freer = freer == null ? p : freer;
			}
		}
		if (caller != null && caller.level() == level) {
			freer = caller;
		}
		if (freer != null) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(r.center).inflate(CAMP_REACH),
				v -> v.isAlive() && Captives.bound(v) && PrisonTalk.campOf(level, v.blockPosition()) == r.camp)) {
				Captives.free(level, freer, v);
			}
		}
		JaymosKingdoms.LOGGER.info("Camp {} beaten by the {} called to it", r.camp, r.kind.key);
		if (caller == null) {
			return;
		}
		// (you owe them)
		Faction f = r.faction >= 0 ? Factions.get(server, r.faction) : null;
		if (r.told) {
			// (their own quarrel, and you showed them the way: nothing owed)
			if (f != null) {
				Reputation.change(caller, f, MARCH_REP);
			}
			say(level, captain, "march.won." + random.nextInt(LINES), Speech.GOLD);
			return;
		}
		switch (r.kind) {
			case GUARDS, CARAVAN -> {
				if (f != null && (f.type().isRealm() || f.type() == FactionType.VILLAGE)) {
					Captives.indebt(caller, f);
					Speech.say(level, captain, Component.translatable("speech.jaymoskingdoms.rescue.won.owe." + random.nextInt(LINES), f.name()), Speech.GOLD, SHOUT_HEARD);
				} else {
					say(level, captain, "won.free." + random.nextInt(LINES), Speech.GOLD);
				}
			}
			case TRAVELLERS -> {
				long want = Money.worth(REWARD);
				long took = Money.chargeUpTo(caller, want);
				if (took >= want) {
					say(level, captain, "won.paid." + random.nextInt(LINES), Speech.GOLD);
				} else {
					say(level, captain, "won.short." + random.nextInt(LINES), Speech.YELLOW);
				}
				if (took > 0L) {
					caller.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rescue.paid", Money.text(caller, took)).withStyle(ChatFormatting.GRAY));
				}
			}
		}
	}

	/** Those who came are all down: the camp is angry, and the one who called them is beaten for it. */
	private static void lost(ServerLevel level, Rescue r) {
		ServerPlayer caller = level.getServer().getPlayerList().getPlayer(r.caller);
		List<Mob> campers = campers(level, r.camp, r.center);
		if (caller == null || !StoryHard.shackled(caller) || StoryHard.shackleCamp(caller) != r.camp || campers.isEmpty()) {
			return;
		}
		Mob captor = campers.stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(caller))).orElseThrow();
		Speech.say(level, captor, Dialects.trShared(captor, "speech.jaymoskingdoms.rescue.lost." + level.getRandom().nextInt(LINES)), Speech.RED, SHOUT_HEARD);
		CaptiveConduct.actUpTo(caller, "called", captor);
	}

	/** The rescue's over: the passers-by go about their business, and those brought for it go home. */
	private static void end(ServerLevel level, Rescue r, List<PathfinderMob> men, long now) {
		for (PathfinderMob m : men) {
			if (!r.brought.contains(m.getUUID())) {
				Home h = r.homes.get(m.getUUID());
				if (h != null && h.at() != null) {
					m.setHomeTo(h.at(), h.radius());
				} else {
					m.clearHome();
				}
				m.setTarget(null);
			}
		}
		r.men.removeIf(id -> !r.brought.contains(id));
		if (r.men.isEmpty()) {
			RESCUES.remove(r.camp);
			return;
		}
		Faction f = r.faction >= 0 ? Factions.get(level.getServer(), r.faction) : null;
		Vec3 away = f == null ? Vec3.atCenterOf(r.center).add(SENT_FROM, 0.0, 0.0)
			: Vec3.atCenterOf(r.center).add(Vec3.atCenterOf(f.seat()).subtract(Vec3.atCenterOf(r.center)).multiply(1.0, 0.0, 1.0).normalize().scale(SENT_FROM * 2.0));
		r.home = BlockPos.containing(away);
		r.endedAt = now;
	}

	/** Those brought for it walk off home, and are gone once nobody sees them go. */
	private static void goHome(ServerLevel level, Rescue r, List<PathfinderMob> men, long now) {
		BlockPos home = r.home;
		for (PathfinderMob m : men) {
			if (Downed.isDowned(m) || Rulers.target(m) != null) {
				continue;
			}
			m.setHomeTo(home, Raids.RAID_HOME_RADIUS);
			walk(m, home, WALK_SPEED);
			if (level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), VANISH_RANGE, false) == null || now - r.endedAt > GIVE_UP_TICKS) {
				r.men.remove(m.getUUID());
				McaCompat.vanish(m);
			}
		}
		if (men.isEmpty() || r.men.isEmpty() || now - r.endedAt > GIVE_UP_TICKS) {
			// (any still lying there are left to come to and wander off; gone when next loaded)
			RESCUES.remove(r.camp);
		}
	}

	private static void walk(PathfinderMob m, BlockPos to, double speed) {
		Vec3 at = m.position();
		Vec3 dir = Vec3.atCenterOf(to).subtract(at);
		double dist = dir.horizontalDistance();
		if (dist < 2.0) {
			return;
		}
		Vec3 step = dist <= WAYPOINT ? Vec3.atCenterOf(to) : at.add(dir.scale(WAYPOINT / dist));
		if (m.getNavigation().isDone() || m.tickCount % 40 == 0) {
			m.getNavigation().moveTo(step.x, step.y, step.z, speed);
		}
	}

	// ---- word to a realm, and the men it sends ---------------------------------------------------------------------------------

	private static void words(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		for (Iterator<Word> it = WORDS.iterator(); it.hasNext();) {
			Word w = it.next();
			if (w.at() > now) {
				continue;
			}
			ServerPlayer caller = server.getPlayerList().getPlayer(w.caller());
			if (w.told() && now > w.lapse()) {
				it.remove();
				if (caller != null) {
					caller.removeAttached(MARCH);
				}
				unseen(level, w, caller);
				continue;
			}
			if (!w.told() && now > w.lapse() || !w.told() && caller != null && (!StoryHard.shackled(caller) || StoryHard.shackleCamp(caller) != w.camp())) {
				// (too late, or they're out of those chains already)
				it.remove();
				continue;
			}
			if (caller == null || caller.level() != level || RESCUES.containsKey(w.camp())) {
				continue;
			}
			Faction realm = Factions.get(server, w.realm());
			if (realm == null || realm.fallen() || hates(caller, realm)) {
				it.remove();
				if (w.told()) {
					caller.removeAttached(MARCH);
				}
				continue;
			}
			BlockPos center = center(server, w.camp());
			Vec3 toward = Vec3.atCenterOf(realm.seat()).subtract(Vec3.atCenterOf(center)).multiply(1.0, 0.0, 1.0);
			toward = toward.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : toward.normalize();
			BlockPos from = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(Vec3.atCenterOf(center).add(toward.scale(SENT_FROM))));
			if (!level.isPositionEntityTicking(from)) {
				// (nobody near enough to see them come: they come when someone is)
				continue;
			}
			it.remove();
			RandomSource random = level.getRandom();
			if (w.told()) {
				caller.removeAttached(MARCH);
			}
			int size = w.told() ? MARCH_FEW + random.nextInt(MARCH_MANY - MARCH_FEW + 1) : SENT_LEAST + random.nextInt(SENT_MOST - SENT_LEAST + 1);
			List<Mob> men = new ArrayList<>();
			for (int i = 0; i < size; i++) {
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
				Worker man = guard(level, realm, at, random.nextFloat() * 360.0F, RESCUE_TASK);
				if (man != null) {
					men.add(man.mob());
				}
			}
			if (men.isEmpty()) {
				continue;
			}
			say(level, men.getFirst(), (w.told() ? "march." : "coming.word.") + random.nextInt(LINES), Speech.GOLD);
			start(level, w.camp(), center, Kind.GUARDS, realm.id(), caller, men, Set.copyOf(men.stream().map(Entity::getUUID).toList()), now);
			RESCUES.get(w.camp()).told = w.told();
		}
	}

	// ---- a realm told where a camp is -------------------------------------------------------------------------------------------

	/** Whether {@code realm} could be sent at camp {@code camp} by {@code player}'s word: the camp stands, near enough, and nobody is on the way already. */
	static boolean mayMarch(MinecraftServer server, ServerPlayer player, int camp, Faction realm) {
		Faction f = Factions.get(server, camp);
		return f != null && !f.fallen() && f.type() == FactionType.BARBARIAN && realm.type().isRealm() && !realm.fallen() && !hates(player, realm)
			&& center(server, camp).distSqr(realm.seat()) <= REALM_REACH * REALM_REACH && !RESCUES.containsKey(camp) && !player.hasAttached(MARCH)
			&& WORDS.stream().noneMatch(w -> w.camp() == camp);
	}

	/**
	 * (Andy's story picks, 2026-12-25: "Guards ask which camp, and act on it") {@code player} told {@code realm}'s guards where camp
	 * {@code camp} is: they march on it within the day. Be near and you go in with them; if nobody is there to see it, it's settled
	 * without you ({@link #unseen}).
	 */
	static void march(ServerLevel level, ServerPlayer player, int camp, Faction realm) {
		if (!mayMarch(level.getServer(), player, camp, realm)) {
			return;
		}
		long at = level.getGameTime() + MARCH_LEAST + level.getRandom().nextInt(MARCH_MOST - MARCH_LEAST);
		WORDS.add(new Word(camp, realm.id(), player.getUUID(), at, at + WORD_LAPSE, true));
		player.setAttached(MARCH, List.of((long)camp, (long)realm.id(), at, at + WORD_LAPSE));
		JaymosKingdoms.LOGGER.info("{} will march on camp {}: {} told its guards the way", realm.name(), camp, player.getScoreboardName());
	}

	/** {@code player} is back: the march their word set off is still on, if a restart forgot it. */
	private static void marching(ServerPlayer player) {
		List<Long> m = player.getAttached(MARCH);
		if (m == null) {
			return;
		}
		if (m.size() != 4) {
			player.removeAttached(MARCH);
		} else if (WORDS.stream().noneMatch(w -> w.told() && w.caller().equals(player.getUUID()))) {
			WORDS.add(new Word(m.get(0).intValue(), m.get(1).intValue(), player.getUUID(), m.get(2), m.get(3), true));
		}
	}

	/** The march came and went with nobody near: the camp is short of men after it, or the guards came home without. Their town talks of it. */
	private static void unseen(ServerLevel level, Word w, @Nullable ServerPlayer caller) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, w.camp()), realm = Factions.get(server, w.realm());
		if (camp == null || camp.fallen() || realm == null || realm.fallen()) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean won = random.nextFloat() < MARCH_WON;
		if (won) {
			int fallen = Math.round(FieldMusters.fighters(server, camp) * MARCH_FALLEN);
			int raiders = camp.holdings().count(Folk.BARBARIAN);
			if (raiders > 1) {
				Factions.update(server, camp.id(), f -> f.withHoldings(f.holdings().adjust(Folk.BARBARIAN, -Math.min(fallen, raiders - 1))));
			}
			FieldMusters.lose(server, camp, fallen);
		}
		String talk = "talk.jaymoskingdoms.camp_march." + (won ? "won." : "lost.");
		Overheard.gossip(server, realm.id(), List.of(Component.translatable(talk + random.nextInt(LINES)), Component.translatable(talk + "reply." + random.nextInt(LINES))));
		JaymosKingdoms.LOGGER.info("{}'s guards marched on camp {} unseen: {}", realm.name(), w.camp(), won ? "won" : "lost");
	}

	/** One of {@code f}'s guards, new at {@code at}, on {@code task}: an MCA villager with MCA, else a {@link Folk} guard. */
	private static @Nullable Worker guard(ServerLevel level, Faction f, BlockPos at, float yaw, String task) {
		Worker w = McaCompat.escort(level, f, at, yaw, task, Raids.RAID_HOME_RADIUS);
		if (w != null) {
			return w;
		}
		Folk guard = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (guard == null) {
			return null;
		}
		guard.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		guard.setup(Folk.GUARD, f, at, 64);
		guard.setTask(task);
		level.addFreshEntity(guard);
		return guard;
	}

	// ---- road patrols ---------------------------------------------------------------------------------------------------------

	/** Now and then a realm's guards set out along the road past a camp holding a player. */
	private static void patrols(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Set<Integer> looked = new HashSet<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			int camp = StoryHard.shackleCamp(p);
			if (p.level() != level || !StoryHard.shackled(p) || camp < 0 || !looked.add(camp) || PATROLS.containsKey(camp) || RESCUES.containsKey(camp)
				|| random.nextFloat() >= PATROL_CHANCE) {
				continue;
			}
			startPatrol(level, camp, now);
		}
	}

	private static void startPatrol(ServerLevel level, int camp, long now) {
		MinecraftServer server = level.getServer();
		BlockPos center = center(server, camp);
		Roads.Road best = null;
		int bestAt = -1;
		double bestD = ROAD_NEAR * ROAD_NEAR;
		for (Roads.Road road : Roads.network(server).roads()) {
			List<Long> pts = road.points();
			for (int i = 0; i < pts.size(); i++) {
				long p = pts.get(i);
				double dx = BlockPos.getX(p) - center.getX(), dz = BlockPos.getZ(p) - center.getZ();
				double d = dx * dx + dz * dz;
				if (d < bestD) {
					bestD = d;
					best = road;
					bestAt = i;
				}
			}
		}
		if (best == null) {
			return;
		}
		// whose road: the nearer of its ends that is a realm, else the nearest realm
		Faction realm = null;
		for (int end : new int[] {best.a(), best.b()}) {
			Faction f = Factions.get(server, end);
			if (f != null && f.type().isRealm() && !f.fallen() && (realm == null || f.seat().distSqr(center) < realm.seat().distSqr(center))) {
				realm = f;
			}
		}
		if (realm == null) {
			realm = nearestRealm(server, center, null);
		}
		if (realm == null) {
			return;
		}
		RandomSource random = level.getRandom();
		List<Long> pts = best.points();
		int from = Math.max(0, bestAt - PATROL_SPAN), to = Math.min(pts.size() - 1, bestAt + PATROL_SPAN);
		List<BlockPos> path = new ArrayList<>();
		for (int i = from; i <= to; i += PATROL_EVERY_POINT) {
			path.add(BlockPos.of(pts.get(i)));
		}
		if (path.size() < 2) {
			return;
		}
		if (random.nextBoolean()) {
			java.util.Collections.reverse(path);
		}
		BlockPos start = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, path.getFirst());
		if (!level.isPositionEntityTicking(start)) {
			return;
		}
		Patrol patrol = new Patrol(camp, realm.id(), path, now);
		int size = PATROL_LEAST + random.nextInt(PATROL_MOST - PATROL_LEAST + 1);
		for (int i = 0; i < size; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, start.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
			Worker man = guard(level, realm, at, random.nextFloat() * 360.0F, PATROL_TASK);
			if (man != null) {
				patrol.men.add(man.mob().getUUID());
			}
		}
		if (!patrol.men.isEmpty()) {
			PATROLS.put(camp, patrol);
			JaymosKingdoms.LOGGER.info("{}'s guards patrol the road past camp {}", realm.name(), camp);
		}
	}

	private static void drivePatrol(ServerLevel level, Patrol p, long now) {
		List<PathfinderMob> men = new ArrayList<>();
		for (UUID id : List.copyOf(p.men)) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
				men.add(m);
			}
		}
		if (men.isEmpty()) {
			p.men.clear();
			return;
		}
		boolean done = p.next >= p.path.size() || now - p.started > PATROL_TICKS;
		if (!done) {
			BlockPos goal = p.path.get(p.next);
			PathfinderMob lead = men.stream().filter(m -> !Downed.isDowned(m)).findFirst().orElse(null);
			if (lead != null && Raids.horizontal(lead.blockPosition(), goal) < 4.0) {
				p.next++;
			}
			for (PathfinderMob m : men) {
				if (Downed.isDowned(m) || Rulers.target(m) != null) {
					continue;
				}
				m.setHomeTo(goal, Raids.RAID_HOME_RADIUS);
				walk(m, goal, WALK_SPEED);
			}
			return;
		}
		// (past the camp and on: gone round the bend once nobody's looking)
		for (PathfinderMob m : men) {
			if (Downed.isDowned(m)) {
				continue;
			}
			if (level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), VANISH_RANGE, false) == null || now - p.started > GIVE_UP_TICKS) {
				p.men.remove(m.getUUID());
				McaCompat.vanish(m);
			} else if (Rulers.target(m) == null) {
				walk(m, p.path.getLast(), WALK_SPEED);
			}
		}
	}

	// ---- ticking ---------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!STRAYS.isEmpty()) {
			List<Entity> strays = List.copyOf(STRAYS);
			STRAYS.clear();
			for (Entity stray : strays) {
				if (stray.isAlive() && !ours(stray.getUUID())) {
					McaCompat.vanish(stray);
				}
			}
		}
		if (now % PATROL_EVERY == 0) {
			patrols(level, now);
		}
		if (now % TICK != 0) {
			return;
		}
		ASKED.values().removeIf(a -> a.until() < now);
		LAST_CALL.values().removeIf(t -> now - t > CALL_GAP);
		if (!WORDS.isEmpty()) {
			words(level, now);
		}
		for (Rescue r : List.copyOf(RESCUES.values())) {
			drive(level, r, now);
		}
		for (Patrol p : List.copyOf(PATROLS.values())) {
			drivePatrol(level, p, now);
			if (p.men.isEmpty()) {
				PATROLS.remove(p.camp);
			}
		}
	}
}
