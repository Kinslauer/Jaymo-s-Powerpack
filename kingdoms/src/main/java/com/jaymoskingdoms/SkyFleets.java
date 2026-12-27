package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Cloud Sea's fleets (Andy, 2026-12-07: "the steampunk and illager skyships should all spawn in the cloud sea ... they
 * should also move, no? it seems to be an airship village. these should certainly house the steampunk MCA and fly as a fleet
 * either in a patrol or all across the world"). Integrated Villages' airship village and the illagers' balloon no longer
 * stand still over the Overworld (their worldgen is off); their ships are put out over the Cloud Sea's overcast instead,
 * out of sight of the player they rise near, and fly.
 * <ul>
 * <li><b>A steam fleet</b> ({@link #STEAM}): an airship village. One or two of its great ships (cargo, cleric,
 * mason) stay moored where it rises as its land and hub ({@link #HUB_SHIPS}), MCA villagers living aboard; two or three
 * of its smaller ships (farmhouse, fletcher, leatherworker, cartographer, library, a wheel set on each one's open deck) fly round
 * it on patrol, its folk aboard and her captain at the wheel. It belongs to the nearest steam town ({@link SteamTowns}) and
 * rises only once one stands and its player has opened the steam towns' tier.</li>
 * <li><b>An illager fleet</b> ({@link #ILLAGER}): two or three of the illagers' balloons, crewed by pillagers under a
 * vindicator. They raid whoever they see below, letting TNT fall from under the car and throwing dynamite over its side.</li>
 * <li><b>As a fleet</b>: the first ship leads, the rest keep station in a wedge behind her. A steam fleet patrols round
 * its hub; an illager fleet either patrols (rounds a point of the Cloud Sea far out) or voyages (makes for a point a long way off and, there, for another), so it crosses
 * the world. It flies wherever a player is to load the sky round it, and waits where it is when nobody is.</li>
 * <li><b>Borne up</b>: the village's ships are whole houses under their bags, too heavy for their cloth by our figures
 * ({@code Hull#airworthy}); the fleets' ships fly regardless ({@link Crew#LIFTED}). Kill her captain and she drifts down
 * as any airship does; shoot a third of the bag away and she crashes ({@link VillageShips}).</li>
 * </ul>
 */
final class SkyFleets {
	// ---- tuning ----
	/** {@link Crew#flag}: a steam town's fleet, an illager fleet. */
	static final String STEAM = "steam_fleet", ILLAGER = "illager_fleet";
	/** How often (ticks) a fleet may rise near a player, and the chance each time. */
	static final int RISE_TICKS = 20 * 60 * 2;
	static final float RISE_CHANCE = 0.3F;
	/** How far from the player it rises (at least, plus up to), and no player this near its ships. */
	static final int SITE_MIN = 144, SITE_SPREAD = 64;
	static final double HIDE = 96.0;
	/** No new fleet with any fleet's ship this near (blocks). */
	static final double FLEET_SPACING = 640.0;
	/** Its keel this high over the steam towns' deck height, plus up to this. */
	static final int OVER_DECK = 6, HEIGHT_SPREAD = 10;
	/** The ships between each in the wedge (blocks across, and back). */
	static final double STATION_ACROSS = 52.0, STATION_BACK = 56.0;
	/** A patrol rounds its mark this wide; a voyage's mark lies this far off (at least, plus up to), reached this near. */
	static final double PATROL_ROUND = 220.0, ARRIVED = 64.0;
	static final int VOYAGE_MIN = 1500, VOYAGE_SPREAD = 1500;
	/** Her cloth cruising, catching up to her station, and once on it. */
	static final double CRUISE = 0.45, CATCH_UP = 0.8, ON_STATION = 0.4;
	/** Who lives aboard each steam ship besides her captain, and the illagers aboard each balloon besides theirs. */
	static final int STEAM_FOLK = 4, ILLAGER_HANDS = 3;
	/** The hub's moored ships (at least, plus up to), the gap between them (blocks), and who lives aboard each. */
	static final int HUB_LEAST = 1, HUB_MORE = 1, HUB_GAP = 14, HUB_FOLK = 4;
	/** Its flying ships are put out this far from the hub's middle, and round it at {@link #PATROL_ROUND}. */
	static final int HUB_LAUNCH = 120;

	/** The airship village's ships that fly (Andy's picks; the library too). */
	static final List<VillageShips.Plan> STEAM_SHIPS = List.of(VillageShips.FARMHOUSE, VillageShips.FLETCHER, VillageShips.LEATHERWORKER,
		VillageShips.CARTOGRAPHER, VillageShips.LIBRARY);
	/**
	 * The airship village's great ships, moored where the village rises as its land and hub (Andy, 2026-12-07: "i think
	 * it's better some ships dont move, they can serve moreso as the village's land and hub"): which ones is his pick too.
	 */
	static final List<Identifier> HUB_SHIPS = List.of(VillageShips.iv("cargo"), VillageShips.iv("cleric"), VillageShips.iv("mason"));

	/** An illager fleet marks who it sees this far off (across), within this much of its own height, with a player this near them. */
	static final double RAID_SPOT = 96.0, RAID_BELOW = 72.0, RAID_SEEN = 80.0;
	/** It keeps at a mark this long, then leaves it be this long; one balloon at a time makes her run, each this long (ticks). */
	static final long RAID_TICKS = 20 * 60, RAID_SPARE = 20 * 600, RUN_TURN = 20 * 15;
	/** Her run: this high over the mark (over the top of a ship's bag, less), her cloth; the rest ring it this wide, this much higher. */
	static final double RUN_UP = 14.0, OVER_SHIP = 5.0, RUN_CLOTH = 0.7, RAID_RING = 34.0, RING_UP = 12.0;
	/** A block of TNT falls when it would land this near the mark, at most one every so often; a stick is thrown this often, this far (across). */
	static final double TNT_REACH = 4.5, THROW_REACH = 18.0;
	static final long TNT_GAP = 30L, THROW_GAP = 45L;
	/** What each balloon carries; made up again, a while on, with no player this near to see. */
	static final int TNT_ABOARD = 8, STICKS_ABOARD = 16, STOCK_TICKS = 1200;
	static final double STOCK_HIDE = 160.0;

	/** Every steam fleet's moored hub (its middle), kept on the Overworld: no fleet rises near one. */
	static final AttachmentType<List<BlockPos>> HUBS = AttachmentRegistry.create(JaymosKingdoms.id("sky_fleet_hubs"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()));
	/** A follower's leader (the fleet's first ship), kept on the follower. */
	static final AttachmentType<UUID> LEAD = AttachmentRegistry.create(JaymosKingdoms.id("sky_fleet_lead"),
		builder -> builder.persistent(UUIDUtil.CODEC));
	/** A follower's place in the wedge (1, 2, 3...). */
	static final AttachmentType<Integer> STATION = AttachmentRegistry.create(JaymosKingdoms.id("sky_fleet_station"),
		builder -> builder.persistent(com.mojang.serialization.Codec.INT));

	/** Not saved: what an illager fleet is raiding (its leader → it), and when each balloon next drops and throws. */
	private static final class Raid {
		int mark = -1;
		long since, nextTnt, nextThrow;
		final Map<Integer, Long> spared = new HashMap<>();
	}

	private static final Map<UUID, Raid> RAIDS = new HashMap<>();

	private SkyFleets() {
	}

	static void register() {
		Crew.LIFTED.add(STEAM);
		Crew.LIFTED.add(ILLAGER);
		JaymosKingdoms.LOGGER.debug("sky fleet attachments: {} {} {}", LEAD, STATION, HUBS);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Ship) {
				RAIDS.remove(entity.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RAIDS.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (Stacked.joined(server, Stacked.CLOUD_SEA) && level.getGameTime() % RISE_TICKS == 41 && level.getRandom().nextFloat() < RISE_CHANCE) {
				tryRise(level);
			}
		});
	}

	/** Whether {@code crew} flies in one of the Cloud Sea's fleets. */
	static boolean is(Crew crew) {
		return STEAM.equals(crew.flag) || ILLAGER.equals(crew.flag);
	}

	// ---- rising --------------------------------------------------------------------------------------------------------

	private static void tryRise(ServerLevel level) {
		MinecraftServer server = level.getServer();
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && !p.isCreative()
			&& WorldTiers.open(p, SteamTowns.TIER)).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer player = players.get(random.nextInt(players.size()));
		double a = random.nextDouble() * Math.PI * 2.0;
		int r = SITE_MIN + random.nextInt(SITE_SPREAD);
		int y = SteamTowns.deckHeight(server) + OVER_DECK + random.nextInt(HEIGHT_SPREAD);
		BlockPos at = new BlockPos(player.getBlockX() + (int)Math.round(Math.cos(a) * r), y, player.getBlockZ() + (int)Math.round(Math.sin(a) * r));
		if (Stacked.band(server, y) != Stacked.CLOUD || y + 70 > Stacked.maxY(server, Stacked.CLOUD_SEA)) {
			return;
		}
		for (Ship s : Ships.in(level)) {
			if (s.crew != null && is(s.crew) && s.position().distanceToSqr(Vec3.atCenterOf(at)) < FLEET_SPACING * FLEET_SPACING) {
				return;
			}
		}
		for (BlockPos hub : level.getAttachedOrElse(HUBS, List.<BlockPos>of())) {
			if (Raids.horizontal(hub, at) < FLEET_SPACING * FLEET_SPACING) {
				return;
			}
		}
		// heading off across the way the player looks out over, more or less
		Direction bow = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		SteamTowns.Town home = nearestTown(level, at);
		Faction town = home == null ? null : Factions.get(server, home.id());
		if (town != null && random.nextFloat() < 0.6F) {
			steamFleet(level, at, bow, town, random);
		} else {
			illagerFleet(level, at, bow, random);
		}
	}

	private static SteamTowns.@Nullable Town nearestTown(ServerLevel level, BlockPos at) {
		SteamTowns.Town best = null;
		double bestD = Double.MAX_VALUE;
		for (SteamTowns.Town t : SteamTowns.all(level)) {
			Faction f = Factions.get(level.getServer(), t.id());
			double d = f == null ? Double.MAX_VALUE : Raids.horizontal(f.seat(), at);
			if (d < bestD) {
				bestD = d;
				best = t;
			}
		}
		return best;
	}

	/** A course for a new fleet: half patrol round a mark ahead, half voyage to one far off. */
	private static void course(Crew crew, BlockPos at, Direction bow, RandomSource random) {
		boolean voyage = random.nextBoolean();
		double far = voyage ? VOYAGE_MIN + random.nextInt(VOYAGE_SPREAD) : PATROL_ROUND * 1.2;
		crew.mode = voyage ? "voyage" : "patrol";
		crew.home = at.relative(bow, (int)far);
	}

	/** Where the {@code n}th ship of a fleet laid toward {@code bow} from {@code lead} is put out: back in a wedge. */
	private static BlockPos wedge(BlockPos lead, Direction bow, int n) {
		if (n == 0) {
			return lead;
		}
		int row = (n + 1) / 2, side = n % 2 == 1 ? -1 : 1;
		Direction across = bow.getClockWise();
		return lead.relative(bow.getOpposite(), (int)(STATION_BACK * row)).relative(across, (int)(STATION_ACROSS * row * side));
	}

	/**
	 * A steam fleet: its great ships moored side by side at {@code at} as the village's land and hub, folk living aboard,
	 * and its flying ships put out beside it to patrol round it.
	 */
	private static void steamFleet(ServerLevel level, BlockPos at, Direction bow, Faction town, RandomSource random) {
		Direction across = bow.getClockWise();
		List<Identifier> hubs = new ArrayList<>(HUB_SHIPS);
		java.util.Collections.shuffle(hubs, new java.util.Random(random.nextLong()));
		int moored = 0, reach = 0, firstHalf = 0;
		for (int i = 0; i < HUB_LEAST + random.nextInt(HUB_MORE + 1) && i < hubs.size(); i++) {
			Vec3i size = VillageShips.size(level, hubs.get(i), bow);
			if (size == null) {
				continue;
			}
			int half = (bow.getAxis() == Direction.Axis.Z ? size.getX() : size.getZ()) / 2;
			BlockPos keel = moored == 0 ? at : at.relative(across, reach + HUB_GAP + half);
			VillageShips.Laid laid = VillageShips.lay(level, hubs.get(i), keel, bow, HIDE);
			if (laid == null) {
				if (moored == 0) {
					return;
				}
				continue;
			}
			if (moored == 0) {
				firstHalf = half;
			}
			reach = moored == 0 ? half : reach + HUB_GAP + 2 * half;
			moored++;
			List<BlockPos> decks = decks(level, laid.box());
			for (int k = 0; k < HUB_FOLK && !decks.isEmpty(); k++) {
				BlockPos spot = decks.get(random.nextInt(decks.size()));
				net.minecraft.world.entity.Entity folk = EntityTypes.VILLAGER.spawn(level, spot, EntitySpawnReason.STRUCTURE);
				if (folk instanceof Mob mob) {
					mob.setPersistenceRequired();
				}
			}
		}
		BlockPos hub = at.relative(across, (reach - firstHalf) / 2);
		List<BlockPos> all = new ArrayList<>(level.getAttachedOrElse(HUBS, List.<BlockPos>of()));
		all.add(hub);
		level.setAttached(HUBS, List.copyOf(all));
		List<VillageShips.Plan> ships = new ArrayList<>(STEAM_SHIPS);
		java.util.Collections.shuffle(ships, new java.util.Random(random.nextLong()));
		int n = 2 + random.nextInt(2);
		Ship lead = null;
		int placed = 0;
		BlockPos start = hub.relative(bow, HUB_LAUNCH);
		for (int i = 0; i < n && i < ships.size(); i++) {
			Crew crew = new Crew(Crew.Side.MERCHANT, town.id(), Pirates.navyShip(random), town.seat());
			crew.flag = STEAM;
			// (round the hub, always: it's their home)
			crew.mode = "patrol";
			crew.home = hub;
			Ship ship = VillageShips.launch(level, ships.get(i), wedge(start, across, i), across, null, false, crew, HIDE);
			if (ship == null) {
				continue;
			}
			Corsairs.man(level, ship, crew, town, new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.WORKER, Folk.WORKER, STEAM_FOLK, 0));
			lead = follow(ship, lead, placed++);
		}
		JaymosKingdoms.LOGGER.info("A steam fleet from {} rose over the Cloud Sea at {}: {} ships moored as its hub, {} flying", town.name(), hub,
			moored, placed);
	}

	private static void illagerFleet(ServerLevel level, BlockPos at, Direction bow, RandomSource random) {
		int n = 2 + random.nextInt(2);
		Ship lead = null;
		int placed = 0;
		BlockPos mark = null;
		String mode = null;
		for (int i = 0; i < n; i++) {
			Crew crew = new Crew(Crew.Side.PIRATE, -1, Pirates.navyShip(random), at);
			crew.flag = ILLAGER;
			if (mark == null) {
				course(crew, at, bow, random);
				mark = crew.home;
				mode = crew.mode;
			} else {
				crew.home = mark;
				crew.mode = mode;
			}
			Ship ship = balloon(level, wedge(at, bow, i), bow, crew);
			if (ship == null) {
				continue;
			}
			lead = follow(ship, lead, placed++);
		}
		if (placed > 0) {
			JaymosKingdoms.LOGGER.info("An illager fleet of {} balloons rose over the Cloud Sea at {}", placed, at);
		}
	}

	/** One of the illagers' balloons put out at {@code keel}, her company aboard and her hold stocked. */
	private static @Nullable Ship balloon(ServerLevel level, BlockPos keel, Direction bow, Crew crew) {
		Ship ship = VillageShips.launch(level, VillageShips.BALLOON, keel, bow, null, true, crew, HIDE);
		if (ship != null) {
			manIllagers(level, ship, crew);
			stock(ship);
		}
		return ship;
	}

	/** As above on patrol round {@code home}, the {@code n}th of {@code lead}'s fleet (null: she leads one). */
	static @Nullable Ship balloon(ServerLevel level, BlockPos keel, Direction bow, BlockPos home, @Nullable Ship lead, int n) {
		Crew crew = new Crew(Crew.Side.PIRATE, -1, Pirates.navyShip(level.getRandom()), home);
		crew.flag = ILLAGER;
		Ship ship = VillageShips.launch(level, VillageShips.BALLOON, keel, bow, null, true, crew, 0.0);
		if (ship != null) {
			manIllagers(level, ship, crew);
			stock(ship);
			follow(ship, lead, n);
		}
		return ship;
	}

	/** {@code ship} the fleet's {@code n}th: the first leads, the rest follow her. The fleet's leader. */
	private static Ship follow(Ship ship, @Nullable Ship lead, int n) {
		if (lead == null) {
			return ship;
		}
		ship.setAttached(LEAD, lead.getUUID());
		ship.setAttached(STATION, n);
		return lead;
	}

	/** Every standable place aboard what lies in {@code box} (open air, room overhead, a solid floor that isn't her bag). */
	private static List<BlockPos> decks(ServerLevel level, BoundingBox box) {
		List<BlockPos> out = new ArrayList<>();
		for (int y = box.minY() + 1; y <= box.maxY() - 1; y++) {
			for (int x = box.minX(); x <= box.maxX(); x++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					BlockPos p = new BlockPos(x, y, z);
					BlockState floor = level.getBlockState(p.below());
					if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && floor.isFaceSturdy(level, p.below(), Direction.UP)
						&& !floor.is(net.minecraft.tags.BlockTags.WOOL)) {
						out.add(p);
					}
				}
			}
		}
		return out;
	}

	/** A balloon's illagers: a vindicator at her wheel, pillagers about her deck. */
	private static void manIllagers(ServerLevel level, Ship ship, Crew crew) {
		Fleet.Stations stations = Fleet.stations(ship);
		if (stations.helm() != null) {
			Mob captain = illager(level, ship, EntityTypes.VINDICATOR, stations.helm());
			if (captain != null) {
				crew.captain = captain.getUUID();
			}
		}
		List<Vec3> deck = new ArrayList<>(stations.deck());
		java.util.Collections.shuffle(deck, new java.util.Random(level.getRandom().nextLong()));
		for (int i = 0; i < ILLAGER_HANDS && i < deck.size(); i++) {
			illager(level, ship, EntityTypes.PILLAGER, deck.get(i));
		}
	}

	private static @Nullable Mob illager(ServerLevel level, Ship ship, EntityType<? extends Mob> type, Vec3 seat) {
		Mob mob = type.create(level, EntitySpawnReason.EVENT);
		if (mob == null) {
			return null;
		}
		Vec3 at = ship.toWorld(seat.x, seat.y, seat.z);
		mob.snapTo(at.x, at.y, at.z, ship.getYRot(), 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.EVENT, null);
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		if (!ship.takeAboard(mob, seat)) {
			mob.discard();
			return null;
		}
		// some of the Cloud Sea's raiders wear brass parts
		ChromedFolk.raider(mob);
		return mob;
	}

	// ---- flying ----------------------------------------------------------------------------------------------------------

	/** Her helm this tick, from {@link Corsairs#helm} for a fleet's ship in the air with her captain aboard. */
	static Input helm(ServerLevel level, Ship ship, Crew crew) {
		crew.shore = null;
		Ship lead = lead(level, ship);
		if (ILLAGER.equals(crew.flag)) {
			Input raiding = raid(level, ship, lead == null ? ship : lead, crew);
			if (raiding != null) {
				return raiding;
			}
		}
		if (lead != null && lead.crew != null) {
			// on her station in the wedge behind the leader, as high as she flies
			int n = ship.getAttachedOrElse(STATION, 1);
			int row = (n + 1) / 2, side = n % 2 == 1 ? -1 : 1;
			float yaw = lead.getYRot() * Mth.DEG_TO_RAD;
			// (a ship's forward is +z turned by her yaw)
			double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
			double back = STATION_BACK * row, across = STATION_ACROSS * row * side;
			double sx = lead.getX() - fx * back + rx * across, sz = lead.getZ() - fz * back + rz * across;
			double d = Math.sqrt((sx - ship.getX()) * (sx - ship.getX()) + (sz - ship.getZ()) * (sz - ship.getZ()));
			float heading = d < 10.0 ? lead.getYRot() : Fleet.bearing(ship, sx, sz);
			double cloth = d > 24.0 ? CATCH_UP : d < 10.0 ? ON_STATION : CRUISE;
			// (one ahead of her station eases off and lets it come to her)
			double ahead = (ship.getX() - sx) * fx + (ship.getZ() - sz) * fz;
			if (ahead > 12.0) {
				cloth = 0.1;
			}
			return SkyShips.fly(level, ship, heading, cloth, lead.aloft());
		}
		Vec3 mark = Vec3.atCenterOf(crew.home);
		double height = SteamTowns.deckHeight(level.getServer()) + OVER_DECK;
		if ("voyage".equals(crew.mode)) {
			if (SkyShips.flat(ship, mark) < ARRIVED) {
				// there: on to the next, a long way off
				RandomSource random = level.getRandom();
				double a = random.nextDouble() * Math.PI * 2.0;
				int far = VOYAGE_MIN + random.nextInt(VOYAGE_SPREAD);
				crew.home = BlockPos.containing(ship.getX() + Math.cos(a) * far, crew.home.getY(), ship.getZ() + Math.sin(a) * far);
			}
			return SkyShips.fly(level, ship, Fleet.bearing(ship, mark.x, mark.z), CRUISE, Math.max(height, ship.aloft()));
		}
		return SkyShips.fly(level, ship, SkyShips.circling(ship, mark, PATROL_ROUND), CRUISE, Math.max(height, ship.aloft()));
	}

	// ---- the illagers' raids (Andy: "They should drop tnt and dynamite from these") --------------------------------------

	/** Her TNT and dynamite made up to what she carries. */
	private static void stock(Ship ship) {
		int tnt = TNT_ABOARD - ship.inHold(SkyShips::keg), sticks = STICKS_ABOARD - ship.inHold(s -> s.is(Dynamite.stick()));
		if (tnt > 0) {
			ship.intoHold(new ItemStack(Items.TNT, tnt));
		}
		if (sticks > 0) {
			ship.intoHold(new ItemStack(Dynamite.stick(), sticks));
		}
	}

	/**
	 * Her helm while her fleet, led by {@code lead}, is raiding somebody it has seen below (null: it isn't): the balloons take
	 * turns to run in over the mark, letting TNT fall, and the rest ring it; whichever is near enough, her hands throw dynamite.
	 */
	private static @Nullable Input raid(ServerLevel level, Ship ship, Ship lead, Crew crew) {
		long now = level.getGameTime();
		if ((now + ship.getId()) % STOCK_TICKS == 0 && !Raids.playerNear(level, ship.blockPosition(), STOCK_HIDE)) {
			stock(ship);
		}
		Raid fleet = RAIDS.computeIfAbsent(lead.getUUID(), id -> new Raid());
		if (lead == ship && (now + ship.getId()) % 20 == 0) {
			look(level, ship, fleet, now);
		}
		if (fleet.mark < 0 || !(level.getEntity(fleet.mark) instanceof LivingEntity mark) || !mark.isAlive()) {
			return null;
		}
		// over a ship (or anything she carries), it's the top of her bag the TNT meets
		Ship under = Ships.aboard(mark);
		double top = under != null && under.flying() ? under.getBoundingBox().maxY : mark.getY();
		double run = under != null && under.flying() ? top + OVER_SHIP : top + RUN_UP;
		Raid own = RAIDS.computeIfAbsent(ship.getUUID(), id -> new Raid());
		if (now >= own.nextTnt) {
			Vec3 hatch = SkyShips.hatchOf(ship);
			if (hatch != null && SkyShips.falls(ship, hatch, mark.position(), top) < TNT_REACH && SkyShips.dropKeg(level, ship, hatch, hand(ship, crew), top)) {
				own.nextTnt = now + TNT_GAP;
			}
		}
		if (now >= own.nextThrow && SkyShips.flat(ship, mark.position()) < THROW_REACH) {
			own.nextThrow = now + THROW_GAP + level.getRandom().nextInt(20);
			lob(level, ship, hand(ship, crew), mark, top);
		}
		List<Ship> fleetShips = new ArrayList<>();
		for (Ship s : Ships.in(level)) {
			if (s == lead || lead.getUUID().equals(s.getAttached(LEAD)) && s.flying() && !s.foundering()) {
				fleetShips.add(s);
			}
		}
		fleetShips.sort(java.util.Comparator.comparingInt(s -> s == lead ? 0 : s.getAttachedOrElse(STATION, 1)));
		if (fleetShips.isEmpty() || fleetShips.get((int)((now - fleet.since) / RUN_TURN % fleetShips.size())) == ship) {
			return SkyShips.fly(level, ship, Fleet.bearing(ship, mark.getX(), mark.getZ()), RUN_CLOTH, run);
		}
		return SkyShips.fly(level, ship, SkyShips.circling(ship, mark.position(), RAID_RING), CRUISE, run + RING_UP);
	}

	/** Her leader's lookout: a player in reach, or, with one about to see it, a villager or a golem; nobody it has lately let be. */
	private static void look(ServerLevel level, Ship ship, Raid fleet, long now) {
		fleet.spared.values().removeIf(until -> until < now);
		if (fleet.mark >= 0) {
			boolean over = !(level.getEntity(fleet.mark) instanceof LivingEntity e) || !e.isAlive() || now - fleet.since > RAID_TICKS
				|| SkyShips.flat(ship, e.position()) > RAID_SPOT * 1.5 || e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator());
			if (!over) {
				return;
			}
			fleet.spared.put(fleet.mark, now + RAID_SPARE);
			fleet.mark = -1;
			return;
		}
		int band = Stacked.band(level.getServer(), ship.getBlockY());
		AABB below = new AABB(ship.getX() - RAID_SPOT, ship.getY() - RAID_BELOW, ship.getZ() - RAID_SPOT, ship.getX() + RAID_SPOT, ship.getY() + 24.0,
			ship.getZ() + RAID_SPOT);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, below, e -> e.isAlive() && !fleet.spared.containsKey(e.getId())
			&& (e instanceof ServerPlayer p ? !p.isCreative() && !p.isSpectator() : e instanceof AbstractVillager || e instanceof IronGolem || e instanceof Folk f
				&& !Pirates.isPirate(f.role())))) {
			if (Stacked.band(level.getServer(), e.getBlockY()) != band || !(e instanceof ServerPlayer) && !Raids.playerNear(level, e.blockPosition(), RAID_SEEN)) {
				continue;
			}
			// players first
			double d = SkyShips.flat(ship, e.position()) + (e instanceof ServerPlayer ? 0.0 : RAID_SPOT);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		if (best != null) {
			fleet.mark = best.getId();
			fleet.since = now;
			level.playSound(null, ship.getX(), ship.getY(), ship.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 6.0F, 1.0F);
		}
	}

	/** One of her hands, not her captain (him if there's nobody else). */
	private static @Nullable LivingEntity hand(Ship ship, Crew crew) {
		List<LivingEntity> aboard = ship.crewAboard();
		List<LivingEntity> hands = aboard.stream().filter(e -> e.isAlive() && !e.getUUID().equals(crew.captain)).toList();
		List<LivingEntity> from = hands.isEmpty() ? aboard : hands;
		return from.isEmpty() ? null : from.get(ship.getRandom().nextInt(from.size()));
	}

	/** {@code hand} lobs a lit stick out of her hold down at {@code mark}, unless his own side is by it. */
	private static void lob(ServerLevel level, Ship ship, @Nullable LivingEntity hand, LivingEntity mark, double top) {
		if (hand == null) {
			return;
		}
		Vec3 from = new Vec3(hand.getX(), hand.getEyeY() - 0.2, hand.getZ());
		double fall = Math.max(1.0, from.y - top);
		int flight = Mth.clamp((int)Math.round(Math.sqrt(2.0 * fall / Dynamite.GRAVITY)) + 4, 14, Dynamite.FUSE - 6);
		Vec3 at = new Vec3(mark.getX(), top, mark.getZ()).add(mark.getDeltaMovement().multiply(flight * 0.6, 0.0, flight * 0.6));
		if (Dynamite.friendNear(level, hand, mark, at, Dynamite.BURST_RADIUS + 1.0, e -> false) || ship.fromHold(s -> s.is(Dynamite.stick()), 1).isEmpty()) {
			return;
		}
		hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
		hand.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Dynamite.light(level, hand, Dynamite.lob(from, at, flight));
	}

	/** The fleet's leader she follows, if she has one and it's there and flying with its captain. */
	private static @Nullable Ship lead(ServerLevel level, Ship ship) {
		UUID id = ship.getAttached(LEAD);
		if (id == null) {
			return null;
		}
		if (level.getEntity(id) instanceof Ship lead && !lead.isRemoved() && lead.flying() && !lead.foundering()) {
			return lead;
		}
		return null;
	}
}
