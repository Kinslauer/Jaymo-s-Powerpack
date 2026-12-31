package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-25): "... and allow you the chance to lead a raid on the camp." His picks, the raid itself (what a realm
 * said it would send is {@link TakenHome}'s):
 * <ul>
 * <li><b>The muster</b> (l1, r2, r3): the men a realm sends come out to its front gate over the hour, its captain first. A
 * village's levy answers as a call to arms does ({@link CallToArms#raise}). Volunteers come too, up to
 * {@link #VOLUNTEERS_MOST}: kin of those still in that camp's chains, your MCA family, and friends who think the world of
 * you. A village's overlord sends {@link TakenHome#MEN_LEAST} of its own. Your company and hires come as they always do.</li>
 * <li><b>The plan</b> (l3): their captain asks how you'll go at them ({@link #PLAN_KIND}): storm it at dawn; a quiet raid by
 * night, held back till your signal (a wave, or a shout of Help); free the captives first (two slip in with you, the rest
 * go when the camp's horn does); or parley (coin for the captives, the chief's temper deciding: {@link #price}).</li>
 * <li><b>Setting out</b> (l1, l2): on the Go quick order, or when you walk off from the gate. They follow you and take your
 * orders as the levy does ({@link Followers#takesOrders}); with you gone or down, their captain takes them on.</li>
 * <li><b>The march</b> (l4): a real walk there. The camp's people can see the column coming (its pickets, patrols, anyone
 * awake), and blow the horn ({@link CampAlarm#raise}).</li>
 * <li><b>The fight</b> (l5): they go at the camp's people. Down yourself, they fight on if they're holding, or their captain
 * carries you out and they fall back. Broken (down to a third), they fall back home. Won (nobody of the camp left on their
 * feet about it), every captive's chain is broken.</li>
 * <li><b>Without you</b> (r5): not off by the next morning, they go on their own. With nobody near the camp when they get
 * there, it's settled unseen: the more of them to the camp's band, the likelier they win.</li>
 * </ul>
 * Raids aren't saved; what the realm said it would send is ({@link TakenHome#OFFER}), so after a restart they muster again
 * when you're next at its gate, and the men brought for one go (they vanish when loaded).
 */
public final class CampRaids {
	/** The task of the men brought for a raid. */
	static final String TASK = "camp_raid";
	public static final String PLAN_KIND = "camp_raid_plan";
	/** The plan matters more than what's owed you, less than a rescue's thanks. */
	static final int PLAN_WEIGHT = 75;
	static final String KEY = "camp_raid.jaymoskingdoms.";
	static final String PLAN_KEY = "talk_thread.jaymoskingdoms.camp_raid_plan.";
	/** Driven this often (ticks). */
	static final int EVERY = 10;
	/** The muster: the gate this far in front of the realm's seat; men arrive this often (ticks) till all are out, all within the hour. */
	static final double MUSTER_OUT = 32.0;
	static final int ARRIVE_GAP = 60;
	/** At the gate within this; the leader this far off with some of them there sets them off. */
	static final double GATHERED = 8.0, SET_OUT = 40.0;
	/** They stop this far from the camp's middle to go at it by the plan. */
	static final double HOLD_AT = 56.0;
	/** The camp's reach about its middle; a man looks for a fight this far round himself; the camp sees the column this far. */
	static final double CAMP_REACH = 40.0, FIGHT_RANGE = 24.0, SPOT_RANGE = 40.0;
	/**
	 * A parley is talked this near the camp's middle. What the chief asks for each of his captives (emeralds' worth), and
	 * how long he waits for the coin (ticks); outnumbered this many times his number on their feet, he asks half.
	 */
	static final double PARLEY_REACH = 10.0;
	static final int PRICE_EACH = 4;
	static final long PARLEY_WAIT = 2400L;
	static final float YIELD_ODDS = 2.0F;
	/** Free the captives first: this many slip in with the leader; they free a captive this close. */
	static final int SLIPPERS = 2;
	static final double FREE_REACH = 2.5;
	/** Broken when this share of them, or fewer, are still on their feet. */
	static final float BREAK_SHARE = 1.0F / 3.0F;
	/** Volunteers at most; the hearts a friend has for you to come. */
	static final int VOLUNTEERS_MOST = 4, FRIEND_HEARTS = 50;
	static final double VOLUNTEER_REACH = 64.0;
	/** Those brought for it are gone this far from anyone, or this long after it's over; a carried leader is set down this far out. */
	static final double VANISH_RANGE = 48.0, CARRIED_CLEAR = 96.0;
	static final long HOME_TICKS = 6000L;
	/** What a realm said it would send keeps this long; they're off by this time the next morning. */
	static final long KEEP_OFFER = 24000L * 3, MORNING = 1000L;
	/** Unseen: how far they go a tick on the road, the odds' bounds, the share of the band a camp beaten so loses. */
	static final double PACE = 0.2;
	static final float UNSEEN_LEAST = 0.15F, UNSEEN_MOST = 0.9F, UNSEEN_FALLEN = 0.5F;
	/** Sent in by a camp someone's near when they get there without you: they come from this far out. */
	static final double SENT_FROM = 56.0, SEEN_NEAR = 128.0;
	/** Dawn for a storm: from this time of day round to {@link #MORNING} * 2. */
	static final long DAWN_FROM = 22500L;
	static final int LINES = 3;
	static final double WALK = 0.6, RUN = 1.0, WAYPOINT = 12.0;
	/**
	 * (m5) The realm's scout: out of sight this far from the gate (blocks) or after this long (ticks); back after the way there and
	 * back at a run (blocks a tick), no sooner or later than these (ticks); comes the last stretch to the leader from this far
	 * (blocks), and gives the count from this near, or once this long has gone by (ticks).
	 */
	static final double SCOUT_GONE = 40.0, SCOUT_PACE = 0.3, SCOUT_FROM = 18.0, SCOUT_TELLS = 3.5;
	static final int SCOUT_OUT_MOST = 400, SCOUT_LEAST = 600, SCOUT_MOST = 3600, SCOUT_WAITS = 400;

	/** (l3) How they go at the camp. */
	enum Plan {
		STORM, QUIET, FREE_FIRST, PARLEY;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	enum Phase {
		/** Coming out to the gate. */
		MUSTER,
		/** Following the leader (or their captain) to the camp. */
		MARCH,
		/** Stopped short of it: waiting for dawn, the signal, or the parley. */
		HOLD,
		FIGHT,
		/** Over: going home. */
		HOME,
		/** Gone on without the leader. */
		AWAY
	}

	/** One raid, led by {@link #leader}. */
	static final class Raid {
		final UUID leader;
		final int realm, camp;
		final BlockPos center, gate;
		/** The realm's men to come; a village's overlord's (and which). */
		final int want, aid, aidWant;
		final long due;
		/** Brought for it (they go after); raised from the town as a levy or volunteers ({@link CallToArms}). */
		final List<UUID> men = new ArrayList<>();
		final Set<UUID> called = new HashSet<>();
		@Nullable UUID captain;
		Phase phase = Phase.MUSTER;
		@Nullable Plan plan;
		int arrived;
		long lastArrive = Long.MIN_VALUE / 2;
		/** How many set out; seen coming; asked the plan; fighting on with the leader down; leader carried out; the camp roused. */
		int start;
		boolean spotted, asked, fightOn, carried, roused, won;
		long arrive, endedAt;
		/** (free the captives first) those slipping in with the leader. */
		final List<UUID> slip = new ArrayList<>();
		/** (a parley) what the chief asked, and when (-1: not yet); bought them back. */
		long price = -1L, pricedAt;
		boolean bought;
		/** (c3) the camp's people standing when the fight began; the chief's had his chance to kneel; the one kneeling. */
		int campStart;
		boolean kneelRolled;
		@Nullable UUID kneeler;
		/** (a1) the camp's stores split; the realm's half, carried back. */
		boolean split;
		final List<net.minecraft.world.item.ItemStack> haul = new ArrayList<>();
		/** (m5) the realm's scout run ahead to count the camp: who, when they set off and are out of sight, when they're back with the count. */
		@Nullable UUID scout;
		long scoutGone = -1L, scoutBack = -1L, scoutSent = -1L;
		boolean counted;

		Raid(UUID leader, int realm, int camp, BlockPos center, BlockPos gate, int want, int aid, int aidWant, long due) {
			this.leader = leader;
			this.realm = realm;
			this.camp = camp;
			this.center = center;
			this.gate = gate;
			this.want = want;
			this.aid = aid;
			this.aidWant = aidWant;
			this.due = due;
		}

		boolean has(UUID id) {
			return men.contains(id) || called.contains(id);
		}
	}

	private static final Map<UUID, Raid> RAIDS = new HashMap<>();
	/** Leaders whose raid was settled without them while they were away: what the realm said it would send is spent. */
	private static final Set<UUID> SPENT = new HashSet<>();
	private static final List<Entity> STRAYS = new ArrayList<>();

	private CampRaids() {
	}

	static void register() {
		TalkThreads.script(PLAN_KIND, new PlanScript());
		ServerTickEvents.END_SERVER_TICK.register(CampRaids::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Worker w && TASK.equals(w.task()) && !ours(entity.getUUID())) {
				STRAYS.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RAIDS.clear();
			SPENT.clear();
			STRAYS.clear();
		});
	}

	private static boolean ours(UUID id) {
		for (Raid r : RAIDS.values()) {
			if (r.men.contains(id)) {
				return true;
			}
		}
		return false;
	}

	/** (l2, {@link Followers#takesOrders}) {@code v} was brought for {@code player}'s raid and takes their orders. */
	static boolean ledBy(Entity v, ServerPlayer player) {
		Raid r = RAIDS.get(player.getUUID());
		return r != null && r.phase != Phase.HOME && r.phase != Phase.AWAY && r.men.contains(v.getUUID());
	}

	/** (a1, {@link Camps#chiefSlain}) Camp {@code camp}'s chief fell: a raid at it takes up its share of the stores before it's cleared. */
	static void chiefFell(ServerLevel level, int camp) {
		for (Raid r : RAIDS.values()) {
			if (r.camp == camp && (r.phase == Phase.FIGHT || r.phase == Phase.HOLD)) {
				CampRaidEnds.split(level, r, level.getServer().getPlayerList().getPlayer(r.leader));
			}
		}
	}

	/** (m2, {@link SolmeriScouts#camp}) Whether {@code player} leads a raid now. */
	static boolean raiding(ServerPlayer player) {
		return RAIDS.containsKey(player.getUUID());
	}

	/** {@code mob} is one of a raid's (brought, or raised for it). */
	static boolean member(Entity mob) {
		for (Raid r : RAIDS.values()) {
			if (r.has(mob.getUUID())) {
				return true;
			}
		}
		return false;
	}

	// ---- the muster ----------------------------------------------------------------------------------------------------

	/**
	 * ({@link TakenHome}) realm {@code o.realm()} said it would send men against camp {@code o.camp()} with {@code player}: they
	 * come out to its gate, the levy is raised, volunteers come forward.
	 */
	static void begin(ServerPlayer player, TakenHome.Offer o) {
		start(player, o, false);
	}

	private static void start(ServerPlayer player, TakenHome.Offer o, boolean again) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Faction realm = Factions.get(server, o.realm());
		if (realm == null || realm.fallen() || RAIDS.containsKey(player.getUUID())) {
			return;
		}
		long made = o.made();
		long dayStart = made - Math.floorMod(made, 24000L);
		long due = dayStart + 24000L + MORNING;
		Faction over = o.aid() >= 0 ? Factions.get(server, o.aid()) : null;
		int aidWant = over != null && !over.fallen() ? TakenHome.MEN_LEAST : 0;
		Raid r = new Raid(player.getUUID(), realm.id(), o.camp(), o.at(), gate(level, realm), o.levy() ? 0 : o.men(), over == null ? -1 : over.id(), aidWant, due);
		RAIDS.put(player.getUUID(), r);
		if (!again) {
			if (o.levy()) {
				levy(level, player, r, realm, o.men());
			}
			volunteers(level, player, r, realm);
		}
		JaymosKingdoms.LOGGER.info("{} musters {} men (levy {}, aid {}) against camp {} for {}", realm.name(), r.want, r.called.size(), aidWant, o.camp(),
			player.getScoreboardName());
	}

	/** Realm {@code f}'s gate, as the muster has it: {@link #MUSTER_OUT} out from its seat the way its front faces, on the ground. */
	static BlockPos gate(ServerLevel level, Faction f) {
		Direction front = WalledTowns.frontOf(level.getServer(), f);
		BlockPos out = f.seat().relative(front, (int)MUSTER_OUT);
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, out);
	}

	/** (r3) A village's levy: its grown people, nearest its gate first, answer as a call to arms, up to {@code most}. */
	private static void levy(ServerLevel level, ServerPlayer player, Raid r, Faction town, int most) {
		Faction realm = CallToArms.holder(level.getServer(), town);
		List<Villager> could = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(town.seat()).inflate(TakenHome.GUARD_RANGE / 2),
			v -> !v.isBaby() && sameHome(level, v, town)));
		could.sort(Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(r.gate))));
		for (Villager v : could) {
			if (r.called.size() >= most) {
				break;
			}
			if (CallToArms.raise(level, v, player, town, realm == null ? town : realm, r.gate)) {
				r.called.add(v.getUUID());
			}
		}
	}

	private static boolean sameHome(ServerLevel level, Villager v, Faction f) {
		Faction home = Approaches.home(level, v);
		return home != null && home.id() == f.id();
	}

	/** (r2) Kin of those still held, your family, and friends who think the world of you come forward too. */
	private static void volunteers(ServerLevel level, ServerPlayer player, Raid r, Faction realm) {
		TakenHome.Taken k = TakenHome.taken(player);
		Map<String, String> kin = k == null || k.camp() != r.camp ? Map.of() : k.kin();
		int n = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(VOLUNTEER_REACH),
			v -> !v.isBaby() && !r.called.contains(v.getUUID()))) {
			if (n >= VOLUNTEERS_MOST) {
				break;
			}
			boolean theirs = kin.containsKey(v.getUUID().toString());
			if (!theirs && !McaCompat.family(v, player) && McaCompat.heartsOf(v, player) < FRIEND_HEARTS) {
				continue;
			}
			Faction town = Approaches.home(level, v);
			Faction under = town == null ? realm : CallToArms.holder(level.getServer(), town);
			if (CallToArms.raise(level, v, player, town == null ? realm : town, under == null ? realm : under, r.gate)) {
				r.called.add(v.getUUID());
				n++;
				Speech.sayTo(level, v, player, Component.translatable(KEY + (theirs ? "volunteer.kin." : "volunteer.") + v.getRandom().nextInt(LINES),
					Recollections.nameTo(player, v), theirs ? kin.get(v.getUUID().toString()) : ""), Speech.GOLD);
			}
		}
	}

	// ---- driving ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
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
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			TakenHome.Offer o = player.getAttached(TakenHome.OFFER);
			if (o == null) {
				continue;
			}
			if (SPENT.remove(player.getUUID())) {
				player.removeAttached(TakenHome.OFFER);
				continue;
			}
			if (!RAIDS.containsKey(player.getUUID())) {
				// (after a restart: they muster again, or it's long past)
				if (now - o.made() > KEEP_OFFER) {
					player.removeAttached(TakenHome.OFFER);
				} else {
					start(player, o, true);
				}
			}
		}
		for (Raid r : List.copyOf(RAIDS.values())) {
			ServerPlayer leader = server.getPlayerList().getPlayer(r.leader);
			if (leader != null && (leader.level() != level || !leader.isAlive())) {
				leader = null;
			}
			Faction camp = Factions.get(server, r.camp);
			if ((camp == null || camp.fallen()) && r.phase != Phase.HOME) {
				// (the camp's gone already: its chief fell in the fight, which is a win)
				if (r.phase == Phase.FIGHT) {
					freeAll(level, r, leader);
					r.won = true;
					PathfinderMob captain = captain(level, r, standing(men(level, r)));
					if (captain != null) {
						say(level, captain, "won", Speech.GOLD);
					}
				}
				over(level, r, leader, now);
				continue;
			}
			if (r.phase == Phase.MUSTER || r.phase == Phase.MARCH || r.phase == Phase.HOLD) {
				scout(level, r, leader, now);
			}
			switch (r.phase) {
				case MUSTER -> muster(level, r, leader, now);
				case MARCH -> march(level, r, leader, now);
				case HOLD -> hold(level, r, leader, now);
				case FIGHT -> fight(level, r, leader, now);
				case HOME -> home(level, r, leader, now);
				case AWAY -> away(level, r, now);
			}
		}
	}

	/** The raid's men about: those brought and those raised, alive and loaded. */
	private static List<PathfinderMob> men(ServerLevel level, Raid r) {
		List<PathfinderMob> out = new ArrayList<>();
		for (UUID id : r.men) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
				out.add(m);
			}
		}
		for (UUID id : r.called) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive() && CallToArms.called(m)) {
				out.add(m);
			}
		}
		return out;
	}

	private static List<PathfinderMob> standing(List<PathfinderMob> men) {
		return men.stream().filter(m -> !Downed.isDowned(m)).toList();
	}

	private static @Nullable PathfinderMob captain(ServerLevel level, Raid r, List<PathfinderMob> standing) {
		if (r.captain != null && level.getEntity(r.captain) instanceof PathfinderMob c && c.isAlive() && !Downed.isDowned(c)) {
			return c;
		}
		// (the captain's down: the next of them takes it)
		PathfinderMob next = standing.stream().filter(m -> r.men.contains(m.getUUID())).findFirst().orElse(standing.isEmpty() ? null : standing.getFirst());
		r.captain = next == null ? null : next.getUUID();
		return next;
	}

	/** (l1) Coming out to the gate; asked the plan; set off by the Go order or by the leader walking off; or (r5) gone without them. */
	private static void muster(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		if (now >= r.due) {
			without(level, r, now);
			return;
		}
		if (!level.isPositionEntityTicking(r.gate)) {
			// (nobody near enough to see them come out)
			return;
		}
		if (r.arrived < r.want + r.aidWant && now - r.lastArrive >= ARRIVE_GAP) {
			r.lastArrive = now;
			boolean aid = r.arrived >= r.want;
			Faction f = Factions.get(level.getServer(), aid ? r.aid : r.realm);
			r.arrived++;
			if (f != null && !f.fallen()) {
				Worker w = guard(level, f, comeFrom(level, r, f, aid), r.gate);
				if (w != null) {
					r.men.add(w.mob().getUUID());
					if (r.captain == null) {
						r.captain = w.mob().getUUID();
					}
				}
			}
		}
		List<PathfinderMob> men = men(level, r);
		int there = 0;
		for (PathfinderMob m : men) {
			if (!r.men.contains(m.getUUID())) {
				// (the levy gathers and follows by the call to arms' own ways)
				continue;
			}
			if (m.distanceToSqr(Vec3.atCenterOf(r.gate)) <= GATHERED * GATHERED) {
				there++;
				m.setHomeTo(r.gate, (int)GATHERED);
			} else if (Rulers.target(m) == null) {
				walk(m, r.gate, WALK);
			}
		}
		PathfinderMob captain = captain(level, r, standing(men));
		if (!r.asked && captain != null && leader != null && there > 0) {
			// (l3) their captain asks how you'll go at them, once you're near
			TalkThreads.Thread t = TalkThreads.start(PLAN_KIND, captain, leader, PLAN_WEIGHT);
			if (t != null) {
				r.asked = true;
				t.data.put("line", captain.getRandom().nextInt(LINES));
			}
		}
		if (leader != null && !Downed.isDowned(leader) && (there > 0 || !r.called.isEmpty() && r.want + r.aidWant == 0)
			&& leader.distanceToSqr(Vec3.atCenterOf(r.gate)) > SET_OUT * SET_OUT && leader.distanceToSqr(Vec3.atCenterOf(r.gate)) < (SET_OUT * 3) * (SET_OUT * 3)) {
			setOut(level, r, leader);
		}
	}

	/** Where one of {@code f}'s men comes from to the gate: from inside the town, or (the overlord's) from down the road outside. */
	private static BlockPos comeFrom(ServerLevel level, Raid r, Faction f, boolean aid) {
		Faction realm = Factions.get(level.getServer(), r.realm);
		Vec3 gate = Vec3.atCenterOf(r.gate);
		Vec3 seat = Vec3.atCenterOf(realm == null ? r.gate : realm.seat());
		Vec3 out = gate.subtract(seat).multiply(1.0, 0.0, 1.0);
		out = out.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		RandomSource random = level.getRandom();
		Vec3 at = aid ? gate.add(out.scale(SENT_FROM / 2.0)) : gate.subtract(out.scale(MUSTER_OUT * 0.6));
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at).offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
	}

	/** One of {@code f}'s guards, brought for the raid at {@code at}: an MCA guard with MCA, else one of our folk guards. */
	private static @Nullable Worker guard(ServerLevel level, Faction f, BlockPos at, BlockPos home) {
		float yaw = level.getRandom().nextFloat() * 360.0F;
		Worker w = McaCompat.escort(level, f, at, yaw, TASK, Raids.RAID_HOME_RADIUS);
		if (w == null) {
			Folk guard = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
			if (guard == null) {
				return null;
			}
			guard.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			guard.setup(Folk.GUARD, f, at, 64);
			guard.setTask(TASK);
			level.addFreshEntity(guard);
			w = guard;
		}
		w.mob().setHomeTo(home, (int)GATHERED);
		return w;
	}

	/** (l1) Off they go, following the leader. */
	private static void setOut(ServerLevel level, Raid r, ServerPlayer leader) {
		r.phase = Phase.MARCH;
		List<PathfinderMob> men = men(level, r);
		r.start = men.size();
		for (PathfinderMob m : men) {
			if (r.men.contains(m.getUUID())) {
				m.clearHome();
				if (m instanceof Villager v) {
					McaCompat.follow(v, leader);
				}
			}
		}
		PathfinderMob captain = captain(level, r, standing(men));
		if (captain != null) {
			say(level, captain, "move", Speech.GOLD);
		}
	}

	/** (l1, the Go quick order) {@code player}'s raid sets out from the gate, or goes in from where it's holding. Whether it did. */
	static boolean go(ServerPlayer player) {
		Raid r = RAIDS.get(player.getUUID());
		if (r == null) {
			return false;
		}
		ServerLevel level = player.level();
		if (r.phase == Phase.MUSTER && !men(level, r).isEmpty()) {
			setOut(level, r, player);
			return true;
		}
		if (r.phase == Phase.HOLD) {
			charge(level, r, "go.order");
			return true;
		}
		return false;
	}

	/** (l3, a quiet raid) {@code player} waved or shouted for help: the signal to go in. */
	public static void signal(ServerPlayer player) {
		Raid r = RAIDS.get(player.getUUID());
		if (r != null && r.phase == Phase.HOLD && (r.plan == Plan.QUIET || r.plan == Plan.FREE_FIRST)) {
			charge(level(player), r, "go.signal");
		}
	}

	private static ServerLevel level(ServerPlayer player) {
		return player.level();
	}

	// ---- the march -------------------------------------------------------------------------------------------------------

	/** (l2, l4) On the road: following the leader (or with them gone or down, their captain, straight for the camp); seen coming, maybe. */
	private static void march(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		List<PathfinderMob> men = men(level, r);
		List<PathfinderMob> standing = standing(men);
		if (standing.isEmpty()) {
			over(level, r, leader, now);
			return;
		}
		boolean led = leader != null && !Downed.isDowned(leader) && leader.distanceToSqr(Vec3.atCenterOf(r.center)) < 1024.0 * 1024.0;
		PathfinderMob captain = captain(level, r, standing);
		Entity front = led ? leader : captain;
		for (PathfinderMob m : standing) {
			if (!r.men.contains(m.getUUID()) || Rulers.target(m) != null) {
				continue;
			}
			if (!led) {
				// (the leader's gone or down: their captain takes them on, straight for it)
				walk(m, r.center, WALK);
			} else if (!(m instanceof Villager) && m.distanceToSqr(leader) > 36.0) {
				walk(m, leader.blockPosition(), WALK);
			}
		}
		spot(level, r, standing);
		if (front != null && Raids.horizontal(front.blockPosition(), r.center) <= HOLD_AT || attacked(level, r, standing)) {
			arrive(level, r, leader, captain, attacked(level, r, standing));
		}
	}

	/** (l4) Whether one of the camp who's awake sees the column (its pickets, patrols, anyone up): the horn. */
	private static void spot(ServerLevel level, Raid r, List<PathfinderMob> standing) {
		if (r.spotted || level.getGameTime() % 20L != 0L) {
			return;
		}
		boolean night = !Royals.daytime(level);
		double range = r.plan == Plan.QUIET && night ? SPOT_RANGE / 2.0 : SPOT_RANGE;
		for (Mob m : campers(level, r, CAMP_REACH + SPOT_RANGE)) {
			if (m.isSleeping() || CampNights.asleep(m)) {
				continue;
			}
			for (PathfinderMob raider : standing) {
				if (raider.distanceToSqr(m) <= range * range && m.hasLineOfSight(raider)) {
					r.spotted = true;
					CampAlarm.raise(level, m, raider);
					return;
				}
			}
		}
	}

	/** One of the camp is at one of them already. */
	private static boolean attacked(ServerLevel level, Raid r, List<PathfinderMob> standing) {
		for (Mob m : campers(level, r, CAMP_REACH + SPOT_RANGE)) {
			LivingEntity t = Comrades.target(m);
			if (t != null && (standing.contains(t) || t.getUUID().equals(r.leader))) {
				return true;
			}
		}
		return false;
	}

	/** (l3) There: go at it by the plan (a storm with no plan picked, their captain's call). */
	private static void arrive(ServerLevel level, Raid r, @Nullable ServerPlayer leader, @Nullable PathfinderMob captain, boolean attacked) {
		if (leader != null && level.isPositionEntityTicking(r.center)) {
			// ((Andy's pick m4) led by one of the blood, two Solmeri scouts may be watching from the sky)
			SolmeriScouts.overRaid(leader, r.camp, r.center);
		}
		if (r.plan == null) {
			r.plan = Plan.STORM;
			if (captain != null) {
				say(level, captain, "plan.default", Speech.GOLD);
			}
		}
		if (attacked) {
			charge(level, r, "go.attacked");
			return;
		}
		switch (r.plan) {
			case STORM -> {
				if (dawn(level)) {
					charge(level, r, "go.dawn");
				} else {
					holdUp(level, r, leader, captain, "hold.storm");
				}
			}
			case QUIET -> holdUp(level, r, leader, captain, "hold.quiet");
			case FREE_FIRST -> {
				holdUp(level, r, leader, captain, "hold.free");
				slippers(level, r, leader, captain);
			}
			case PARLEY -> holdUp(level, r, leader, captain, "hold.parley");
		}
	}

	private static boolean dawn(ServerLevel level) {
		long t = Royals.timeOfDay(level);
		return t >= DAWN_FROM || t < MORNING * 2;
	}

	/** They stop where they are and wait. */
	private static void holdUp(ServerLevel level, Raid r, @Nullable ServerPlayer leader, @Nullable PathfinderMob captain, String line) {
		r.phase = Phase.HOLD;
		for (PathfinderMob m : men(level, r)) {
			m.getNavigation().stop();
			if (m instanceof Villager v && leader != null && Followers.takesOrders(v, leader)) {
				Followers.take(v, leader, Followers.STAND);
			} else {
				m.setHomeTo(m.blockPosition(), 4);
			}
		}
		if (captain != null) {
			say(level, captain, line, Speech.GOLD);
		}
	}

	/** (l3) Holding: till dawn for a storm, the signal for a quiet raid, the parley talked; any of the camp at them, they're in. */
	private static void hold(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		List<PathfinderMob> standing = standing(men(level, r));
		if (standing.isEmpty()) {
			over(level, r, leader, now);
			return;
		}
		if (attacked(level, r, standing)) {
			charge(level, r, "go.attacked");
			return;
		}
		boolean night = !Royals.daytime(level);
		for (PathfinderMob m : standing) {
			// (a quiet raid keeps low in the dark)
			m.setShiftKeyDown(r.plan == Plan.QUIET && night);
		}
		if (r.plan == Plan.STORM && dawn(level)) {
			charge(level, r, "go.dawn");
		} else if (r.plan == Plan.PARLEY) {
			parley(level, r, leader, captain(level, r, standing), standing);
		} else if (r.plan == Plan.FREE_FIRST) {
			if (CampAlarm.alert(r.camp)) {
				charge(level, r, "go.horn");
				return;
			}
			slipIn(level, r, leader);
		}
	}

	/** (free the captives first) The two nearest the leader (or the captain and one more, with the leader not about) slip in. */
	private static void slippers(ServerLevel level, Raid r, @Nullable ServerPlayer leader, @Nullable PathfinderMob captain) {
		r.slip.clear();
		List<PathfinderMob> standing = new ArrayList<>(standing(men(level, r)));
		Entity by = leader != null && !Downed.isDowned(leader) ? leader : captain;
		if (by == null) {
			return;
		}
		standing.sort(Comparator.comparingDouble(m -> m == captain && leader == null ? -1.0 : m.distanceToSqr(by)));
		for (PathfinderMob m : standing) {
			if (r.slip.size() >= SLIPPERS) {
				break;
			}
			r.slip.add(m.getUUID());
			if (m instanceof Villager v && leader != null && Followers.takesOrders(v, leader)) {
				// (they go with you, not stand)
				v.removeAttached(Followers.ORDER);
			}
			m.clearHome();
		}
	}

	/** (free the captives first) The two crouch at the leader's heels (or go for the chains on their own), and free whoever they reach. */
	private static void slipIn(ServerLevel level, Raid r, @Nullable ServerPlayer leader) {
		boolean led = leader != null && !Downed.isDowned(leader);
		List<Villager> captives = captives(level, r);
		for (UUID id : r.slip) {
			if (!(level.getEntity(id) instanceof PathfinderMob m) || !m.isAlive() || Downed.isDowned(m)) {
				continue;
			}
			m.setShiftKeyDown(true);
			Villager c = captives.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(m))).orElse(null);
			if (c != null && c.distanceTo(m) <= FREE_REACH) {
				freeOne(level, leader, c);
				say(level, m, "slip.free", Speech.WHITE);
				captives = captives.stream().filter(v -> v != c).toList();
			} else if (led && m.distanceToSqr(leader) > 9.0) {
				walk(m, leader.blockPosition(), WALK);
			} else if (!led && c != null) {
				walk(m, c.blockPosition(), WALK);
			}
		}
	}

	/** {@code c}'s chains off: they follow the leader home, or with no leader about, go their own way. */
	private static void freeOne(ServerLevel level, @Nullable ServerPlayer leader, Villager c) {
		if (leader != null) {
			Captives.free(level, leader, c);
		} else {
			Captives.walkFree(c);
		}
	}

	/** The camp's captives in their chains about it. */
	private static List<Villager> captives(ServerLevel level, Raid r) {
		return level.getEntitiesOfClass(Villager.class, new AABB(r.center).inflate(CAMP_REACH), v -> v.isAlive() && Captives.bound(v)
			&& PrisonTalk.campOf(level, v.blockPosition()) == r.camp);
	}

	/**
	 * (l3) The captain walks up and offers coin for the captives; the chief's temper decides. A hothead or a spiteful one won't
	 * sell; a proud one won't unless he's outnumbered {@link #YIELD_ODDS} to one. The rest name a price ({@link #PRICE_EACH} a
	 * head; the greedy twice that; the kindhearted and the timid half; outnumbered, half again), and the leader pays it
	 * through the captain (talk to him) or gives the word to go in. Paid, the captives are let go and the camp's left standing.
	 */
	private static void parley(ServerLevel level, Raid r, @Nullable ServerPlayer leader, @Nullable PathfinderMob captain, List<PathfinderMob> standing) {
		if (captain == null) {
			charge(level, r, "go.attacked");
			return;
		}
		if (r.price >= 0L) {
			// (waiting on the coin)
			if (level.getGameTime() - r.pricedAt > PARLEY_WAIT) {
				Mob chief = chiefOrNearest(level, r, captain);
				if (chief != null) {
					Speech.say(level, chief, Dialects.trShared(chief, KEY + "parley.waited." + level.getRandom().nextInt(LINES)), Speech.RED, CAMP_REACH);
				}
				charge(level, r, "go.parley_refused");
			}
			return;
		}
		if (Raids.horizontal(captain.blockPosition(), r.center) > PARLEY_REACH) {
			walk(captain, r.center, WALK);
			return;
		}
		captain.getNavigation().stop();
		say(level, captain, "parley.offer", Speech.GOLD);
		Mob chief = chiefOrNearest(level, r, captain);
		if (chief == null || leader == null) {
			// (nobody to talk to, or nobody to pay)
			charge(level, r, "go.parley_refused");
			return;
		}
		int held = captives(level, r).size();
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (p.level() == level && StoryHard.shackled(p) && StoryHard.shackleCamp(p) == r.camp) {
				held++;
			}
		}
		if (held == 0) {
			Speech.say(level, chief, Dialects.trShared(chief, KEY + "parley.nothing." + level.getRandom().nextInt(LINES)), Speech.YELLOW, CAMP_REACH);
			charge(level, r, "go.parley_refused");
			return;
		}
		List<Mob> campers = campers(level, r, CAMP_REACH);
		int awake = (int)campers.stream().filter(m -> !m.isSleeping() && !CampNights.asleep(m)).count();
		boolean outnumbered = standing.size() >= YIELD_ODDS * Math.max(1, awake);
		long cost = price(Temperaments.of(chief), held, outnumbered);
		if (cost < 0L) {
			Speech.say(level, chief, Dialects.trShared(chief, KEY + "parley.refused." + level.getRandom().nextInt(LINES)), Speech.RED, CAMP_REACH);
			charge(level, r, "go.parley_refused");
			return;
		}
		Faction camp = Factions.get(level.getServer(), r.camp);
		Component text = Money.text(camp, Money.worth(cost));
		Speech.say(level, chief, Dialects.trShared(chief, KEY + "parley.ask." + level.getRandom().nextInt(LINES), text), Speech.YELLOW, CAMP_REACH);
		r.price = cost;
		r.pricedAt = level.getGameTime();
		Speech.urgent(level, captain, Component.translatable(KEY + "parley.price." + level.getRandom().nextInt(LINES), text), Speech.GOLD, CAMP_REACH * 2,
			CutTalks.Cause.ALARM);
		TalkThreads.Thread t = TalkThreads.start(PLAN_KIND, captain, leader, PLAN_WEIGHT);
		if (t != null) {
			t.step = "price";
			t.data.put("line", captain.getRandom().nextInt(LINES));
		}
	}

	/**
	 * What a chief of {@code temper} asks for {@code held} captives (emeralds' worth), or -1 if he won't sell. Kept apart for
	 * the game tests.
	 */
	static long price(Temperaments.@Nullable Temperament temper, int held, boolean outnumbered) {
		if (temper == Temperaments.Temperament.HOTHEADED || temper == Temperaments.Temperament.SPITEFUL
			|| temper == Temperaments.Temperament.PROUD && !outnumbered) {
			return -1L;
		}
		long cost = (long)PRICE_EACH * Math.max(1, held);
		if (temper == Temperaments.Temperament.GREEDY) {
			cost *= 2;
		} else if (temper == Temperaments.Temperament.KINDHEARTED || temper == Temperaments.Temperament.TIMID) {
			cost /= 2;
		}
		if (outnumbered) {
			cost /= 2;
		}
		return Math.max(1L, cost);
	}

	private static @Nullable Mob chiefOrNearest(ServerLevel level, Raid r, Mob by) {
		Faction camp = Factions.get(level.getServer(), r.camp);
		Mob chief = camp == null ? null : CampLoot.chief(level, camp);
		if (chief != null && !Downed.isDowned(chief) && chief.distanceTo(by) <= CAMP_REACH) {
			return chief;
		}
		return campers(level, r, CAMP_REACH).stream().filter(m -> !Downed.isDowned(m)).min(Comparator.comparingDouble(m -> m.distanceToSqr(by))).orElse(null);
	}

	/** (a parley) {@code player} paid the chief's price: the captives are let go, and the camp's left standing. */
	private static void paid(ServerPlayer player, Raid r) {
		ServerLevel level = player.level();
		Faction camp = Factions.get(level.getServer(), r.camp);
		if (camp != null) {
			Factions.update(level.getServer(), camp.id(), f -> f.withTreasury(f.treasury() + r.price));
			Mob chief = CampLoot.chief(level, camp);
			if (chief != null) {
				Speech.say(level, chief, Dialects.trShared(chief, KEY + "parley.give." + level.getRandom().nextInt(LINES)), Speech.YELLOW, CAMP_REACH);
			}
		}
		freeAll(level, r, player);
		r.bought = true;
		over(level, r, player, level.getGameTime());
	}

	/** In they go. */
	private static void charge(ServerLevel level, Raid r, String line) {
		r.phase = Phase.FIGHT;
		List<PathfinderMob> men = men(level, r);
		if (r.start == 0) {
			r.start = men.size();
		}
		ServerPlayer leader = level.getServer().getPlayerList().getPlayer(r.leader);
		for (PathfinderMob m : men) {
			m.setShiftKeyDown(false);
			if (m instanceof Villager v && leader != null && v.getAttached(Followers.ORDER) != null && Followers.takesOrders(v, leader)) {
				Followers.take(v, leader, Followers.FIGHT);
			}
		}
		PathfinderMob captain = captain(level, r, standing(men));
		if (captain != null) {
			say(level, captain, line, Speech.RED);
		}
		// (c2) those held there who trust you rise; (c3) how many of the camp stood at the start
		r.campStart = (int)campers(level, r, CAMP_REACH).stream().filter(m -> !Downed.isDowned(m)).count();
		CampRaidEnds.rise(level, r, leader, captives(level, r));
	}

	// ---- the fight -------------------------------------------------------------------------------------------------------

	/** The camp's people on their feet about its middle. */
	private static List<Mob> campers(ServerLevel level, Raid r, double reach) {
		return level.getEntitiesOfClass(Mob.class, new AABB(r.center).inflate(reach), m -> CampNights.ofCamp(m, r.camp) && !member(m) && !CampRaidEnds.spared(m));
	}

	/** (l5) At them; captives first if that was the plan; the leader down, fight on or carry them out; broken, fall back; won, it's over. */
	private static void fight(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		List<PathfinderMob> standing = standing(men(level, r));
		List<Mob> campers = campers(level, r, CAMP_REACH);
		PathfinderMob captain = captain(level, r, standing);
		int up = (int)campers.stream().filter(m -> !Downed.isDowned(m)).count();
		if (campers.isEmpty() || CampRaidEnds.mayKneel(level, r, leader, up, r.campStart)) {
			// (beaten, or (c3) the chief on his knees: the rest of them break)
			if (captain != null) {
				say(level, captain, "won", Speech.GOLD);
			}
			freeAll(level, r, leader);
			r.won = true;
			CampRaidEnds.won(level, r, leader, captain);
			over(level, r, leader, now);
			return;
		}
		int least = Math.max(1, Mth.ceil(r.start * BREAK_SHARE));
		if (standing.isEmpty() || r.start >= 3 && standing.size() <= least && standing.size() < campers.size()) {
			if (captain != null) {
				say(level, captain, "broken", Speech.YELLOW);
			}
			over(level, r, leader, now);
			return;
		}
		if (leader != null && Downed.isDowned(leader) && !r.fightOn && !r.carried) {
			if (standing.size() >= campers.size()) {
				r.fightOn = true;
				if (captain != null) {
					say(level, captain, "fight_on", Speech.RED);
				}
			} else if (captain != null && PowersCompat.npcLift(captain, leader)) {
				r.carried = true;
				say(level, captain, "carry", Speech.YELLOW);
				over(level, r, leader, now);
				return;
			}
		}
		if (!r.roused && standing.stream().anyMatch(m -> Raids.horizontal(m.blockPosition(), r.center) < FIGHT_RANGE)) {
			r.roused = true;
			CampNights.noise(level, Vec3.atCenterOf(r.center), true);
		}
		// (free the captives first: the two who slipped in keep at the chains)
		List<Villager> captives = r.plan == Plan.FREE_FIRST && !r.slip.isEmpty() ? captives(level, r) : List.of();
		for (PathfinderMob m : standing) {
			if (r.men.contains(m.getUUID())) {
				m.setHomeTo(r.center, Raids.RAID_HOME_RADIUS);
			}
			LivingEntity foe = Rulers.target(m);
			if (foe != null && foe.isAlive() && !Downed.isDowned(foe)) {
				continue;
			}
			if (!captives.isEmpty() && r.slip.contains(m.getUUID())) {
				Villager c = captives.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(m))).orElseThrow();
				if (c.distanceTo(m) <= FREE_REACH) {
					freeOne(level, leader, c);
					captives = captives.stream().filter(v -> v != c).toList();
				} else {
					walk(m, c.blockPosition(), RUN);
				}
				continue;
			}
			Mob near = campers.stream().filter(c -> c.distanceToSqr(m) < FIGHT_RANGE * FIGHT_RANGE)
				.min(Comparator.comparingDouble(c -> c.distanceToSqr(m))).orElse(null);
			if (near != null) {
				Comrades.aim(m, near);
			} else {
				walk(m, r.center, RUN);
			}
		}
	}

	/** The camp beaten (or yielded): every captive's chain broken, any player in its chains loose. */
	private static void freeAll(ServerLevel level, Raid r, @Nullable ServerPlayer leader) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (p.level() == level && StoryHard.shackled(p) && StoryHard.shackleCamp(p) == r.camp) {
				StoryHard.rescued(p);
			}
		}
		for (Villager v : captives(level, r)) {
			freeOne(level, leader, v);
		}
	}

	/** It's over (won, yielded, broken, or nothing left to raid): what the realm said it'd send is spent, and they go home. */
	private static void over(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		r.phase = Phase.HOME;
		r.endedAt = now;
		if (leader != null) {
			leader.removeAttached(TakenHome.OFFER);
		} else {
			SPENT.add(r.leader);
		}
		for (PathfinderMob m : men(level, r)) {
			m.setShiftKeyDown(false);
			if (r.called.contains(m.getUUID()) && m instanceof Villager v) {
				// (the levy and the volunteers hand back their kit and go about their day)
				CallToArms.Called c = v.getAttached(CallToArms.CALLED);
				if (c != null) {
					CallToArms.standDown(level, v, c);
				}
			}
		}
		MinecraftServer server = level.getServer();
		Faction realm = Factions.get(server, r.realm);
		if (r.won && !r.bought && leader != null) {
			// (a2) standing, a step up the ranks, and the town's talk
			CampRaidEnds.thanks(level, r, leader);
		} else if (!r.won && !r.bought && realm != null && r.start > 0 && Factions.get(server, r.camp) != null && !Factions.get(server, r.camp).fallen()) {
			// (a3) beaten: the camp holds it against the realm; another can be raised in three days, with fewer men
			CampWatch.grudge(server, r.camp, r.realm);
			if (leader != null) {
				TakenHome.lost(leader, r.camp);
			}
			CampRaidEnds.talk(server, realm, leader, Factions.get(server, r.camp), "lost");
			PathfinderMob captain = captain(level, r, standing(men(level, r)));
			if (captain != null) {
				say(level, captain, "again", Speech.GOLD);
			}
		}
		if (leader != null) {
			// ((m4) the scouts over it, if any: down to them if won, carrying them off if it broke)
			Faction still = Factions.get(server, r.camp);
			SolmeriScouts.raidOver(leader, r.won && !r.bought, !r.won && !r.bought && r.start > 0 && still != null && !still.fallen());
		}
		JaymosKingdoms.LOGGER.info("Raid on camp {} led by {} is over: {}", r.camp, r.leader, r.won ? "won" : "not won");
	}

	/** Going home: those brought for it walk back to the gate, gone once nobody sees them; a carried leader set down clear of the camp. */
	private static void home(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		List<PathfinderMob> brought = new ArrayList<>();
		for (UUID id : List.copyOf(r.men)) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
				brought.add(m);
			} else if (level.getEntity(id) == null) {
				r.men.remove(id);
			}
		}
		if (r.carried && r.captain != null && level.getEntity(r.captain) instanceof Mob carrier) {
			Entity held = PowersCompat.npcDragging(carrier);
			if (held == null || leader == null || !Downed.isDowned(leader) || Raids.horizontal(carrier.blockPosition(), r.center) > CARRIED_CLEAR) {
				PowersCompat.npcLetGo(carrier);
				r.carried = false;
			}
		}
		for (PathfinderMob m : brought) {
			if (Downed.isDowned(m) || Rulers.target(m) != null) {
				continue;
			}
			m.setHomeTo(r.gate, Raids.RAID_HOME_RADIUS);
			walk(m, r.gate, WALK);
			boolean carrying = r.carried && m.getUUID().equals(r.captain);
			if (!carrying && (level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), VANISH_RANGE, false) == null || now - r.endedAt > HOME_TICKS)) {
				r.men.remove(m.getUUID());
				McaCompat.vanish(m);
			}
		}
		if (!r.haul.isEmpty() && (brought.stream().anyMatch(m -> m.distanceToSqr(Vec3.atCenterOf(r.gate)) < GATHERED * GATHERED * 4)
			|| r.men.isEmpty() || now - r.endedAt > HOME_TICKS)) {
			// (a1) the realm's half of the camp's stores, carried back
			CampRaidEnds.deliver(level, r);
		}
		if (r.men.isEmpty() || now - r.endedAt > HOME_TICKS) {
			RAIDS.remove(r.leader);
		}
	}

	// ---- without the leader ------------------------------------------------------------------------------------------------

	/**
	 * (r5) Not off by the next morning: those brought for it go on their own (a levy of townsfolk stays home and stands down
	 * at the day's end). They get there after the walk.
	 */
	private static void without(ServerLevel level, Raid r, long now) {
		List<PathfinderMob> men = men(level, r);
		PathfinderMob captain = captain(level, r, standing(men));
		if (captain != null) {
			say(level, captain, "without", Speech.GOLD);
		}
		for (PathfinderMob m : men) {
			if (r.called.contains(m.getUUID()) && m instanceof Villager v) {
				CallToArms.Called c = v.getAttached(CallToArms.CALLED);
				if (c != null) {
					CallToArms.standDown(level, v, c);
				}
			}
		}
		r.called.clear();
		if (r.want + r.aidWant <= 0) {
			over(level, r, level.getServer().getPlayerList().getPlayer(r.leader), now);
			return;
		}
		r.phase = Phase.AWAY;
		r.arrive = now + (long)(Math.sqrt(r.gate.distSqr(r.center)) / PACE);
	}

	/** On the road without the leader: off out of sight; there, a fight to see if anyone's near, else settled unseen. */
	private static void away(ServerLevel level, Raid r, long now) {
		for (UUID id : List.copyOf(r.men)) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
				walk(m, r.center, WALK);
				if (level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), VANISH_RANGE, false) == null) {
					r.men.remove(id);
					McaCompat.vanish(m);
				}
			} else if (level.getEntity(id) == null) {
				r.men.remove(id);
			}
		}
		if (now < r.arrive) {
			return;
		}
		Player near = level.getNearestPlayer(r.center.getX() + 0.5, r.center.getY(), r.center.getZ() + 0.5, SEEN_NEAR, false);
		if (near != null && level.isPositionEntityTicking(r.center)) {
			sendIn(level, r);
		} else {
			unseen(level, r, now);
		}
	}

	/** Someone's near the camp when they get there: they come in from the road and go at it, their captain leading. */
	private static void sendIn(ServerLevel level, Raid r) {
		MinecraftServer server = level.getServer();
		Faction realm = Factions.get(server, r.realm);
		if (realm == null) {
			unseen(level, r, level.getGameTime());
			return;
		}
		Vec3 toward = Vec3.atCenterOf(realm.seat()).subtract(Vec3.atCenterOf(r.center)).multiply(1.0, 0.0, 1.0);
		toward = toward.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : toward.normalize();
		BlockPos from = BlockPos.containing(Vec3.atCenterOf(r.center).add(toward.scale(SENT_FROM)));
		RandomSource random = level.getRandom();
		for (UUID id : r.men) {
			// (any still on the road in someone's sight: these are the ones who get there)
			if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
				McaCompat.vanish(m);
			}
		}
		r.men.clear();
		for (int i = 0; i < r.want + r.aidWant; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
			Faction f = i < r.want ? realm : Factions.get(server, r.aid);
			Worker w = f == null ? null : guard(level, f, at, r.center);
			if (w != null) {
				r.men.add(w.mob().getUUID());
			}
		}
		r.captain = r.men.isEmpty() ? null : r.men.getFirst();
		r.start = r.men.size();
		if (r.plan == null) {
			r.plan = Plan.STORM;
		}
		charge(level, r, "go.without");
	}

	/** (r5) Nobody near: the more of them to the camp's band, the likelier they beat it. Their town talks of it either way. */
	private static void unseen(ServerLevel level, Raid r, long now) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, r.camp), realm = Factions.get(server, r.realm);
		if (camp != null && !camp.fallen() && realm != null && !realm.fallen()) {
			int band = FieldMusters.fighters(server, camp);
			int men = r.want + r.aidWant;
			float odds = Mth.clamp(men / (float)Math.max(1, men + band), UNSEEN_LEAST, UNSEEN_MOST);
			RandomSource random = level.getRandom();
			r.won = random.nextFloat() < odds;
			if (r.won) {
				int fallen = Math.round(band * UNSEEN_FALLEN);
				int raiders = camp.holdings().count(Folk.BARBARIAN);
				if (raiders > 1) {
					Factions.update(server, camp.id(), f -> f.withHoldings(f.holdings().adjust(Folk.BARBARIAN, -Math.min(fallen, raiders - 1))));
				}
				FieldMusters.lose(server, camp, fallen);
				// (a1) beaten, it's cleared as any won raid's camp is, a new one to rise elsewhere
				Camps.clearCamp(level, null, camp.id(), null);
			}
			if (!r.won) {
				// (a3) the camp holds it against them; another can be raised in three days
				CampWatch.grudge(server, camp.id(), realm.id());
				ServerPlayer leader = server.getPlayerList().getPlayer(r.leader);
				if (leader != null) {
					TakenHome.lost(leader, camp.id());
				}
			}
			String talk = "talk.jaymoskingdoms.camp_march." + (r.won ? "won." : "lost.");
			Overheard.gossip(server, realm.id(), List.of(Component.translatable(talk + random.nextInt(CallForHelp.LINES)),
				Component.translatable(talk + "reply." + random.nextInt(CallForHelp.LINES))));
			JaymosKingdoms.LOGGER.info("{}'s raid on camp {} went without its leader, unseen: {} (odds {})", realm.name(), r.camp, r.won ? "won" : "lost", odds);
		}
		over(level, r, server.getPlayerList().getPlayer(r.leader), now);
		RAIDS.remove(r.leader);
	}

	// ---- the realm's scout (m5) -------------------------------------------------------------------------------------------------

	/**
	 * (Andy's pick m5) Before the raid sets out one of the realm's scouts runs ahead to the camp. Out of sight, they are gone the
	 * time it takes to get there and back at a run; then they come up to the leader wherever the raid is, say how many there are
	 * and how many are held, and hand over a map of it (the camp marked, the count written on it). The count goes on the leader's
	 * scout reports too ({@link ScoutReports#counted}). Then they go with the raid.
	 */
	private static void scout(ServerLevel level, Raid r, @Nullable ServerPlayer leader, long now) {
		if (r.counted) {
			return;
		}
		if (r.scoutSent < 0L) {
			if (r.phase == Phase.MUSTER && leader != null && r.arrived > 0 && level.isPositionEntityTicking(r.gate)
				&& leader.distanceToSqr(Vec3.atCenterOf(r.gate)) < (SET_OUT * 3) * (SET_OUT * 3)) {
				sendScout(level, r);
			}
			return;
		}
		Entity e = r.scout == null ? null : level.getEntity(r.scout);
		if (r.scoutGone < 0L) {
			// (on the way out of sight)
			if (!(e instanceof PathfinderMob m) || !m.isAlive()) {
				r.counted = true;
				return;
			}
			if (m.distanceToSqr(Vec3.atCenterOf(r.gate)) > SCOUT_GONE * SCOUT_GONE || now - r.scoutSent > SCOUT_OUT_MOST) {
				r.scoutGone = now;
				double far = Math.sqrt(Raids.horizontal(r.gate, r.center));
				r.scoutBack = now + Mth.clamp((long)(far * 2.0 / SCOUT_PACE), SCOUT_LEAST, SCOUT_MOST);
				m.discard();
				r.scout = null;
			} else {
				walk(m, toward(r.gate, r.center, SCOUT_GONE * 1.5), RUN);
			}
			return;
		}
		if (now < r.scoutBack || leader == null) {
			return;
		}
		if (!(e instanceof PathfinderMob m) || !m.isAlive()) {
			// (back: up to the leader from the camp's side)
			Faction f = Factions.get(level.getServer(), r.realm);
			BlockPos from = toward(leader.blockPosition(), r.center, SCOUT_FROM);
			Worker w = f == null || f.fallen() ? null : guard(level, f, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from), from);
			if (w == null) {
				r.counted = true;
				return;
			}
			w.mob().clearHome();
			r.scout = w.mob().getUUID();
			r.scoutBack = now;
			return;
		}
		if (m.distanceTo(leader) <= SCOUT_TELLS || now - r.scoutBack > SCOUT_WAITS) {
			counted(level, r, leader, m);
		} else {
			walk(m, leader.blockPosition(), RUN);
		}
	}

	/** One of the realm's guards, brought out to the gate as a scout, says so and is off toward the camp. */
	private static void sendScout(ServerLevel level, Raid r) {
		r.scoutSent = level.getGameTime();
		Faction f = Factions.get(level.getServer(), r.realm);
		Worker w = f == null || f.fallen() ? null : guard(level, f, r.gate, r.gate);
		if (w == null) {
			r.counted = true;
			return;
		}
		w.mob().clearHome();
		r.scout = w.mob().getUUID();
		say(level, w.mob(), "scout.off", Speech.WHITE);
	}

	/** The scout's count, said and handed over; then they're one of the raid. */
	private static void counted(ServerLevel level, Raid r, ServerPlayer leader, PathfinderMob scout) {
		r.counted = true;
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, r.camp);
		if (camp == null || camp.fallen()) {
			return;
		}
		int fighters = FieldMusters.fighters(server, camp);
		int held;
		if (level.isPositionEntityTicking(r.center)) {
			held = level.getEntitiesOfClass(Villager.class, new AABB(r.center).inflate(TakenHome.COUNT_RANGE), Captives::bound).size();
		} else {
			TakenHome.Taken k = TakenHome.taken(leader);
			held = k != null && k.camp() == r.camp ? k.held().size() : 0;
		}
		scout.getLookControl().setLookAt(leader, 30.0F, 30.0F);
		Speech.sayTo(level, scout, leader, Component.translatable(KEY + "scout.back." + scout.getRandom().nextInt(LINES), fighters, held), Speech.GOLD);
		net.minecraft.world.item.ItemStack map = net.minecraft.world.item.MapItem.create(level, r.center.getX(), r.center.getZ(), (byte)1, true, true);
		net.minecraft.world.item.MapItem.renderBiomePreviewMap(level, map);
		net.minecraft.world.level.saveddata.maps.MapItemSavedData.addTargetDecoration(map, r.center, "camp",
			net.minecraft.world.level.saveddata.maps.MapDecorationTypes.RED_X);
		map.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.raid_scout_map", camp.name()));
		map.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
			Component.translatable("item.jaymoskingdoms.raid_scout_map.fighters", fighters), Component.translatable("item.jaymoskingdoms.raid_scout_map.held", held))));
		if (!leader.getInventory().add(map)) {
			leader.drop(map, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		Camps.CampData d = Camps.data(server, r.camp);
		ScoutReports.counted(server, leader.getUUID(), ScoutReports.campKind(d == null ? Camps.BARBARIAN : d.kind()), r.camp, r.center, fighters, held,
			level.dimension().identifier().toString(), level.getGameTime());
		r.men.add(scout.getUUID());
		if (r.phase != Phase.MUSTER && scout instanceof Villager v) {
			McaCompat.follow(v, leader);
		} else if (r.phase == Phase.MUSTER) {
			scout.setHomeTo(r.gate, (int)GATHERED);
		}
		JaymosKingdoms.LOGGER.info("The scout of {}'s raid counted camp {}: {} fighters, {} held", leader.getScoreboardName(), r.camp, fighters, held);
	}

	/** {@code far} blocks from {@code from} toward {@code to}, level with {@code from}. */
	private static BlockPos toward(BlockPos from, BlockPos to, double far) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ(), d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0) {
			return from;
		}
		double k = Math.min(far, d) / d;
		return from.offset((int)Math.round(dx * k), 0, (int)Math.round(dz * k));
	}

	// ---- bits --------------------------------------------------------------------------------------------------------------

	private static void say(ServerLevel level, Mob who, String key, int color) {
		Speech.urgent(level, who, Component.translatable(KEY + key + "." + who.getRandom().nextInt(LINES)), color, CAMP_REACH, CutTalks.Cause.ALARM);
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

	// ---- the plan --------------------------------------------------------------------------------------------------------

	/** (l3) The captain asks how you'll go at them; your answer is the plan. */
	private static final class PlanScript implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			Raid r = RAIDS.get(player.getUUID());
			if (r == null || r.phase == Phase.FIGHT || r.phase == Phase.HOME || r.phase == Phase.AWAY) {
				return null;
			}
			int n = t.<Integer>get("line") == null ? 0 : t.<Integer>get("line");
			if ("price".equals(t.step)) {
				return price(t, player, r, n);
			}
			if (!"start".equals(t.step)) {
				return null;
			}
			Faction camp = Factions.get(player.level().getServer(), r.camp);
			Component name = Component.literal(camp == null ? "" : camp.name());
			List<TalkThreads.Answer> answers = new ArrayList<>();
			for (Plan p : Plan.values()) {
				answers.add(TalkThreads.Answer.of(PLAN_KEY + "a." + p.key(), x -> {
					Raid now = RAIDS.get(player.getUUID());
					if (now != null) {
						now.plan = p;
					}
					x.end(Component.translatable(PLAN_KEY + "ok." + p.key() + "." + n, Recollections.nameTo(player, x.who)));
				}));
			}
			return new TalkThreads.Step(Component.translatable(PLAN_KEY + "ask." + n, Recollections.nameTo(player, t.who), name), List.of(), List.copyOf(answers));
		}

		/** (a parley) The chief's price, put to the leader by the captain: pay it, or go in. */
		private static TalkThreads.@Nullable Step price(TalkThreads.Thread t, ServerPlayer player, Raid r, int n) {
			if (r.price < 0L || r.phase != Phase.HOLD) {
				return null;
			}
			Faction camp = Factions.get(player.level().getServer(), r.camp);
			Component text = Money.text(camp, Money.worth(r.price));
			return TalkThreads.Step.of(Component.translatable(PLAN_KEY + "price." + n, Recollections.nameTo(player, t.who), text),
				TalkThreads.Answer.of(PLAN_KEY + "a.pay", x -> {
					Raid now = RAIDS.get(player.getUUID());
					if (now == null || now.phase != Phase.HOLD || now.price < 0L) {
						x.end(null);
						return;
					}
					if (player.isCreative() || Money.charge(player, camp, Money.worth(now.price))) {
						x.end(Component.translatable(PLAN_KEY + "paid." + n));
						paid(player, now);
					} else {
						x.go("price", Component.translatable(PLAN_KEY + "cant_pay." + n));
					}
				}, text),
				TalkThreads.Answer.of(PLAN_KEY + "a.go_in", x -> {
					x.end(Component.translatable(PLAN_KEY + "go_in." + n));
					Raid now = RAIDS.get(player.getUUID());
					if (now != null && now.phase == Phase.HOLD) {
						charge(player.level(), now, "go.order");
					}
				}));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}
	}
}
