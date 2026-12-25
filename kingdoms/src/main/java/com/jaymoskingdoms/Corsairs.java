package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Deck;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.Sailing;
import com.jaymoskingdoms.sailing.SeaRoutes;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.jaymoskingdoms.sailing.ShotKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.42) Sailing, stage 3: the captains of the ships that sail on their own ({@link Crew}). Each one keeps a lookout,
 * and by his side:
 *
 * <ul>
 * <li>a <b>pirate</b> patrols the coast round his cove, runs down any ship players sail, any merchantman and any
 * warship he sights, comes about to bring his guns to bear and fires broadsides as she crosses them; he sails to the
 * raid when his cove sends a landing party ashore ({@link PirateCoves});</li>
 * <li>a kingdom's <b>warship</b> patrols off its harbour and engages pirates near it, and players its realm counts as
 * enemies ({@link Navies});</li>
 * <li>a <b>merchantman</b> sails for another realm's harbour and runs from pirates.</li>
 * </ul>
 *
 * <p>Her gunners lay their own guns, each on the ship they're fighting, leading her as she sails; they load again
 * while they live (faster with a powder monkey aboard). Kill her captain and she drifts; kill her gunners too and her
 * guns go quiet, and her hold is yours: each player's own share of it, as Lootr shares a chest. A ship that founders
 * takes her crew down with her.
 */
final class Corsairs implements Ship.Captaincy {
	/** How far each side sights a foe (blocks). */
	static final double PIRATE_SIGHT = 80.0, NAVY_SIGHT = 96.0, MERCHANT_SIGHT = 48.0;
	/** Patrolling: how far from home, and how near a waypoint counts as reached; how far a chase may draw her from home. */
	static final double PATROL = 96.0, NAVY_PATROL = 72.0, WAYPOINT_REACH = 12.0, PIRATE_LEASH = 240.0, NAVY_LEASH = 180.0;
	/** She comes about to fight inside this, and sheers off when closer than this (blocks). */
	static final double ENGAGE = 30.0, TOO_CLOSE = 12.0;
	/** Sail set: patrolling, chasing, fighting, running. */
	static final double PATROL_SAIL = 0.5, CHASE_SAIL = 1.0, FIGHT_SAIL = 0.6, RUN_SAIL = 1.0;
	/**
	 * A fleet (Navies#fleetOf): its ships keep station on its flagship within this (blocks), this far astern of her a
	 * pair (and this far out on her quarter), easing sail within this of their place; and go to a fleet-mate's foe within this.
	 */
	static final double FLEET_REACH = 400.0, STATION_ASTERN = 24.0, STATION_ABEAM = 14.0, STATION_CLOSE = 12.0, RALLY = 200.0;
	/** Under oars when her sails give less than this (blocks a tick: she's head to wind). */
	static final double ROW_BELOW = 0.12;
	/** Her guns: their reach, the least range, how far off their line they're laid (a cosine), and how long a reload takes (ticks). */
	static final double GUN_RANGE = 52.0, GUN_NEAREST = 5.0, GUN_ARC = 0.86;
	static final int RELOAD = 160, RELOAD_MONKEY = 100, GUN_GAP = 4;
	/** (0.7.490) With no ship to fight, how often (ticks) her gunners look ashore for a foe; between looks they keep the last one. */
	static final int SHORE_LOOK = 30;
	/** How fast round shot flies and falls (as {@code ShipShot}), and how much they miss by (degrees). */
	static final double SHOT_SPEED = 1.6, SHOT_FALL = 0.015;
	/**
	 * (0.7.490) Shelling the shore her cove raids: how far her lookout sees a target ashore, how far grape carries, how near
	 * the raid's landing she lies to lay her broadside on it, and the sail she keeps to hold her station.
	 */
	static final double SHORE_SIGHT = 52.0, GRAPE_RANGE = 20.0, GRAPE_PICK = 0.6, SHORE_STATION = 36.0, SHORE_SAIL = 0.15;
	/**
	 * (0.7.490) Her guns hold off anywhere one of her own landing party is within this (blocks: past a shell's burst and
	 * its crater), and lay on the ground ashore this far apart (blocks) as they look along the line in for clear ground.
	 */
	static final double SHORE_CLEAR = 8.0, SHORE_STEP = 3.0;
	static final float AIM_SPREAD = 1.2F, LOWEST = -6.0F, HIGHEST = 18.0F;
	/** How often (ticks) her captain looks about; how many looks she may lie stuck before she backs off; how long she backs. */
	static final int THINK = 10, STUCK_LOOKS = 12, BACK_LOOKS = 10;
	/** (0.7.285) She takes to her sweeps to come round more than this (degrees) off her heading. */
	static final float TURN_UNDER_OARS = 35.0F;
	/** (0.7.285) Making for nowhere in particular, she works out a course to a point this far (blocks) along her heading. */
	static final double ROUTE_AIM = 160.0;
	/**
	 * (0.7.243) Embayed, she makes for open water this far off (blocks; farther each try, up to the most), for at most
	 * this long (ticks), and her tries start over once she's this far from where she last lay stuck. How far ahead on her
	 * heading she aims to come out.
	 */
	static final double DETOUR = 48.0, DETOUR_MOST = 160.0, DETOUR_FORGIVE = 96.0, DETOUR_AIM = 256.0;
	static final int DETOUR_TICKS = 600;
	/** A merchantman's done when she's this near her harbour. */
	static final double ARRIVE = 22.0;
	/** Plundering a realm's ship: reputation lost with it. */
	static final int REP_PLUNDER = -60;
	/** A hold's share: how many slots. */
	static final int SHARE = 27;
	/**
	 * (0.7.179) Her crew about her deck: how fast a hand strolls, a gunner goes to his guns, anyone runs in a fight
	 * (blocks a tick); how far a hand strolls (blocks); how long each idles where they stop (ticks; a hand's is up to
	 * four times this, twice that in a fight); how near his gun a gunner must stand to load it; how often fallen
	 * gunners' guns are taken up (ticks).
	 */
	static final double WALK_PACE = 0.07, GUNNER_PACE = 0.1, RUN_PACE = 0.16, STROLL = 9.0, AT_GUN = 0.6;
	static final int HAND_IDLE = 60, GUNNER_IDLE = 20, MONKEY_IDLE = 20, MAN_CHECK = 20;
	/** A hand with no way along her decks to a gun is reckoned this much farther off (blocks, squared). */
	static final double NO_WAY = 1.0E6;

	private Corsairs() {
	}

	static void register() {
		Ship.captaincy = new Corsairs();
	}

	// ---- launching ----------------------------------------------------------------------------------------------------

	/** Who sails her: her captain's role, her gunners', the rest, and how many hands besides the gunners and boys. */
	record Complement(int captain, int gunner, int hand, int hands, int boys) {
	}

	/**
	 * Builds a {@code rig} in {@code look} at {@code water} (bow toward {@code bow}) and mans her for {@code faction}: her
	 * captain at the helm, a gunner to each gun or two, the rest about her deck. Null if she couldn't be launched there.
	 */
	static @Nullable Ship launch(ServerLevel level, Fleet.Rig rig, Fleet.Look look, BlockPos water, Direction bow, Crew crew, Faction faction,
		Complement complement) {
		Ship ship = Fleet.launch(level, rig, look, water, bow, crew);
		if (ship == null) {
			return null;
		}
		man(level, ship, crew, faction, complement);
		return ship;
	}

	/** {@code ship}'s company mustered aboard her: her captain at the helm, gunners to her guns, her boys and hands about her deck. */
	static void man(ServerLevel level, Ship ship, Crew crew, Faction faction, Complement complement) {
		Fleet.Stations stations = Fleet.stations(ship);
		BlockPos home = crew.home;
		if (stations.helm() != null) {
			LivingEntity captain = hand(level, ship, faction, complement.captain(), stations.helm(), home, crew.side);
			if (captain != null) {
				crew.captain = captain.getUUID();
			}
		}
		// a gunner to each gun, two guns to a gunner on a big ship's far side
		List<Map.Entry<Long, Vec3>> guns = new ArrayList<>(stations.guns().entrySet());
		int gunners = Math.max(1, (guns.size() + 1) / 2 + (guns.size() >= 6 ? 1 : 0));
		List<LivingEntity> crewed = new ArrayList<>();
		for (int i = 0; i < guns.size(); i++) {
			Map.Entry<Long, Vec3> gun = guns.get(i);
			if (i < gunners) {
				LivingEntity g = hand(level, ship, faction, complement.gunner(), gun.getValue(), home, crew.side);
				if (g != null) {
					crewed.add(g);
				}
			}
			if (!crewed.isEmpty()) {
				crew.gunners.put(gun.getKey(), crewed.get(i % crewed.size()).getUUID());
			}
		}
		List<Vec3> deck = new ArrayList<>(stations.deck());
		java.util.Collections.shuffle(deck, new java.util.Random(level.getRandom().nextLong()));
		int k = 0;
		for (int i = 0; i < complement.boys() && k < deck.size(); i++) {
			hand(level, ship, faction, Pirates.POWDER_MONKEY, deck.get(k++), home, crew.side);
		}
		for (int i = 0; i < complement.hands() && k < deck.size(); i++) {
			hand(level, ship, faction, complement.hand(), deck.get(k++), home, crew.side);
		}
	}

	/**
	 * One of her crew, of {@code role}, at {@code seat}: (0.7.242) with MCA, one of its villagers in the gear a folk of
	 * that role would wear ({@link Crewmen}; (0.7.259) every one a sailor, weapons stowed till a fight); without it, the folk.
	 */
	static @Nullable LivingEntity hand(ServerLevel level, Ship ship, Faction faction, int role, Vec3 seat, BlockPos home, Crew.Side side) {
		LivingEntity back = Crewmen.waiting(level, faction.id(), side, role, home);
		if (back != null) {
			// (0.7.242) one of her hands who signed on again, waiting in port: aboard before anyone new
			back.setAttached(Ship.SEAT, seat);
			if (ship.takeAboard(back, seat)) {
				return back;
			}
		}
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		Vec3 at = ship.toWorld(seat.x, seat.y, seat.z);
		folk.snapTo(at.x, at.y, at.z, ship.getYRot(), 0.0F);
		folk.setup(role, faction, home, 256);
		LivingEntity hand = Crewmen.villager(level, folk, side);
		if (hand != null) {
			// (the folk was only ever its pattern: never in the world)
			folk.discard();
			hand.setAttached(Ship.SEAT, seat);
		} else {
			folk.setAttached(Ship.SEAT, seat);
			level.addFreshEntity(folk);
			hand = folk;
		}
		if (!ship.takeAboard(hand, seat)) {
			hand.discard();
			return null;
		}
		return hand;
	}

	// ---- at the helm ------------------------------------------------------------------------------------------------

	@Override
	public @Nullable Input helm(ServerLevel level, Ship ship, Crew crew) {
		long now = level.getGameTime();
		if (LavaRovers.is(crew)) {
			// the piglins' lava ships: guns as anyone's, the rest their own way
			LavaRovers.look(level, ship, crew);
			if (now % 2 == 0) {
				this.gunnery(level, ship, crew, crew.target >= 0 && level.getEntity(crew.target) instanceof Ship s && !s.isRemoved() && !s.foundering() ? s : null, now);
			}
			LavaRovers.deckwork(level, ship, crew);
			return LavaRovers.helm(level, ship, crew);
		}
		if (SolmereShips.is(crew)) {
			// (the Solmeri's own ships, between their cities: no guns, no stores, nobody's foe)
			return SolmereShips.helm(level, ship, crew);
		}
		if (SolmereRaidShip.is(crew)) {
			// (nor the one they come to conquer in)
			return SolmereRaidShip.helm(level, ship, crew);
		}
		// (0.7.437) a far ground's sea rover long out with nobody near is gone again (and a merchantman met at sea, SeaPassers)
		if ((crew.side == Crew.Side.PIRATE || crew.side == Crew.Side.MERCHANT) && FarGrounds.stowIdle(level, ship)) {
			return null;
		}
		Ship foe = crew.target >= 0 && level.getEntity(crew.target) instanceof Ship s && !s.isRemoved() && !s.foundering() ? s : null;
		// (0.7.490) a shore mark not refreshed lately (captain gone, raid over) is dropped
		if (crew.shore != null && now - crew.shoreSet > SHORE_LOOK + THINK) {
			crew.shore = null;
			crew.shoreLiving = false;
		}
		if (now % 2 == 0) {
			this.gunnery(level, ship, crew, foe, now);
		}
		// her stores: a day's food a day for each hand, hunger when it's gone (Provisions)
		Provisions.tick(level, ship, crew, now);
		this.deckwork(level, ship, crew, foe, now);
		if (crew.side == Crew.Side.WHALER) {
			Whalers.helm(level, ship, crew);
		}
		if (!crew.captained(ship)) {
			// (0.7.490) no captain to think: her gunners still look ashore (or drop a stale mark) every so often
			if (crew.side == Crew.Side.PIRATE && (now + ship.getId()) % THINK == 0) {
				this.lookAshore(level, ship, crew, foe);
			}
			return null;
		}
		if (SkyFleets.is(crew) && ship.flying()) {
			// (a fleet over the Cloud Sea: in its wedge behind its leader, or leading it on patrol or voyage)
			return SkyFleets.helm(level, ship, crew);
		}
		if (SkyShips.sky(crew) && ship.flying()) {
			// an airship's captain: a sky pirate circles what he has marked and comes down on it; a patrol rounds her realm
			return SkyShips.PIRATE.equals(crew.flag) ? SkyPirates.helm(level, ship, crew) : AirPatrols.helm(level, ship, crew);
		}
		if ((now + ship.getId()) % THINK == 0) {
			this.think(level, ship, crew);
		}
		return Fleet.steer(ship, crew.wantYaw, crew.wantSail, crew.row, crew.astern);
	}

	/**
	 * (0.7.490) Her gunners' shore mark: none with a ship to fight or off the pirate side; her cove's landing party ashore, the
	 * shore it's fighting on; otherwise any foe of her cove ashore in range, looked for now and then. Runs with or without a
	 * captain, so a mark never outlives its look.
	 */
	private void lookAshore(ServerLevel level, Ship ship, Crew crew, @Nullable Ship foe) {
		long tick = level.getGameTime();
		if (foe != null || crew.side != Crew.Side.PIRATE) {
			crew.shore = null;
			crew.shoreLiving = false;
		} else if (PirateCoves.raiding(level, crew)) {
			crew.shore = this.shoreTarget(level, ship, crew);
			crew.shoreSet = tick;
		} else if (tick - crew.shoreLooked >= SHORE_LOOK || tick < crew.shoreLooked) {
			crew.shoreLooked = tick;
			crew.shore = this.shoreFoe(level, ship, crew);
			crew.shoreLiving = crew.shore != null;
			crew.shoreSet = tick;
		}
	}

	/** Her captain looks about him: his foe, what he does about it, and the helm he sets. */
	private void think(ServerLevel level, Ship ship, Crew crew) {
		RandomSource random = level.getRandom();
		double fromHome = Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.home));
		Ship foe = this.lookout(level, ship, crew);
		double leash = crew.side == Crew.Side.NAVY ? NAVY_LEASH : PIRATE_LEASH;
		if (foe != null && crew.side != Crew.Side.MERCHANT && crew.side != Crew.Side.WHALER && crew.side != Crew.Side.FISHER && fromHome > leash) {
			foe = null;
		}
		// a fleet's ship goes to the foe a fleet-mate is fighting, however far from her own harbour
		if (foe == null && crew.side == Crew.Side.NAVY) {
			foe = this.rally(level, ship, crew);
		}
		Vec3 station = foe == null && crew.side == Crew.Side.NAVY ? this.station(level, ship) : null;
		crew.target = foe == null ? -1 : foe.getId();
		crew.goal = null;
		this.lookAshore(level, ship, crew, foe);
		if (foe != null && crew.side == Crew.Side.MERCHANT && !crew.quest.isEmpty() && ErrandsAfield.holdsCourse(level, ship, crew, foe)) {
			// (an escorted merchantman: the sail called out, her escort asked to run or turn; she holds her course meanwhile)
			foe = null;
		}
		float want;
		double sail;
		if (foe != null && (crew.side == Crew.Side.MERCHANT || crew.side == Crew.Side.WHALER || crew.side == Crew.Side.FISHER)) {
			// running: away from her, all sail (a whaler keeps her voyage's place, to take up again)
			if (crew.side == Crew.Side.MERCHANT || crew.side == Crew.Side.FISHER) {
				crew.mode = "run";
			}
			want = Fleet.bearing(ship, foe.getX(), foe.getZ()) + 180.0F;
			sail = RUN_SAIL;
		} else if (foe != null) {
			double d = ship.distanceTo(foe);
			float to = Fleet.bearing(ship, foe.getX() + foe.drift().x * 20.0, foe.getZ() + foe.drift().z * 20.0);
			if (d > ENGAGE) {
				crew.mode = "chase";
				crew.goal = foe.blockPosition();
				want = to;
				sail = CHASE_SAIL;
			} else {
				// come about to bring a broadside to bear: her beam to the foe, the side nearer her heading; sheer off when close
				crew.mode = "engage";
				float port = to - 90.0F, starboard = to + 90.0F;
				want = Math.abs(Mth.wrapDegrees(port - ship.getYRot())) < Math.abs(Mth.wrapDegrees(starboard - ship.getYRot())) ? port : starboard;
				if (d < TOO_CLOSE) {
					want += Mth.wrapDegrees(want - to) > 0 ? 25.0F : -25.0F;
				}
				sail = FIGHT_SAIL;
			}
		} else if (SeaTrade.hoveTo(level, ship)) {
			// hailed by a player (a horn blown near her): she heaves to and waits for them to come alongside and trade
			crew.mode = "hove";
			crew.wantYaw = ship.getYRot();
			crew.wantSail = 0.0;
			crew.row = false;
			crew.astern = false;
			return;
		} else if (Ferries.is(crew) && Ferries.hoveTo(crew)) {
			// a boatman's smack lying off the shore for passengers, hove to with the road screen up, or done and waiting
			crew.mode = "hove";
			crew.wantYaw = ship.getYRot();
			crew.wantSail = 0.0;
			crew.row = false;
			crew.astern = false;
			return;
		} else if (ShipRounds.is(crew)) {
			// a trader or travel ship on her rounds: lying a while at each harbour or isle, then on to the next
			float[] plan = ShipRounds.think(level, ship, crew);
			if (plan == null) {
				crew.wantYaw = ship.getYRot();
				crew.wantSail = 0.0;
				crew.row = false;
				crew.astern = false;
				return;
			}
			want = plan[0];
			sail = plan[1];
		} else if (crew.side == Crew.Side.FISHER) {
			// a fishing smack: out to her grounds, fishing there a while, then on to fresh grounds or home with the catch,
			// where she ties up a while before putting out again
			float[] plan = Fishers.think(level, ship, crew);
			if (plan == null) {
				crew.wantYaw = ship.getYRot();
				crew.wantSail = 0.0;
				crew.row = false;
				crew.astern = false;
				return;
			}
			want = plan[0];
			sail = plan[1];
		} else if (crew.side == Crew.Side.WHALER) {
			// (0.7.210) a whaler on her voyage: fitting out, outward, hunting, cutting in, homeward
			float[] plan = Whalers.think(level, ship, crew);
			if (plan == null) {
				return;
			}
			want = plan[0];
			sail = plan[1];
		} else if (crew.bound != null) {
			// bound somewhere: a merchantman to her harbour, a pirate to his cove's raid
			double d = Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.bound));
			if (crew.side == Crew.Side.MERCHANT && d < ARRIVE) {
				if (Ferries.is(crew)) {
					// a boatman's smack where she was bound (the isle raised, or home again): she lies there till nobody's near
					Ferries.arrived(level, ship, crew);
				} else if (BlossomTraders.is(crew)) {
					// a blossom trader home at the harbour she trades at: she lies there again
					BlossomTraders.arrived(level, ship, crew);
				} else {
					Navies.arrived(level, ship, crew);
				}
				return;
			}
			crew.mode = crew.side == Crew.Side.MERCHANT ? "voyage" : "raid";
			crew.goal = crew.bound;
			want = Fleet.bearing(ship, crew.bound.getX() + 0.5, crew.bound.getZ() + 0.5);
			sail = d < WAYPOINT_REACH ? 0.0 : d < 40.0 ? PATROL_SAIL : CHASE_SAIL;
			if (crew.side == Crew.Side.PIRATE && !PirateCoves.raiding(level, crew)) {
				crew.bound = null;
			} else if (crew.shore != null && d < SHORE_STATION) {
				// (0.7.490) on station off the landing: her beam to the shore, creeping, her guns bearing
				crew.mode = "shell";
				float to = Fleet.bearing(ship, crew.shore.x, crew.shore.z);
				float port = to - 90.0F, starboard = to + 90.0F;
				want = Math.abs(Mth.wrapDegrees(port - ship.getYRot())) < Math.abs(Mth.wrapDegrees(starboard - ship.getYRot())) ? port : starboard;
				// (0.7.490) on her mark she lies hove to (she still swings her beam round), not creeping off it
				sail = d < WAYPOINT_REACH ? 0.0 : SHORE_SAIL;
			}
		} else if (station != null) {
			// in her fleet's line, on her place astern of the flagship (her heading once she's on it)
			crew.mode = "station";
			crew.goal = BlockPos.containing(station);
			double d = Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.goal));
			Ship admiral = Navies.admiral(level, crew.faction);
			want = d < STATION_CLOSE && admiral != null ? admiral.getYRot() : Fleet.bearing(ship, station.x, station.z);
			sail = d < STATION_CLOSE ? PATROL_SAIL * 0.8 : d < 40.0 ? PATROL_SAIL : CHASE_SAIL;
		} else if (Provisions.heaveTo(ship, crew)) {
			// her stores low (or a fish on a line over her side): she lies hove to while her hands fish (Provisions)
			crew.mode = "fish";
			crew.wantYaw = ship.getYRot();
			crew.wantSail = 0.0;
			crew.row = false;
			crew.astern = false;
			return;
		} else {
			crew.mode = "patrol";
			double range = crew.side == Crew.Side.NAVY ? NAVY_PATROL : PATROL;
			if (crew.waypoint == null || Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.waypoint)) < WAYPOINT_REACH
				|| Math.sqrt(Raids.horizontal(crew.waypoint, crew.home)) > range * 1.2) {
				crew.waypoint = this.waypoint(level, crew, range, random);
			}
			crew.goal = crew.waypoint;
			want = Fleet.bearing(ship, crew.waypoint.getX() + 0.5, crew.waypoint.getZ() + 0.5);
			sail = PATROL_SAIL;
		}
		// (0.7.243) Andy: "the whaling ship got stuck trying to navigate". Her heading through a headland only ever
		// brought her back into the same bay; now, having lain embayed, she makes for open water out of it first
		float aim = want;
		if (crew.detour != null) {
			if (level.getGameTime() > crew.detourUntil || Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.detour)) < WAYPOINT_REACH) {
				crew.detour = null;
			} else if (sail > 0.0) {
				want = Fleet.bearing(ship, crew.detour.getX() + 0.5, crew.detour.getZ() + 0.5);
				sail = Math.max(sail, PATROL_SAIL);
			}
		}
		// (0.7.285) her course round the land to where she's making for (not laying her guns on a foe close by)
		// (0.7.490) nor on station shelling the shore, where her beam, not her bow, bears on her mark
		if (sail > 0.0 && crew.detour == null && !"engage".equals(crew.mode) && !"shell".equals(crew.mode)) {
			BlockPos goal = crew.goal != null ? crew.goal : BlockPos.containing(ship.getX() - Mth.sin(want * Mth.DEG_TO_RAD) * ROUTE_AIM,
				ship.getY(), ship.getZ() + Mth.cos(want * Mth.DEG_TO_RAD) * ROUTE_AIM);
			Float course = SeaRoutes.steer(level, ship, crew, goal);
			if (course != null) {
				want = course;
			}
		}
		// open water ahead, or the nearest heading that has it; embayed, she backs off a while and tries another way
		Float clear = Fleet.heading(level, ship, want);
		if (crew.backing > 0) {
			// (0.7.260) warped off astern (Ship.kedge), her bow brought round toward open water as she comes off. Before,
			// she only took in sail for a few seconds (never long enough to have it in and go astern), so a whaler run up
			// on a beach, or one that crept onto it while fitting out, lay there for good
			crew.backing--;
			crew.astern = true;
			crew.wantYaw = crew.detour != null ? Fleet.bearing(ship, crew.detour.getX() + 0.5, crew.detour.getZ() + 0.5) : ship.getYRot() + 40.0F;
			crew.wantSail = 0.0;
			crew.row = false;
			return;
		}
		crew.astern = false;
		boolean moving = Math.abs(ship.way()) > 0.03;
		// (0.7.260) only a ship that means to make way can be stuck: one hove to (a whaler fitting out at her moorings, her
		// shore close aboard) used to back off over and over, a little further each time, till she was on the beach
		if (sail > 0.0 && (clear == null || !moving && sail > 0.1 && ship.sailsSet() > 0.3)) {
			crew.stuck++;
		} else {
			crew.stuck = Math.max(0, crew.stuck - 1);
		}
		if (crew.stuck > STUCK_LOOKS) {
			crew.stuck = 0;
			crew.backing = BACK_LOOKS;
			ship.kedge(BACK_LOOKS * THINK);
			SeaRoutes.forget(crew);
			crew.waypoint = null;
			if (crew.stuckAt == null || Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.stuckAt)) > DETOUR_FORGIVE) {
				crew.detours = 0;
			}
			crew.stuckAt = ship.blockPosition();
			double reach = Math.min(DETOUR_MOST, DETOUR * (1 + crew.detours++));
			crew.detour = Fleet.offing(level, ship, ship.getX() - Mth.sin(aim * Mth.DEG_TO_RAD) * DETOUR_AIM,
				ship.getZ() + Mth.cos(aim * Mth.DEG_TO_RAD) * DETOUR_AIM, reach);
			crew.detourUntil = level.getGameTime() + DETOUR_TICKS;
		}
		crew.wantYaw = clear != null ? clear : want;
		crew.wantSail = clear != null ? sail : 0.2;
		// (0.7.285) her sweeps out to work her head round in close water, as well as head to wind (Andy: "it needs a way
		// to back up and manuever better. it was so close to open water this time")
		boolean close = clear == null || crew.detour != null || crew.stuck > 0 || !moving
			|| Math.abs(Mth.wrapDegrees(crew.wantYaw - ship.getYRot())) > TURN_UNDER_OARS;
		crew.row = ship.oarSpeed() > 0.0 && sail > 0.0 && (ship.sailSpeed() < ROW_BELOW || close);
	}

	/** A new waypoint at sea round her home (her home itself if none is found). */
	private BlockPos waypoint(ServerLevel level, Crew crew, double range, RandomSource random) {
		BlockPos at = Fleet.openSea(level, crew.home, (int)range, 6, random);
		return at != null ? at : crew.home;
	}

	/**
	 * (0.7.490) Where her guns lay ashore while her cove raids: the nearest living foe of the cove's within sight of the water
	 * (a player it hunts, or someone of the settlement being raided: orcs, villagers, guards), else the raided settlement's
	 * ground itself (its seat, or as near it as her guns reach) so shell and heavy shot strip the shore. Null if nothing is in reach.
	 */
	private @Nullable Vec3 shoreTarget(ServerLevel level, Ship ship, Crew crew) {
		int target = Raids.targetOf(crew.faction);
		Vec3 from = ship.position();
		LivingEntity best = null;
		double bestD = SHORE_SIGHT * SHORE_SIGHT;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, ship.getBoundingBox().inflate(SHORE_SIGHT, 24.0, SHORE_SIGHT),
			e -> e.isAlive() && !e.isSpectator() && !e.isInWater() && !e.isPassenger())) {
			boolean foe = Pirates.prey(crew.faction, e) || target >= 0 && e instanceof Worker w && w.factionId() == target;
			if (!foe || e instanceof Worker w && w.factionId() == crew.faction || ship.getBoundingBox().inflate(1.0).contains(e.position())
				// (0.7.490) not on a foe her own landing party's fighting hand to hand
				|| ownNear(level, crew.faction, e.position())) {
				continue;
			}
			double d = Raids.horizontal(e.blockPosition(), ship.blockPosition());
			if (d < bestD && d >= GUN_NEAREST * GUN_NEAREST) {
				best = e;
				bestD = d;
			}
		}
		crew.shoreLiving = best != null;
		if (best != null) {
			return best.position().add(0.0, best.getBbHeight() * 0.4, 0.0);
		}
		if (target < 0 || !(Factions.get(level.getServer(), target) instanceof Faction raided)) {
			return null;
		}
		// the settlement itself, or the near edge of it that her guns reach. (0.7.490) Not where her own landing party is
		// plundering: she looks in along the line from the farthest her guns reach back to the shore for dry ground clear of
		// them, so she strips the shore in front of the raid (or the far side of it), never the ground under their feet
		double dx = raided.seat().getX() + 0.5 - from.x, dz = raided.seat().getZ() + 0.5 - from.z;
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (flat < GUN_NEAREST) {
			return null;
		}
		for (double reach = Math.min(flat, SHORE_SIGHT - 6.0); reach >= GUN_NEAREST; reach -= SHORE_STEP) {
			BlockPos column = BlockPos.containing(from.x + dx / flat * reach, from.y, from.z + dz / flat * reach);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(top.below()).isEmpty() || !level.getFluidState(top).isEmpty()) {
				// open water from here in: nothing ashore to hit that's clear of the raid
				return null;
			}
			Vec3 at = Vec3.atBottomCenterOf(top);
			if (!ownNear(level, crew.faction, at)) {
				return at;
			}
		}
		return null;
	}

	/** (0.7.490) Whether one of {@code faction}'s own (her landing party) is within {@link #SHORE_CLEAR} of {@code at}. */
	private static boolean ownNear(ServerLevel level, int faction, Vec3 at) {
		return faction >= 0 && !level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SHORE_CLEAR),
			e -> e.isAlive() && e instanceof Worker w && w.factionId() == faction && e.distanceToSqr(at) < SHORE_CLEAR * SHORE_CLEAR).isEmpty();
	}

	/**
	 * (0.7.490) What her gunner ships in the gun he's loading: against a ship, mostly round shot with heavy shot, chain for her
	 * rigging and grape if she's close; against the shore, shell and heavy shot for ground and works, grape for crews close in.
	 */
	private ShotKind pick(ServerLevel level, Ship ship, Crew crew, @Nullable Ship foe) {
		float roll = level.getRandom().nextFloat();
		if (foe == null && LavaRovers.is(crew)) {
			// (nothing that bursts: their own castle's behind whoever they're firing on)
			return crew.shore != null && crew.shore.distanceTo(ship.position()) < GRAPE_RANGE * GRAPE_PICK && roll < 0.7F ? ShotKind.GRAPE : ShotKind.ROUND;
		}
		if (foe != null) {
			double d = ship.distanceTo(foe);
			if (roll < 0.12F) {
				return ShotKind.CHAIN;
			}
			if (roll < 0.22F && d < GRAPE_RANGE * GRAPE_PICK) {
				return ShotKind.GRAPE;
			}
			if (roll < 0.45F) {
				return ShotKind.HEAVY;
			}
			return crew.side == Crew.Side.PIRATE && roll < 0.55F ? ShotKind.SHELL : ShotKind.ROUND;
		}
		if (crew.shore != null) {
			double d = Math.sqrt(Raids.horizontal(BlockPos.containing(crew.shore), ship.blockPosition()));
			if (crew.shoreLiving && d < GRAPE_RANGE * GRAPE_PICK && roll < 0.7F) {
				return ShotKind.GRAPE;
			}
			return roll < 0.55F ? ShotKind.SHELL : roll < 0.9F ? ShotKind.HEAVY : ShotKind.ROUND;
		}
		return ShotKind.ROUND;
	}

	/**
	 * (Andy, 2026-11-15: "it adds any kingdom underneath's ships to their fleet") Her place in her fleet's line: astern of
	 * its flagship (her realm's overlord's, at the top, or her own realm's) in pairs, port and starboard; null if she's the
	 * flagship herself, or none is in reach.
	 */
	private @Nullable Vec3 station(ServerLevel level, Ship ship) {
		Crew crew = ship.crew;
		Ship admiral = crew == null ? null : Navies.admiral(level, crew.faction);
		if (admiral == null || admiral == ship || ship.distanceTo(admiral) > FLEET_REACH) {
			return null;
		}
		int fleet = Navies.fleetOf(level.getServer(), crew.faction);
		List<Ship> line = new ArrayList<>();
		for (Ship other : Ships.in(level)) {
			Crew them = other.crew;
			if (other != admiral && them != null && them.side == Crew.Side.NAVY && !other.foundering() && other.distanceTo(admiral) <= FLEET_REACH
				&& Navies.fleetOf(level.getServer(), them.faction) == fleet) {
				line.add(other);
			}
		}
		line.sort(java.util.Comparator.comparing(Ship::getUUID));
		int i = line.indexOf(ship);
		if (i < 0) {
			return null;
		}
		float yaw = admiral.getYRot() * Mth.DEG_TO_RAD;
		double back = STATION_ASTERN * (1 + i / 2), out = (i % 2 == 0 ? 1 : -1) * STATION_ABEAM;
		// (her bow is toward -sin, cos of her heading)
		return new Vec3(admiral.getX() + Mth.sin(yaw) * back + Mth.cos(yaw) * out, admiral.getY(),
			admiral.getZ() - Mth.cos(yaw) * back + Mth.sin(yaw) * out);
	}

	/** The foe a ship of her fleet is fighting within {@link #RALLY} of her (null: none). */
	private @Nullable Ship rally(ServerLevel level, Ship ship, Crew crew) {
		int fleet = Navies.fleetOf(level.getServer(), crew.faction);
		for (Ship other : Ships.in(level)) {
			Crew them = other.crew;
			if (other == ship || them == null || them.side != Crew.Side.NAVY || them.target < 0 || other.distanceTo(ship) > RALLY
				|| Navies.fleetOf(level.getServer(), them.faction) != fleet) {
				continue;
			}
			if (level.getEntity(them.target) instanceof Ship foe && !foe.isRemoved() && !foe.foundering() && foe.distanceTo(ship) <= RALLY
				&& this.hostile(level, crew, foe)) {
				return foe;
			}
		}
		return null;
	}

	/** The foe her lookout sights nearest (null: none). */
	private @Nullable Ship lookout(ServerLevel level, Ship ship, Crew crew) {
		double sight = crew.side == Crew.Side.NAVY ? NAVY_SIGHT : crew.side == Crew.Side.MERCHANT || crew.side == Crew.Side.WHALER || crew.side == Crew.Side.FISHER ? MERCHANT_SIGHT : PIRATE_SIGHT;
		Ship best = null;
		double bestD = sight * sight;
		for (Ship other : Ships.in(level)) {
			if (other == ship || other.foundering() || other.hull() == null) {
				continue;
			}
			double d = other.distanceToSqr(ship);
			if (d < bestD && this.hostile(level, crew, other)) {
				best = other;
				bestD = d;
			}
		}
		return best;
	}

	/** Whether {@code other} is a ship {@code crew} fights (or, a merchantman, runs from). */
	private boolean hostile(ServerLevel level, Crew crew, Ship other) {
		Crew them = other.crew;
		switch (crew.side) {
			case PIRATE -> {
				if (them != null) {
					return them.side != Crew.Side.PIRATE;
				}
				// any ship players sail (or stand aboard)
				return other.pilot() != null || !playersAboard(level, other).isEmpty();
			}
			case NAVY -> {
				if (them != null) {
					return them.side == Crew.Side.PIRATE;
				}
				for (ServerPlayer p : playersAboard(level, other)) {
					if (Reputation.get(p, crew.faction) <= Reputation.HOSTILE) {
						return true;
					}
				}
				return false;
			}
			default -> {
				return them != null && them.side == Crew.Side.PIRATE;
			}
		}
	}

	/** The players at her wheel or on her decks. */
	static List<ServerPlayer> playersAboard(ServerLevel level, Ship ship) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (p.getVehicle() == ship || ship.getBoundingBox().inflate(1.0).contains(p.position()) && ship.aboard(ship.toLocal(p.position()), 1.0)) {
				out.add(p);
			}
		}
		return out;
	}

	// ---- her guns ---------------------------------------------------------------------------------------------------

	/** Her gunners load their guns, and fire those that bear on {@code foe} (one at a time down her side, a broadside). */
	private void gunnery(ServerLevel level, Ship ship, Crew crew, @Nullable Ship foe, long now) {
		if (crew.gunners.isEmpty()) {
			return;
		}
		if (!SkyShips.sky(crew)) {
			// (2026-11-19) a sea ship's magazine made up in home waters (ShipMagazine)
			ShipMagazine.resupply(level, ship, crew, foe, now);
		}
		boolean monkey = false;
		Map<UUID, LivingEntity> aboard = new java.util.HashMap<>();
		for (LivingEntity e : ship.crewAboard()) {
			aboard.put(e.getUUID(), e);
			monkey |= Crewmen.role(e) == Pirates.POWDER_MONKEY;
		}
		Vec3 shore = null;
		boolean looked = false;
		for (long gun : ship.guns()) {
			UUID who = crew.gunners.get(gun);
			LivingEntity gunner = who == null ? null : aboard.get(who);
			if (gunner == null) {
				continue;
			}
			if (!ship.gunLoaded(gun)) {
				if (!atGun(ship, crew, gun, gunner)) {
					// (0.7.179) a gun's loaded by her gunner standing at it: he's on his way
					crew.loading.remove(gun);
					continue;
				}
				Long ready = crew.loading.get(gun);
				if (ready == null) {
					crew.loading.put(gun, now + (monkey ? RELOAD_MONKEY : RELOAD) + level.getRandom().nextInt(30));
				} else if (now >= ready) {
					crew.loading.remove(gun);
					ShotKind kind = this.pick(level, ship, crew, foe);
					// (an airship's guns load from her hold, (2026-11-19) a sea ship's from her magazine: powder and
					// shot spent, and none left, none fired)
					kind = SkyShips.sky(crew) ? SkyShips.charge(ship, kind) : ShipMagazine.charge(crew, kind);
					if (kind == null) {
						continue;
					}
					ship.loadGun(gun, kind);
				}
				continue;
			}
			if (foe == null && crew.shore == null || now - crew.lastFired < GUN_GAP) {
				continue;
			}
			// (0.7.490) a ship to fight first, else the shore her cove is raiding
			Vec3 dir = foe != null ? lay(level, ship, gun, foe) : layAt(level, ship, gun, crew.shore, Vec3.ZERO);
			if (dir != null && ship.fireGunAlong(level, gun, dir, gunner)) {
				crew.lastFired = (int)now;
				if (gunner instanceof net.minecraft.world.entity.Mob m) {
					Vec3 look = foe != null ? new Vec3(foe.getX(), foe.getY() + 2.0, foe.getZ()) : crew.shore;
					m.getLookControl().setLookAt(look.x, look.y, look.z);
				}
			}
		}
	}

	/** How the gun at {@code gun} is laid on {@code foe} (her hull, led as she sails), or null if it doesn't bear. */
	static @Nullable Vec3 lay(ServerLevel level, Ship ship, long gun, Ship foe) {
		Hull h = foe.hull();
		if (h == null) {
			return null;
		}
		return layAt(level, ship, gun, new Vec3(foe.getX(), foe.getY() + h.minY + Math.max(1.0, h.draft + 0.6), foe.getZ()), foe.drift());
	}

	/**
	 * (0.7.490) How the gun at {@code gun} is laid on the point {@code aim} (a target moving {@code drift} a tick, led), or null
	 * if it doesn't bear. The shot it holds sets how fast and how far it flies.
	 */
	private static @Nullable Vec3 layAt(ServerLevel level, Ship ship, long gun, Vec3 aim, Vec3 drift) {
		double[] way = ship.gunWay(gun);
		ShotKind kind = ship.gunKind(gun);
		if (way == null || kind == null) {
			return null;
		}
		double speed = SHOT_SPEED * kind.speed, fall = SHOT_FALL * kind.gravity;
		Vec3 muzzle = ship.gunAt(gun);
		double d = Math.sqrt((aim.x - muzzle.x) * (aim.x - muzzle.x) + (aim.z - muzzle.z) * (aim.z - muzzle.z));
		// (0.7.490) grape loaded for a close foe who has since drawn off is fired anyway (it spreads short, at its life),
		// so the gun is cleared for a better load and doesn't sit silent; it's only loaded well inside its range (GRAPE_PICK)
		if (d < GUN_NEAREST || d > GUN_RANGE) {
			return null;
		}
		// led: where she'll be when the ball gets there
		double flight = d / speed;
		aim = aim.add(drift.x * flight, 0.0, drift.z * flight);
		double dx = aim.x - muzzle.x, dz = aim.z - muzzle.z;
		d = Math.sqrt(dx * dx + dz * dz);
		double hx = dx / d, hz = dz / d;
		if (hx * way[0] + hz * way[1] < GUN_ARC) {
			return null;
		}
		// laid for the range: the low arc that carries a ball this far, and up or down to her deck
		double reach = Mth.clamp(fall * d / (speed * speed), -1.0, 1.0);
		double elevation = 0.5 * Math.toDegrees(Math.asin(reach)) + Math.toDegrees(Math.atan2(aim.y - muzzle.y, d));
		RandomSource random = level.getRandom();
		elevation += (random.nextFloat() - 0.5F) * 2.0F * AIM_SPREAD;
		double turn = Math.toRadians((random.nextFloat() - 0.5F) * 2.0F * AIM_SPREAD);
		double c = Math.cos(turn), s = Math.sin(turn);
		double ax = hx * c - hz * s, az = hx * s + hz * c;
		// (an airship's gunners lay their guns well down on what's below her)
		double up = Math.toRadians(Mth.clamp(elevation, ship.flying() ? SkyShips.GUN_LOWEST : LOWEST, HIGHEST));
		return new Vec3(ax * Math.cos(up), Math.sin(up), az * Math.cos(up)).normalize();
	}

	/**
	 * (0.7.490) Whom a pirate ship shells ashore when she has no ship to fight: the nearest of the folk on land within
	 * her guns' range that are at war with her cove (the other camps: orcs, goblins, illagers, barbarians) or defend the
	 * settlement her cove is raiding, with a player near to see it. The point to aim at, or null.
	 */
	private @Nullable Vec3 shoreFoe(ServerLevel level, Ship ship, Crew crew) {
		net.minecraft.server.MinecraftServer server = level.getServer();
		if (!Raids.playerNear(level, ship.blockPosition(), GUN_RANGE + 40.0)) {
			return null;
		}
		int raided = Raids.targetOf(crew.faction);
		Faction mine = Factions.get(server, crew.faction);
		Vec3 muzzle = ship.position();
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, ship.getBoundingBox().inflate(GUN_RANGE), x -> x.isAlive() && x instanceof Worker && !(x.getVehicle() instanceof Ship))) {
			Worker w = (Worker)e;
			Faction theirs = Factions.get(server, w.factionId());
			if (theirs == null || w.factionId() == crew.faction || mine == null || !(w.factionId() == raided || theirs.type() == FactionType.BARBARIAN && Relations.atWar(mine, theirs))) {
				continue;
			}
			double d = e.distanceToSqr(muzzle);
			if (d >= GUN_NEAREST * GUN_NEAREST && d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best == null ? null : best.position().add(0.0, best.getBbHeight() * 0.5, 0.0);
	}

	// ---- (0.7.179) about her deck -----------------------------------------------------------------------------------

	/**
	 * Her crew about her deck ({@link Deck}): her gunners go from gun to gun of theirs, loading each, and a hand takes up
	 * the guns of one who's fallen; in a fight her powder monkeys run between the guns; her hands stroll her deck,
	 * idling a while wherever they stop. Her captain keeps her wheel.
	 */
	private void deckwork(ServerLevel level, Ship ship, Crew crew, @Nullable Ship foe, long now) {
		Deck deck = Deck.of(ship, crew);
		if (deck == null || deck.places.isEmpty()) {
			return;
		}
		List<LivingEntity> aboard = ship.crewAboard();
		if ((now + ship.getId()) % MAN_CHECK == 0) {
			manGuns(ship, crew, deck, aboard);
		}
		// boarders on her deck (up a rope from below, or over the side): her hands go for them
		ServerPlayer boarder = boarder(level, ship, crew);
		// (0.7.246) the downed aboard are got up: a hand runs to each
		Crewmen.care(level, ship, crew, deck, aboard, foe != null);
		if ((foe != null || boarder != null) && (now + ship.getId()) % 10 == 0) {
			// a fight: lines in
			Provisions.lines(ship);
		}
		RandomSource random = level.getRandom();
		// what each is at when nobody's fighting: meals, talk, the watch, sleep, her sails (ShipLife)
		ShipLife.Life life = ShipLife.aboard(level, ship, crew, deck, aboard, foe != null || boarder != null || crew.shore != null, now);
		java.util.Set<UUID> here = new java.util.HashSet<>();
		for (LivingEntity hand : aboard) {
			UUID id = hand.getUUID();
			here.add(id);
			Vec3 seat = hand.getAttached(Ship.SEAT);
			if (seat == null || id.equals(crew.captain) || Downed.isDowned(hand)) {
				continue;
			}
			Crew.Walk walk = crew.walks.computeIfAbsent(id, k -> new Crew.Walk());
			if (!walk.way.isEmpty()) {
				step(ship, hand, seat, walk);
				continue;
			}
			if (Crewmen.caring(hand)) {
				// (0.7.246) kneeling by someone they're getting up
				continue;
			}
			if (life.busy(hand)) {
				continue;
			}
			if (now < walk.rest) {
				continue;
			}
			boolean monkey = Crewmen.role(hand) == Pirates.POWDER_MONKEY;
			List<Long> mine = new ArrayList<>();
			crew.gunners.forEach((gun, who) -> {
				if (who.equals(id) && deck.guns.containsKey(gun)) {
					mine.add(gun);
				}
			});
			Vec3 to;
			int idle;
			if (!mine.isEmpty()) {
				// a gunner: to the nearest gun of his that wants loading, else to the nearest of his, and stands to it
				to = null;
				double best = Double.MAX_VALUE;
				for (long gun : mine) {
					Vec3 at = deck.guns.get(gun);
					double d = at.distanceToSqr(seat) + (ship.gunLoaded(gun) ? 10000.0 : 0.0);
					if (d < best) {
						best = d;
						to = at;
					}
				}
				walk.pace = foe != null ? RUN_PACE : GUNNER_PACE;
				idle = GUNNER_IDLE;
			} else if (monkey && foe != null) {
				// a powder monkey in a fight: powder and shot to the guns
				List<Vec3> guns = new ArrayList<>(deck.guns.values());
				to = guns.isEmpty() ? null : guns.get(random.nextInt(guns.size()));
				walk.pace = RUN_PACE;
				idle = MONKEY_IDLE + random.nextInt(MONKEY_IDLE);
			} else if (boarder != null && !monkey) {
				// a hand with boarders on deck: at them, cutlass out
				to = deck.nearest(ship.toLocal(boarder.position()));
				walk.pace = RUN_PACE;
				idle = GUNNER_IDLE;
				if (hand instanceof net.minecraft.world.entity.Mob m && m.getTarget() == null) {
					m.setTarget(boarder);
				}
			} else if (foe == null && boarder == null && !monkey && Provisions.fish(level, ship, crew, deck, hand, seat, walk, now)) {
				// a hand fishing over her side for her stores (or going to her rail to)
				continue;
			} else {
				// a hand: somewhere a few steps off that nobody else is standing at or making for
				to = this.stroll(crew, deck, aboard, seat, random);
				walk.pace = WALK_PACE;
				idle = (foe != null ? 2 : 1) * (HAND_IDLE + random.nextInt(HAND_IDLE * 3));
			}
			List<Vec3> way = to == null || to.distanceToSqr(seat) < 0.01 ? null : deck.path(seat, to);
			if (way == null || way.isEmpty()) {
				walk.rest = now + idle / 2;
				continue;
			}
			walk.way = new ArrayList<>(way);
			walk.rest = now + (int)(way.size() / walk.pace) + idle;
		}
		crew.walks.keySet().retainAll(here);
	}

	/** The nearest player on her own deck she counts a foe (a pirate's: anyone; a realm's: one it holds hostile), or null. */
	static @Nullable ServerPlayer boarder(ServerLevel level, Ship ship, Crew crew) {
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		for (ServerPlayer p : playersAboard(level, ship)) {
			if (p.isCreative() || p.isSpectator() || !p.isAlive() || p.getVehicle() == ship
				|| crew.side != Crew.Side.PIRATE && Reputation.get(p, crew.faction) > Reputation.HOSTILE) {
				continue;
			}
			double d = p.distanceToSqr(ship);
			if (d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** Where a hand strolls to: a free place on her deck he can walk to, not too far off; null to stay put. */
	private @Nullable Vec3 stroll(Crew crew, Deck deck, List<LivingEntity> aboard, Vec3 seat, RandomSource random) {
		java.util.Set<Vec3> taken = new java.util.HashSet<>();
		for (LivingEntity other : aboard) {
			Vec3 s = other.getAttached(Ship.SEAT);
			if (s != null) {
				taken.add(deck.nearest(s));
			}
			Crew.Walk w = crew.walks.get(other.getUUID());
			if (w != null && !w.way.isEmpty()) {
				taken.add(w.way.get(w.way.size() - 1));
			}
		}
		taken.addAll(deck.guns.values());
		List<Vec3> free = new ArrayList<>();
		for (Vec3 p : deck.reachable(seat)) {
			if (!taken.contains(p) && deck.open(p) && p.distanceToSqr(seat) <= STROLL * STROLL) {
				free.add(p);
			}
		}
		return free.isEmpty() ? null : free.get(random.nextInt(free.size()));
	}

	/** One step of {@code hand}'s walk: their station moved along it, and them turned the way they're going. */
	static void step(Ship ship, LivingEntity hand, Vec3 seat, Crew.Walk walk) {
		Vec3 next = walk.way.get(0);
		Vec3 d = next.subtract(seat);
		double len = d.length();
		Vec3 now;
		if (len <= walk.pace) {
			now = next;
			walk.way.remove(0);
		} else {
			now = seat.add(d.scale(walk.pace / len));
		}
		hand.setAttached(Ship.SEAT, now);
		double flat = d.x * d.x + d.z * d.z;
		if (flat > 1.0E-4) {
			// her frame turned as she lies (as Ship.toWorld)
			float c = Mth.cos(ship.getYRot() * Mth.DEG_TO_RAD), s = Mth.sin(ship.getYRot() * Mth.DEG_TO_RAD);
			double wx = d.x * c - d.z * s, wz = d.x * s + d.z * c;
			float yaw = (float)(Mth.atan2(wz, wx) * Mth.RAD_TO_DEG) - 90.0F;
			hand.setYRot(yaw);
			hand.setYBodyRot(yaw);
			hand.setYHeadRot(yaw);
		}
	}

	/** Whether the gunner at {@code gun} is standing to it (or it has no place to stand: then he serves it from anywhere). */
	private static boolean atGun(Ship ship, Crew crew, long gun, LivingEntity gunner) {
		Deck deck = Deck.of(ship, crew);
		Vec3 at = deck == null ? null : deck.guns.get(gun);
		Vec3 seat = gunner.getAttached(Ship.SEAT);
		return at == null || seat == null || at.distanceToSqr(seat) <= AT_GUN * AT_GUN;
	}

	/** Every gun with no gunner left aboard goes to a hand (the nearest), else to the gunner with fewest guns. */
	private static void manGuns(Ship ship, Crew crew, Deck deck, List<LivingEntity> aboard) {
		Map<UUID, LivingEntity> byId = new java.util.HashMap<>();
		for (LivingEntity e : aboard) {
			byId.put(e.getUUID(), e);
		}
		for (long gun : ship.guns()) {
			UUID who = crew.gunners.get(gun);
			if (who != null && byId.containsKey(who) && !Downed.isDowned(byId.get(who))) {
				continue;
			}
			Vec3 at = deck.guns.get(gun);
			LivingEntity best = null;
			double bestD = Double.MAX_VALUE;
			for (LivingEntity e : aboard) {
				if (e.getUUID().equals(crew.captain) || crew.gunners.containsValue(e.getUUID()) || Downed.isDowned(e)
					|| Crewmen.role(e) == Pirates.POWDER_MONKEY) {
					continue;
				}
				Vec3 s = e.getAttached(Ship.SEAT);
				double d = at == null || s == null ? 0.0 : at.distanceToSqr(s);
				if (d < bestD && at != null && s != null && deck.path(s, at) == null) {
					// (no way from where they are to it: only if nobody else can)
					d += NO_WAY;
				}
				if (d < bestD) {
					best = e;
					bestD = d;
				}
			}
			if (best == null) {
				// no hand left: the gunner with fewest guns takes it too
				Map<UUID, Integer> load = new java.util.HashMap<>();
				for (UUID g : crew.gunners.values()) {
					if (byId.containsKey(g) && !Downed.isDowned(byId.get(g))) {
						load.merge(g, 1, Integer::sum);
					}
				}
				best = load.entrySet().stream().min(Map.Entry.comparingByValue()).map(e -> byId.get(e.getKey())).orElse(null);
			}
			if (best != null) {
				crew.gunners.put(gun, best.getUUID());
				crew.walks.remove(best.getUUID());
			}
		}
	}

	// ---- going down -------------------------------------------------------------------------------------------------

	@Override
	public void foundering(ServerLevel level, Ship ship, Crew crew, @Nullable Entity by) {
		ServerPlayer player = by instanceof ServerPlayer p ? p : by instanceof net.minecraft.world.entity.projectile.Projectile proj
			&& proj.getOwner() instanceof ServerPlayer p2 ? p2 : null;
		if (player == null) {
			// (holed by a gun a player fired from her own ship: the shot's gunner is the player)
			player = by instanceof Player p ? (ServerPlayer)p : null;
		}
		DamageSource source = player != null ? level.damageSources().playerAttack(player) : level.damageSources().drown();
		if (SolmereShips.is(crew)) {
			// (nobody's news: her crew fly clear of her)
			SolmereShips.lost(level, ship);
			return;
		}
		if (SolmereRaidShip.is(crew)) {
			SolmereConquests.shipLost(level, ship);
			return;
		}
		if (LavaRovers.is(crew)) {
			// (nobody's news: her crew go into the lava with her)
			for (LivingEntity hand : ship.crewAboard()) {
				hand.setInvulnerableTime(0);
				hand.hurtServer(level, source, Float.MAX_VALUE);
			}
			return;
		}
		// (Andy, 2026-11-15) a navy's prisoners, a pirate's captives, pulled out before the rest go down with her
		SeaPrisoners.taken(level, ship, crew, by);
		for (LivingEntity hand : ship.crewAboard()) {
			hand.setInvulnerableTime(0);
			hand.hurtServer(level, source, Float.MAX_VALUE);
		}
		if (crew.side != Crew.Side.PIRATE) {
			// ((0.7.490) a sea rover that sank her takes her cargo home)
			PirateCoves.captured(level, ship, crew, by);
		}
		KingdomEvents.announce(level.getServer(), Component.translatable("message.jaymoskingdoms.ship.sunk." + crew.side.id(), crew.name,
			player == null ? Component.translatable("message.jaymoskingdoms.someone") : player.getDisplayName()).withStyle(ChatFormatting.GOLD));
		switch (crew.side) {
			case PIRATE -> {
				// (0.7.437) a far ground's sea rover isn't her camp's own ship
				if (SkyFleets.is(crew)) {
					// (an illager fleet's balloon: nobody builds her again)
				} else if (SkyShips.PIRATE.equals(crew.flag)) {
					SkyPirates.shipLost(level, crew, ship);
				} else if (FarGrounds.rover(level, ship)) {
					FarGrounds.roverLost(level, ship);
				} else {
					PirateCoves.shipLost(level, crew, ship, player);
				}
			}
			case NAVY, MERCHANT -> {
				if (SkyFleets.is(crew)) {
					// (a steam fleet's ship: the fleet flies on short of her)
				} else if (SkyShips.PATROL.equals(crew.flag)) {
					AirPatrols.lost(level, crew, ship, player);
				} else {
					Navies.shipLost(level, ship, crew, player);
				}
			}
			case WHALER -> Whalers.lost(level, crew);
			case FISHER -> Fishers.lost(level, ship, crew, player);
		}
		ShipRounds.forget(ship);
	}

	// ---- her hold ---------------------------------------------------------------------------------------------------

	@Override
	public @Nullable Container hold(ServerLevel level, Ship ship, Crew crew, ServerPlayer player) {
		if (crew.captained(ship)) {
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.crew.hold_guarded"));
			return null;
		}
		for (LivingEntity hand : ship.crewAboard()) {
			if (crew.gunners.containsValue(hand.getUUID()) || crew.side != Crew.Side.PIRATE) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.crew.hold_guarded"));
				return null;
			}
		}
		List<ItemStack> share = crew.plunder.get(player.getUUID());
		if (share == null) {
			share = new ArrayList<>(java.util.Collections.nCopies(SHARE, ItemStack.EMPTY));
			stock(level, crew, share, level.getRandom());
			crew.plunder.put(player.getUUID(), share);
			if (crew.side != Crew.Side.PIRATE) {
				// a realm's ship plundered: it hears of it
				Faction f = Factions.get(level.getServer(), crew.faction);
				if (f != null) {
					Reputation.change(player, f, REP_PLUNDER);
				}
			}
		}
		return new Share(share);
	}

	/** What a share of her hold holds, by who she is. */
	static void stock(ServerLevel level, Crew crew, List<ItemStack> share, RandomSource random) {
		// (0.7.498) the coin hauls below are silver coins (they were emeralds), 1 for 1
		List<ItemStack> loot = new ArrayList<>();
		switch (crew.side) {
			case PIRATE -> {
				if (LavaRovers.is(crew)) {
					LavaRovers.stock(loot, random);
					break;
				}
				loot.addAll(Money.stacks(Money.worth(4 + random.nextInt(9))));
				loot.add(new ItemStack(Items.GOLD_INGOT, 2 + random.nextInt(5)));
				loot.add(new ItemStack(Items.GOLD_NUGGET, 8 + random.nextInt(17)));
				loot.add(new ItemStack(Items.GUNPOWDER, 4 + random.nextInt(7)));
				loot.add(new ItemStack(Sailing.ROUND_SHOT, 4 + random.nextInt(5)));
				loot.add(new ItemStack(Items.IRON_INGOT, 2 + random.nextInt(5)));
				loot.add(new ItemStack(Items.COOKED_COD, 3 + random.nextInt(6)));
				loot.add(new ItemStack(Items.HONEY_BOTTLE, 1 + random.nextInt(3)));
				if (random.nextFloat() < 0.35F) {
					loot.add(new ItemStack(Items.AMETHYST_SHARD, 2 + random.nextInt(4)));
				}
				if (random.nextFloat() < 0.25F) {
					loot.add(TreasureWrecks.chart(level, crew.home, random));
				}
				if (random.nextFloat() < 0.2F) {
					loot.add(new ItemStack(Items.SPYGLASS));
				}
				if (random.nextFloat() < 0.15F) {
					loot.add(new ItemStack(Items.HEART_OF_THE_SEA));
				}
			}
			case NAVY -> {
				loot.add(new ItemStack(Items.GUNPOWDER, 6 + random.nextInt(8)));
				loot.add(new ItemStack(Sailing.ROUND_SHOT, 6 + random.nextInt(8)));
				loot.add(new ItemStack(Items.IRON_INGOT, 3 + random.nextInt(6)));
				loot.add(new ItemStack(Items.ARROW, 16 + random.nextInt(17)));
				loot.add(new ItemStack(Items.BREAD, 6 + random.nextInt(8)));
				loot.addAll(Money.stacks(Money.worth(2 + random.nextInt(5))));
			}
			case WHALER -> {
				loot.add(new ItemStack(com.jaymoskingdoms.whaling.Whaling.WHALE_OIL, 4 + random.nextInt(9)));
				loot.add(new ItemStack(com.jaymoskingdoms.whaling.Whaling.WHALE_BLUBBER, 8 + random.nextInt(17)));
				loot.add(new ItemStack(com.jaymoskingdoms.whaling.Whaling.WHALE_BONE, 2 + random.nextInt(5)));
				loot.add(new ItemStack(com.jaymoskingdoms.whaling.Whaling.HARPOON_ITEM, 2 + random.nextInt(4)));
				loot.addAll(Money.stacks(Money.worth(2 + random.nextInt(5))));
			}
			case FISHER -> {
				loot.add(new ItemStack(Items.COD, 8 + random.nextInt(17)));
				loot.add(new ItemStack(Items.SALMON, 4 + random.nextInt(9)));
				loot.add(new ItemStack(Items.STRING, 4 + random.nextInt(9)));
				loot.add(new ItemStack(Items.KELP, 4 + random.nextInt(9)));
				loot.addAll(Money.stacks(Money.worth(1 + random.nextInt(3))));
			}
			case MERCHANT -> {
				Item[] goods = {Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Items.WHEAT, Items.SUGAR, Items.COCOA_BEANS, Items.LEATHER, Items.PAPER, Items.GLASS_BOTTLE, Items.HONEYCOMB};
				for (int i = 0; i < 4; i++) {
					loot.add(new ItemStack(goods[random.nextInt(goods.length)], 8 + random.nextInt(25)));
				}
				loot.addAll(Money.stacks(Money.worth(6 + random.nextInt(11))));
				loot.add(new ItemStack(Items.IRON_INGOT, 2 + random.nextInt(5)));
			}
		}
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < share.size(); i++) {
			slots.add(i);
		}
		java.util.Collections.shuffle(slots, new java.util.Random(random.nextLong()));
		for (int i = 0; i < loot.size() && i < slots.size(); i++) {
			share.set(slots.get(i), loot.get(i));
		}
	}

	/** A player's share of a hold: the list kept in her {@link Crew}, as a chest. */
	private record Share(List<ItemStack> items) implements Container {
		@Override
		public int getContainerSize() {
			return this.items.size();
		}

		@Override
		public boolean isEmpty() {
			return this.items.stream().allMatch(ItemStack::isEmpty);
		}

		@Override
		public ItemStack getItem(int slot) {
			return this.items.get(slot);
		}

		@Override
		public ItemStack removeItem(int slot, int count) {
			ItemStack stack = this.items.get(slot);
			if (stack.isEmpty() || count <= 0) {
				return ItemStack.EMPTY;
			}
			ItemStack taken = stack.split(count);
			if (stack.isEmpty()) {
				this.items.set(slot, ItemStack.EMPTY);
			}
			return taken;
		}

		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			ItemStack stack = this.items.get(slot);
			this.items.set(slot, ItemStack.EMPTY);
			return stack;
		}

		@Override
		public void setItem(int slot, ItemStack stack) {
			this.items.set(slot, stack);
		}

		@Override
		public void setChanged() {
		}

		@Override
		public boolean stillValid(Player player) {
			return true;
		}

		@Override
		public void clearContent() {
			java.util.Collections.fill(this.items, ItemStack.EMPTY);
		}
	}

	// ---- her crew ---------------------------------------------------------------------------------------------------

	/**
	 * One of a ship's crew, aboard at their station (from {@link Folk#customServerAiStep}): with no foe of their own, they
	 * take the nearest hostile soul aboard the ship their captain is fighting, for their pistols and muskets.
	 */
	static void crewTick(ServerLevel level, Folk folk) {
		if ((folk.tickCount + folk.getId()) % 20 != 0 || folk.getTarget() != null && folk.getTarget().isAlive() || !folk.combatant()) {
			return;
		}
		if (!(folk.getVehicle() instanceof Ship ship) || ship.crew == null) {
			return;
		}
		// boarders on her own deck before anyone across the water
		ServerPlayer boarder = boarder(level, ship, ship.crew);
		if (boarder != null) {
			folk.setTarget(boarder);
			return;
		}
		if (ship.crew.target < 0 || !(level.getEntity(ship.crew.target) instanceof Ship foe)) {
			return;
		}
		LivingEntity best = null;
		double bestD = Pirates.PISTOL_FURTHEST * Pirates.PISTOL_FURTHEST;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(2.0), e -> e.isAlive() && !e.isSpectator())) {
			boolean hostile = e instanceof ServerPlayer p ? !p.isCreative() && (ship.crew.side == Crew.Side.PIRATE || Reputation.get(p, ship.crew.faction) <= Reputation.HOSTILE)
				: enemyCrew(level, folk.factionId(), Pirates.isPirate(folk), e);
			double d = e.distanceToSqr(folk);
			if (hostile && d < bestD) {
				best = e;
				bestD = d;
			}
		}
		if (best != null) {
			folk.setTarget(best);
		}
	}

	/**
	 * (0.7.242) Whether {@code e} is a foe to a crewman of faction {@code faction} (a pirate or not):
	 * one of the other side's folk or villagers (a pirate to a kingdom's man, a kingdom's man to a pirate), not an ally.
	 */
	static boolean enemyCrew(ServerLevel level, int faction, boolean pirate, LivingEntity e) {
		if (!(e instanceof Worker w) || w.role() < 0 || w.factionId() < 0 || w.factionId() == faction) {
			return false;
		}
		if (Relations.between(level.getServer(), faction, w.factionId()) == Relation.ALLIED) {
			return false;
		}
		return Pirates.isPirate(w.role()) != pirate;
	}

	/** {@code entity} is one of a ship's crew (not counted on any roster). */
	static boolean isCrew(Entity entity) {
		return entity.hasAttached(Ship.SEAT);
	}
}
