package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Riding with a caravan or a band (Andy's A-Life pick c5, 2026-12-18, after STALKER's guides who take you along their
 * routes). Hail a caravan's carter or guard, or the one leading a band of people on the road (hunters, pilgrims, a
 * merchant and his hands, adventurers, a patrol; not bandits, and a named party has its own walk), and ask to ride with
 * them: {@link #FARE_BASE} and one more for every {@link #FARE_PER_BLOCKS} blocks to where they're bound (at most
 * {@link #FARE_MOST}), paid into their home's treasury. One wanted by their realm is turned away.
 * <ul>
 * <li><b>For real</b>: you go with them along their road; fall more than {@link #WAIT_FOR} behind and they stand for
 * you, more than {@link #LOSE} and they've lost you (the ride's over). Whatever the road holds, it holds for you too.</li>
 * <li><b>Sleeping the way</b>: "Wake me when we're there": everything goes dark a moment ({@link #SLEEP_TICKS}), and you
 * wake with them {@link #SHORT} blocks short of where they're bound, the column about you. Not always safely: bandits
 * from the nearest camp may be waiting there ({@link #AMBUSH}, by night {@link #AMBUSH_NIGHT}).</li>
 * <li>They tell you when you're there, and the ride's done; or you leave them whenever you like.</li>
 * </ul>
 * Rides last while you're on: logging out ends one.
 */
final class RideAlong {
	/** Kinds of group: a band ({@link Bands}), a caravan ({@link Caravans}). */
	static final String BAND = "band", CARAVAN = "caravan";
	/** The fare (emeralds' worth): a base, one more for every this many blocks, at most. */
	static final int FARE_BASE = 1, FARE_PER_BLOCKS = 128, FARE_MOST = 6;
	/** Rides are offered only where they're bound this far off, at least (blocks). */
	static final double LEAST = 64.0;
	/** They stand for a rider this far behind; they've lost one this far behind (blocks). */
	static final double WAIT_FOR = 14.0, LOSE = 64.0;
	/** There within this of where they were bound (blocks). */
	static final double ARRIVE = 24.0;
	/** Asleep this long (ticks), and set down this far short of where they're bound (blocks). */
	static final int SLEEP_TICKS = 60;
	static final double SHORT = 24.0;
	/** The chance bandits are waiting where you wake, by day and by night; from a camp this near at most (blocks), this far off you (blocks). */
	static final float AMBUSH = 0.15F, AMBUSH_NIGHT = 0.3F;
	static final double AMBUSH_CAMP = 900.0, AMBUSH_FROM = 22.0;
	/** Ambushers: at least, and up to this many more. */
	static final int AMBUSHERS = 3, AMBUSHERS_MORE = 2;
	/** Lines of each kind. */
	static final int LINES = 3;

	/** A rider's ride: with whom (kind and id), where they're bound, and when they wake if they're asleep (0: awake). */
	private static final class Ride {
		final String kind, id;
		final BlockPos goal;
		long wake;

		Ride(String kind, String id, BlockPos goal) {
			this.kind = kind;
			this.id = id;
			this.goal = goal;
		}
	}

	/** What a hailed one is of: a caravan or band's kind, id, where it's bound, who leads it, its home faction (-1: none). */
	private record Group(String kind, String id, BlockPos goal, Entity lead, int home) {
	}

	private static final Map<UUID, Ride> RIDES = new HashMap<>();

	private RideAlong() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RideAlong::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RIDES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RIDES.clear());
	}

	// ---- whose -------------------------------------------------------------------------------------------------------------

	private static @Nullable Group group(ServerLevel level, Entity who) {
		MinecraftServer server = level.getServer();
		int caravan = Caravans.liveOf(who);
		if (caravan >= 0) {
			BlockPos goal = Caravans.bound(server, caravan);
			Entity lead = Caravans.master(level, caravan);
			Caravans.Caravan c = Caravans.get(server, caravan);
			return goal == null || lead == null || c == null ? null : new Group(CARAVAN, Integer.toString(caravan), goal, lead, c.home());
		}
		Bands.Band b = Bands.of(who);
		Bands.BandKind k = b == null ? null : b.kindOf();
		if (k == null || k == Bands.BandKind.MONSTERS || k == Bands.BandKind.BANDITS || k == Bands.BandKind.HIGHWAYMEN
			|| k == Bands.BandKind.RONIN || k == Bands.BandKind.NAMED || b.phase() != Bands.TRAVEL) {
			return null;
		}
		Entity lead = lead(level, b);
		return lead == null ? null : new Group(BAND, b.id(), b.goal(), lead, b.home());
	}

	private static @Nullable Mob lead(ServerLevel level, Bands.Band b) {
		for (Bands.Member m : b.members()) {
			if (m.inWorld() && level.getEntity(UUID.fromString(m.uuid())) instanceof Mob mob && mob.isAlive() && !Downed.isDowned(mob)) {
				return mob;
			}
		}
		return null;
	}

	/** The one leading {@code r}'s group in the world now, or null. */
	private static @Nullable Entity lead(ServerLevel level, Ride r) {
		if (r.kind.equals(CARAVAN)) {
			try {
				return Caravans.master(level, Integer.parseInt(r.id));
			} catch (NumberFormatException e) {
				return null;
			}
		}
		Bands.Band b = Bands.bands(level.getServer()).get(r.id);
		return b == null ? null : lead(level, b);
	}

	private static int fare(Entity lead, BlockPos goal) {
		int blocks = (int)Math.hypot(lead.getX() - goal.getX(), lead.getZ() - goal.getZ());
		return Math.min(FARE_MOST, FARE_BASE + blocks / FARE_PER_BLOCKS);
	}

	// ---- hails -------------------------------------------------------------------------------------------------------------

	/** (From {@link Hails}) ride with us, or (riding) wake me when we're there and I'll leave you here. */
	static long offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Mob mob) || Downed.isDowned(mob) || Captives.bound(mob) || Comrades.target(mob) != null
			|| !(player.level() instanceof ServerLevel level)) {
			return 0L;
		}
		Group g = group(level, who);
		if (g == null) {
			return 0L;
		}
		Ride r = RIDES.get(player.getUUID());
		if (r != null) {
			if (!r.kind.equals(g.kind()) || !r.id.equals(g.id())) {
				return 0L;
			}
			return (r.wake == 0L ? Hails.Act.RIDE_SLEEP.hiBit() : 0L) | Hails.Act.RIDE_LEAVE.hiBit();
		}
		return Math.hypot(who.getX() - g.goal().getX(), who.getZ() - g.goal().getZ()) >= LEAST ? Hails.Act.RIDE_ALONG.hiBit() : 0L;
	}

	/** "Can I ride with you?": the fare, and off you go with them; not if you're wanted by their realm, or can't pay. */
	static void along(ServerLevel level, ServerPlayer player, Mob mob) {
		Group g = group(level, mob);
		if (g == null || RIDES.containsKey(player.getUUID())) {
			return;
		}
		RandomSource random = level.getRandom();
		MinecraftServer server = level.getServer();
		Faction home = g.home() >= 0 ? Factions.get(server, g.home()) : null;
		if (home != null && Theft.wanted(player, home.id())) {
			Speech.tell(level, mob, player, Component.translatable("ride.jaymoskingdoms.no." + random.nextInt(LINES)), Speech.WHITE);
			return;
		}
		int fare = fare(g.lead(), g.goal());
		if (!Money.charge(player, home, Money.worth(fare))) {
			Speech.tell(level, mob, player, Component.translatable("ride.jaymoskingdoms.poor." + random.nextInt(LINES), Money.text(home, Money.worth(fare))),
				Speech.WHITE);
			return;
		}
		if (home != null && !player.hasInfiniteMaterials()) {
			Factions.update(server, home.id(), f -> f.withTreasury(f.treasury() + fare));
		}
		RIDES.put(player.getUUID(), new Ride(g.kind(), g.id(), g.goal()));
		Speech.tell(level, mob, player, Component.translatable("ride.jaymoskingdoms.yes." + random.nextInt(LINES), where(server, g.goal())), Speech.WHITE);
	}

	/** Where they're bound, as said: the town or place by name, else "on along the road". */
	private static Component where(MinecraftServer server, BlockPos goal) {
		BoardPlaces.Place p = BoardPlaces.nearest(server, goal, ARRIVE, x -> !x.name().isEmpty());
		return p != null ? Component.literal(p.name()) : Component.translatable("ride.jaymoskingdoms.where.road");
	}

	/** "Wake me when we're there": dark a moment, then there (or nearly). */
	static void sleep(ServerLevel level, ServerPlayer player, Mob mob) {
		Ride r = RIDES.get(player.getUUID());
		if (r == null || r.wake != 0L) {
			return;
		}
		r.wake = level.getGameTime() + SLEEP_TICKS;
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, SLEEP_TICKS + 40, 0, false, false));
		Speech.tell(level, mob, player, Component.translatable("ride.jaymoskingdoms.sleep." + level.getRandom().nextInt(LINES)), Speech.WHITE);
	}

	/** "I'll get down here." */
	static void leave(ServerLevel level, ServerPlayer player, Mob mob) {
		if (RIDES.remove(player.getUUID()) != null) {
			Speech.tell(level, mob, player, Component.translatable("ride.jaymoskingdoms.leave." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}

	// ---- on the road -------------------------------------------------------------------------------------------------------

	/**
	 * (From {@link Bands#live} and {@link Caravans}) whether group {@code kind}/{@code id}, led by {@code lead}, stands for
	 * one riding with it who's fallen behind (and drops a rider it's lost).
	 */
	static boolean holds(ServerLevel level, String kind, String id, Entity lead) {
		if (RIDES.isEmpty()) {
			return false;
		}
		for (Map.Entry<UUID, Ride> e : new ArrayList<>(RIDES.entrySet())) {
			Ride r = e.getValue();
			if (!r.kind.equals(kind) || !r.id.equals(id) || r.wake != 0L) {
				continue;
			}
			ServerPlayer rider = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (rider == null || rider.level() != lead.level()) {
				continue;
			}
			double d = rider.distanceTo(lead);
			if (d > LOSE) {
				RIDES.remove(e.getKey());
				continue;
			}
			if (d > WAIT_FOR) {
				if (lead instanceof Mob m) {
					m.getNavigation().stop();
					m.getLookControl().setLookAt(rider);
				}
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (RIDES.isEmpty() || server.getTickCount() % 5 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Map.Entry<UUID, Ride> e : new ArrayList<>(RIDES.entrySet())) {
			Ride r = e.getValue();
			ServerPlayer rider = server.getPlayerList().getPlayer(e.getKey());
			Entity lead = lead(level, r);
			if (rider == null || !rider.isAlive() || rider.level() != level || lead == null) {
				// (the group's gone: broken up, beaten, or back on paper with nobody about)
				RIDES.remove(e.getKey());
				continue;
			}
			if (r.wake != 0L) {
				if (now >= r.wake) {
					wake(level, rider, r, lead);
				}
				continue;
			}
			if (Math.hypot(lead.getX() - r.goal.getX(), lead.getZ() - r.goal.getZ()) <= ARRIVE) {
				RIDES.remove(e.getKey());
				Speech.tell(level, lead, rider, Component.translatable("ride.jaymoskingdoms.there." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			}
		}
	}

	/** Awake, and there (or nearly): the rider set down {@link #SHORT} short of where they're bound, the group with them; maybe bandits. */
	private static void wake(ServerLevel level, ServerPlayer rider, Ride r, Entity lead) {
		Vec3 from = lead.position();
		Vec3 goal = Vec3.atBottomCenterOf(r.goal);
		Vec3 flat = new Vec3(from.x - goal.x, 0.0, from.z - goal.z);
		double len = flat.length();
		Vec3 spot = len > SHORT ? goal.add(flat.scale(SHORT / len)) : from;
		BlockPos top = Journeys.ground(level, BlockPos.containing(spot));
		if (top == null) {
			// (the far end is loading: still asleep a little longer)
			MobEffectInstance blind = rider.getEffect(MobEffects.BLINDNESS);
			if (blind == null || blind.getDuration() < 20) {
				rider.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false));
			}
			return;
		}
		r.wake = 0L;
		BlockPos stand = Construction.standable(level, top, 4);
		Vec3 to = Vec3.atBottomCenterOf(stand);
		// (the rider first, so the far end is loading for them before the group comes)
		rider.teleportTo(level, to.x, to.y, to.z, Set.of(), rider.getYRot(), rider.getXRot(), false);
		boolean carried;
		if (r.kind.equals(CARAVAN)) {
			carried = Caravans.carry(level, Integer.parseInt(r.id), from, to.add(-flat.x / Math.max(1.0, len) * 3.0, 0.0, -flat.z / Math.max(1.0, len) * 3.0));
		} else {
			Bands.Band b = Bands.bands(level.getServer()).get(r.id);
			carried = b != null && Bands.carry(level, b, to.add(3.0, 0.0, 0.0));
		}
		if (!carried) {
			RIDES.remove(rider.getUUID());
			return;
		}
		Entity now = lead(level, r);
		if (now != null) {
			Speech.tell(level, now, rider, Component.translatable("ride.jaymoskingdoms.woke." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
		float chance = Bands.night(level) ? AMBUSH_NIGHT : AMBUSH;
		if (level.getRandom().nextFloat() < chance) {
			ambush(level, rider, stand, now);
		}
	}

	/** Bandits from the nearest camp, waiting where the rider woke. */
	private static void ambush(ServerLevel level, ServerPlayer rider, BlockPos at, @Nullable Entity lead) {
		MinecraftServer server = level.getServer();
		Faction camp = null;
		double best = AMBUSH_CAMP * AMBUSH_CAMP;
		for (Map.Entry<String, Camps.CampData> e : Camps.all(server).entrySet()) {
			Camps.CampData data = e.getValue();
			if (data.clearedAt() >= 0 || !(Camps.BARBARIAN.equals(data.kind()) || IllagerSites.BANDIT.equals(data.kind()))) {
				continue;
			}
			Faction f;
			try {
				f = Factions.get(server, Integer.parseInt(e.getKey()));
			} catch (NumberFormatException x) {
				continue;
			}
			double d = f == null || f.fallen() ? Double.MAX_VALUE : f.seat().distSqr(at);
			if (d < best) {
				best = d;
				camp = f;
			}
		}
		if (camp == null) {
			return;
		}
		RandomSource random = level.getRandom();
		int n = AMBUSHERS + random.nextInt(AMBUSHERS_MORE + 1);
		double side = random.nextDouble() * Math.PI * 2.0;
		int made = 0;
		for (int i = 0; i < n; i++) {
			double a = side + (random.nextDouble() - 0.5) * 1.2;
			BlockPos spot = BlockPos.containing(at.getX() + Math.cos(a) * AMBUSH_FROM, at.getY(), at.getZ() + Math.sin(a) * AMBUSH_FROM);
			BlockPos ground = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot), 3);
			Mob bandit = BandKits.make(level, camp.id(), at, "bandit", ground);
			if (bandit != null) {
				Comrades.aim(bandit, rider);
				made++;
			}
		}
		if (made > 0 && lead != null) {
			Speech.tell(level, lead, rider, Component.translatable("ride.jaymoskingdoms.ambush." + random.nextInt(LINES)), Speech.WHITE);
		}
		JaymosKingdoms.LOGGER.debug("[board] {} bandits of {} waiting for a rider at {}", made, camp.name(), at);
	}
}
