package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.45) Orc war camps: a fourth kind of camp ({@link FactionType#BARBARIAN} factions whose {@link Camps.CampData#kind}
 * is {@link #KIND}), riding on the camps' machinery. One may rise in the rough country near a kingdom (savanna, badlands,
 * taiga, dark forest, hills, plains and snow), a dark oak stockade round a war fire, the warchief in his longhouse, grunts
 * sparring in the pit, rangers on the towers, a shaman by the fire ({@link OrcBuildings}, {@link Orcs}). It grows daily by
 * its own hands (more orcs, more tents), and its war bands raid the nearest kingdom ({@link Raids}). Kill its warchief and
 * it is cleared like any camp ({@link Camps#chiefSlain}). (0.7.474) A band of ogres may live in one ({@link OgreHolds#joinCamp}),
 * or raise a new one with the orcs ({@link #foundNear}); each of its ogres lets the camp raise another building a day.
 * Every camp now has its band, and a Bogre with it, from the day it is founded: its heavy hands.
 */
final class OrcCamps {
	/** {@link Camps.CampData#kind} of an orc camp. */
	static final String KIND = "orc";
	/** At most this many standing orc camps near a kingdom (within {@link Camps#CAMP_AREA}); the chance one rises, each spawn check. */
	static final int CAMPS_PER_KINGDOM = 1;
	static final float CAMP_CHANCE = 0.12F;
	/** The most the ground may rise and fall across a camp. */
	static final int MAX_SPREAD = 5;
	/** A new camp's orcs, and how it grows: another orc every so many days, every so many of them a ranger, up to a most. */
	static final int START_GRUNTS = 6, START_SPARRING = 2, START_RANGERS = 3, DAYS_PER_ORC = 2, RANGER_EVERY = 4, MAX_ORCS = 15;
	/** (0.7.490) What a camp takes in each day is its folk's jobs now ({@link HordeEconomy}); this is the plunder a new camp starts with (and bent copper in the store). */
	static final int START_LOGS = 24, START_HIDES = 16, START_MEAT = 16, START_ARROWS = 32, START_IRON = 8, START_BENT = 6;
	/** Raising a building: one a day at most, from this much of its pile; never with a player this near. */
	static final int BUILD_LOGS = 4, BUILD_HIDES = 4;
	static final double BUILD_HIDE_RANGE = 24.0;
	/** The warchief keeps this near his throne; sparring grunts to the pit; a ranger to his tower; the smith to the forge. */
	static final int WARCHIEF_HOME_RADIUS = 3, PIT_RADIUS = 3, RANGER_RADIUS = 1, SMITH_RADIUS = 3;
	/** A warchief missing (his camp loaded, him nowhere) this long (ticks) is replaced. */
	static final long RESEAT_TICKS = 20 * 120;

	private static final String[] NAME_FIRST = {"Gor", "Skull", "Black", "Blood", "Iron", "Ash", "Grim", "Rot", "Gut", "Bone", "Tusk", "Dread",
		"Mog", "Uruk", "Krag"};
	private static final String[] NAME_SECOND = {"hold", "maw", "pit", "fang", "spike", "burrow", "crag", "gash", "horde", "rock", "pyre", "scar"};
	private static final DyeColor[] COLOURS = {DyeColor.RED, DyeColor.BLACK, DyeColor.GRAY};

	/** Camp id → ticks its warchief has been missing. */
	private static final Map<Integer, Long> MISSING = new HashMap<>();

	private OrcCamps() {
	}

	static boolean is(MinecraftServer server, int camp) {
		Camps.CampData data = Camps.data(server, camp);
		return data != null && KIND.equals(data.kind());
	}

	/** Orc country: savanna, badlands, taiga, dark forest, hills, plains and snowy plains (not jungles, swamps, deserts or the sea). */
	static boolean land(ServerLevel level, BlockPos at) {
		return country(level.getBiome(at));
	}

	/** Whether {@code biome} is orc country ({@link #land}): also read from the seed, for land not made yet. */
	static boolean country(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_SAVANNA) || biome.is(BiomeTags.IS_BADLANDS) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_HILL)
			|| biome.is(Biomes.DARK_FOREST) || biome.is(Biomes.PLAINS) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.MEADOW);
	}

	/** Rough country: orc land that is not plains or meadow (badlands, savanna, hills, taiga, dark forest, snow). */
	static boolean harsh(ServerLevel level, BlockPos at) {
		Holder<Biome> biome = level.getBiome(at);
		return land(level, at) && !biome.is(Biomes.PLAINS) && !biome.is(Biomes.MEADOW);
	}

	/** How far out (blocks) the country is sampled for a border, and the points round. */
	static final int BORDER_RING = 64, BORDER_POINTS = 8;

	/**
	 * {@code at} is on a harsh border: among the (loaded) points {@link #BORDER_RING} blocks round it, some are rough country and
	 * some are not, so it is where the harsh land meets the soft land the realms farm. Why orcs raid from there: the war camp sits
	 * on the last of their country, the farms and the villages a day's march from its gate.
	 */
	static boolean onBorder(ServerLevel level, BlockPos at) {
		int rough = 0, soft = 0;
		for (int i = 0; i < BORDER_POINTS; i++) {
			double a = Math.PI * 2.0 * i / BORDER_POINTS;
			BlockPos p = at.offset((int)Math.round(Math.cos(a) * BORDER_RING), 0, (int)Math.round(Math.sin(a) * BORDER_RING));
			if (!com.jaymoskingdoms.Loaded.made(level, p)) {
				continue;
			}
			if (harsh(level, p)) {
				rough++;
			} else {
				soft++;
			}
		}
		return rough > 0 && soft > 0;
	}

	// ---- founding ------------------------------------------------------------------------------------------------------

	/** A new orc camp at {@code center} (its fire on {@code floor}), its gate facing {@code gate}: built, its warchief seated, manned. */
	static Faction found(ServerLevel level, BlockPos center, int floor, Direction gate) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos fire = new BlockPos(center.getX(), floor, center.getZ());
		Faction camp = Faction.create(Factions.nextId(server), FactionType.BARBARIAN, name(server, random), COLOURS[random.nextInt(COLOURS.length)], fire,
			KingdomEvents.claim(server, fire, Camps.CLAIM_RADIUS)).withAllegiance(FactionAllegiance.GREENSKIN);
		Factions.put(server, camp);
		int id = camp.id();
		long now = level.getGameTime();
		// (its data first: everything after asks what kind of camp it is)
		Camps.putData(server, id, new Camps.CampData(fire, gate, now, now, Production.day(server), -1L, List.of(), 0L, Map.of(), KIND, 0, 0));
		OrcBuildings.Layout layout = OrcBuildings.build(level, center, floor, gate);
		Storage.register(server, id, layout.storage(), layout.depot());
		Faction stocked = Factions.get(server, id);
		Storage.put(level, stocked, Items.DARK_OAK_LOG, START_LOGS);
		Storage.put(level, stocked, Items.WOOL.pick(DyeColor.BLACK), START_HIDES);
		Storage.put(level, stocked, Items.COOKED_BEEF, START_MEAT);
		Storage.put(level, stocked, Items.ARROW, START_ARROWS);
		Storage.put(level, stocked, Items.IRON_INGOT, START_IRON);
		Storage.put(level, stocked, BentIngots.BENT_COPPER, START_BENT);
		// ((0.7.490) and a chief's hoard to start on)
		HordeEconomy.deposit(server, id, HordeEconomy.START_HOARD);
		Camps.takeSides(server, id, KIND);
		crown(level, Factions.get(server, id), layout.throne(), gate);
		// rangers on the watchtower and the gate towers, grunts in the pit and at the forge, the rest about the fire, the shaman by it
		spawn(level, id, Orcs.RANGER, layout.tower(), layout.tower(), RANGER_RADIUS);
		for (int i = 1; i < START_RANGERS; i++) {
			BlockPos top = OrcBuildings.towerTop(fire, gate, i % 2 == 1 ? 1 : -1);
			spawn(level, id, Orcs.RANGER, top, top, RANGER_RADIUS);
		}
		for (int i = 0; i < START_SPARRING; i++) {
			spawn(level, id, Orcs.GRUNT, layout.pit(), layout.pit(), PIT_RADIUS);
		}
		spawn(level, id, Orcs.GRUNT, layout.forge(), layout.forge(), SMITH_RADIUS);
		for (int i = START_SPARRING + 1; i < START_GRUNTS; i++) {
			spawn(level, id, Orcs.GRUNT, spot(level, fire, random), fire, OrcBuildings.HOME_RADIUS);
		}
		spawn(level, id, Orcs.SHAMAN, fire.offset(2, 0, 2), fire, OrcBuildings.HOME_RADIUS / 2);
		// its drummers, by the war drums
		for (int i = 0; i < Drummers.PER_CAMP; i++) {
			spawn(level, id, Orcs.DRUMMER, OrcBuildings.drumStand(fire, gate, i % 2 == 0 ? -1 : 1), fire, OrcBuildings.HOME_RADIUS / 2);
		}
		// the froglins it keeps about its fire
		CampBeasts.rise(level, id, fire);
		// its heavy hands: a band of ogres and a Bogre live by its fire from the start (OgreHolds#joinCamp)
		Faction manned = Factions.get(server, id);
		if (manned != null) {
			OgreHolds.joinCamp(level, manned, OgreHolds.region(fire));
		}
		JaymosKingdoms.LOGGER.info("An orc camp, {}, rose at {}", camp.name(), fire);
		return Factions.get(server, id);
	}

	/**
	 * (0.7.474) A band of ogres and the orcs raise a camp together somewhere near {@code player} in {@code region}, by the
	 * same rules as any camp (open ground out of sight, orc country, ground flat enough) but in the wild, kingdom or no; or
	 * null if there's nowhere fit.
	 */
	static @Nullable Faction foundNear(ServerLevel level, ServerPlayer player, String region) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < Camps.SITE_TRIES; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = Camps.HIDE_RANGE + random.nextInt(Camps.SITE_SPREAD);
			BlockPos at = player.blockPosition().offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
			if (!OgreHolds.region(at).equals(region) || !Camps.open(server, level, at) || !land(level, at)) {
				continue;
			}
			int floor = IllagerBuildings.floor(level, at, MAX_SPREAD, OrcBuildings.CLEAR_RADIUS);
			if (floor == Integer.MIN_VALUE) {
				continue;
			}
			return found(level, at, floor, Direction.Plane.HORIZONTAL.getRandomDirection(random));
		}
		return null;
	}

	private static String name(MinecraftServer server, RandomSource random) {
		String name = "";
		for (int tries = 0; tries < 20; tries++) {
			name = NAME_FIRST[random.nextInt(NAME_FIRST.length)] + NAME_SECOND[random.nextInt(NAME_SECOND.length)];
			if (Factions.byName(server, name) == null) {
				return name;
			}
		}
		return name + Factions.nextId(server);
	}

	/** Seats a new warchief at his throne and makes him the camp's leader. Returns the camp as stored. */
	static @Nullable Faction crown(ServerLevel level, @Nullable Faction camp, BlockPos throne, Direction gate) {
		if (camp == null) {
			return null;
		}
		Folk chief = make(level, camp, Orcs.WARCHIEF, throne.relative(gate), throne, WARCHIEF_HOME_RADIUS);
		if (chief != null) {
			chief.snapTo(throne.getX() + 0.5, throne.getY() + 0.5, throne.getZ() + 0.5, gate.toYRot(), 0.0F);
		}
		return Factions.update(level.getServer(), camp.id(), f -> f.withLeader(chief == null ? Optional.empty() : Optional.of(chief.getUUID())));
	}

	/** One of the camp's orcs at {@code at}, keeping {@code radius} of {@code home}, counted on its roster. */
	static @Nullable PathfinderMob spawn(ServerLevel level, int id, int role, BlockPos at, BlockPos home, int radius) {
		Faction camp = Factions.get(level.getServer(), id);
		if (camp == null) {
			return null;
		}
		Folk orc = make(level, camp, role, at, home, radius);
		if (orc == null) {
			return null;
		}
		Factions.update(level.getServer(), id, f -> f.withHoldings(f.holdings().adjust(role, 1)));
		// with MCA, one of MCA's villagers of the orcs' brood in its place from the start (Greenskins)
		return McaCompat.handOver(level, orc);
	}

	private static @Nullable Folk make(ServerLevel level, Faction camp, int role, BlockPos at, BlockPos home, int radius) {
		Folk orc = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
		if (orc == null) {
			return null;
		}
		orc.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		orc.setup(role, camp, home, radius);
		level.addFreshEntity(orc);
		return orc;
	}

	/** Open ground on the camp's floor near its fire (not in a tent), for one of its orcs to stand. */
	static BlockPos spot(ServerLevel level, BlockPos fire, RandomSource random) {
		for (int tries = 0; tries < 16; tries++) {
			BlockPos column = fire.offset(random.nextInt(15) - 7, 0, random.nextInt(15) - 7);
			if (column.distManhattan(fire) < 3 || !com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (at.getY() == fire.getY() && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) {
				return at;
			}
		}
		return fire.offset(3, 0, 1);
	}

	// ---- growing ---------------------------------------------------------------------------------------------------------

	/** {@code days}' growth: what the camp takes in by its own hands, and (as it ages) more orcs. */
	static void grow(ServerLevel level, Faction camp, int days) {
		MinecraftServer server = level.getServer();
		// ((0.7.490) its folk's jobs bring in the goods and the hoard's wages, and everyone eats: HordeEconomy)
		HordeEconomy.day(level, camp, true, days);
		Camps.updateData(server, camp.id(), d -> d.withGrown(d.grown() + days));
		Camps.CampData data = Camps.data(server, camp.id());
		if (data == null) {
			return;
		}
		// ((0.7.475) the cap grows with its tier; (0.7.490) a camp in plenty grows faster, a hungry one not at all)
		int cap = Math.min(Hordes.folkCap(server, camp.id(), true),
			START_GRUNTS + START_RANGERS + HordeEconomy.age(server, camp.id(), data.grown()) / DAYS_PER_ORC);
		RandomSource random = level.getRandom();
		BlockPos fire = data.center();
		// its drummers (a camp that stood before it kept any raises them now; a dead one's place is the hiring's to fill)
		for (int have = drummers(camp); have < Drummers.PER_CAMP; have++) {
			spawn(level, camp.id(), Orcs.DRUMMER, spot(level, fire, random), fire, Hordes.homeRadius(server, camp.id(), OrcBuildings.HOME_RADIUS));
		}
		for (int i = 0; i < days * HordeEconomy.births(level, camp); i++) {
			Faction now = Factions.get(server, camp.id());
			if (now == null || fighters(now) >= cap || HordeEconomy.hungry(server, camp.id())) {
				break;
			}
			int rangers = now.holdings().count(Orcs.RANGER);
			int role = rangers * RANGER_EVERY < fighters(now) ? Orcs.RANGER : Orcs.GRUNT;
			spawn(level, camp.id(), role, spot(level, fire, random), fire, Hordes.homeRadius(server, camp.id(), OrcBuildings.HOME_RADIUS));
		}
		// (0.7.475) and it may move up a tier
		Hordes.day(level, camp.id());
	}

	/** Its grunts and rangers on the roster, or on their way back to it (a dead one's place still to fill). */
	static int fighters(Faction camp) {
		Map<String, Integer> vacant = camp.holdings().vacancies();
		return camp.holdings().count(Orcs.GRUNT) + camp.holdings().count(Orcs.RANGER)
			+ vacant.getOrDefault(Folk.roleName(Orcs.GRUNT), 0) + vacant.getOrDefault(Folk.roleName(Orcs.RANGER), 0);
	}

	/** Its drummers on the roster, or on their way back to it. */
	static int drummers(Faction camp) {
		return camp.holdings().count(Orcs.DRUMMER) + camp.holdings().vacancies().getOrDefault(Folk.roleName(Orcs.DRUMMER), 0);
	}

	static boolean wholeCampLoaded(ServerLevel level, BlockPos fire) {
		int r = OrcBuildings.RING_RADIUS;
		for (BlockPos corner : new BlockPos[] {fire, fire.offset(-r, 0, -r), fire.offset(r, 0, -r), fire.offset(-r, 0, r), fire.offset(r, 0, r)}) {
			if (!level.isPositionEntityTicking(corner)) {
				return false;
			}
		}
		return true;
	}

	/** Every {@link Camps#CHECK_TICKS} while a standing camp is loaded: its warchief replaced if he's gone, its next building raised. */
	static void tick(ServerLevel level, Faction camp, Camps.CampData data, boolean force) {
		MinecraftServer server = level.getServer();
		boolean present = camp.leader().isPresent() && level.getEntity(camp.leader().get()) != null;
		if (present || !wholeCampLoaded(level, data.center())) {
			MISSING.remove(camp.id());
		} else if (MISSING.merge(camp.id(), (long)Camps.CHECK_TICKS, Long::sum) >= RESEAT_TICKS) {
			MISSING.remove(camp.id());
			crown(level, camp, OrcBuildings.throne(data.center(), data.gate()), data.gate());
			JaymosKingdoms.LOGGER.info("{} has a new warchief (the last was lost)", camp.name());
		}
		// a camp from before every camp had its heavy hands gets its band of ogres and its Bogre once
		if (!OgreHolds.everBanded(server, data.center()) && wholeCampLoaded(level, data.center())) {
			OgreHolds.joinCamp(level, camp, OgreHolds.region(data.center()));
		}
		// (0.7.490) now and then it takes another goblin slave
		Slaves.restock(level, camp, data);
		// ((0.7.490) its market merchants stand about their stalls)
		GreenMarket.tick(level, camp, data);
		// (0.7.475) past its first stockade: its tier's wall and band
		if (Hordes.tick(level, camp, data, force)) {
			return;
		}
		// ((0.7.474) each of its ogres hauls for the builders: another building a day apiece, OgreHolds)
		int ogres = OgreHolds.haulers(level, camp.id(), data.center()).size();
		// ((0.7.490) a hungry camp raises nothing; one in plenty ages sooner)
		int allowed = Math.min(OrcBuildings.GROWTH.size(), HordeEconomy.age(server, camp.id(), data.grown()) * (1 + ogres));
		if (data.built() >= allowed || !Storage.loaded(level, camp) || HordeEconomy.hungry(server, camp.id())) {
			return;
		}
		IllagerBuildings.Spot spot = OrcBuildings.GROWTH.get(data.built());
		BlockPos where = spot.placer(data.center(), data.gate()).at(0, 0, 0);
		if (!force && Raids.playerNear(level, where, BUILD_HIDE_RANGE)) {
			return;
		}
		if (!clear(level, spot, data.center(), data.gate())) {
			// (something's in the way: that one is skipped)
			Camps.updateData(server, camp.id(), d -> d.withBuilt(d.built() + 1));
			return;
		}
		Map<Item, Integer> cost = Map.of(Items.DARK_OAK_LOG, BUILD_LOGS, Items.WOOL.pick(DyeColor.BLACK), BUILD_HIDES);
		if (!Storage.has(level, camp, cost)) {
			return;
		}
		for (var e : cost.entrySet()) {
			Storage.take(level, camp, e.getKey(), e.getValue());
		}
		OrcBuildings.place(level, spot, data.center(), data.gate());
		OgreHolds.haul(level, camp.id(), data.center(), where);
		// (0.7.490) and its goblin slaves carry logs to the new building
		Slaves.haul(level, camp.id(), data.center(), where);
		Camps.updateData(server, camp.id(), d -> d.withBuilt(d.built() + 1));
		JaymosKingdoms.LOGGER.debug("{} raised a {}", camp.name(), spot.id());
	}

	/** {@code spot}'s footprint above the ground is clear (nothing but air, plants and snow where it would go). */
	private static boolean clear(ServerLevel level, IllagerBuildings.Spot spot, BlockPos fire, Direction gate) {
		CampBuildings.Placer placer = spot.placer(fire, gate);
		for (Blueprint.Placement p : spot.design().get().blocks()) {
			if (p.offset().getY() < 0) {
				continue;
			}
			BlockPos at = placer.at(p.offset());
			if (!level.isLoaded(at)) {
				return false;
			}
			BlockState there = level.getBlockState(at);
			if (!there.isAir() && !there.canBeReplaced()) {
				return false;
			}
		}
		return true;
	}

	static void clear() {
		MISSING.clear();
	}
}
