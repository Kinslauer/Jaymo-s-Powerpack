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
 * Goblin villages: a third kind of camp ({@link FactionType#BARBARIAN} factions whose {@link Camps.CampData#kind} is
 * {@link #KIND}), riding on the camps' machinery. One may rise in the wild near a kingdom (in woods, plains, swamps and
 * jungles), a stockade of mushroom-capped huts round a bonfire, with a king on his throne in the great hut, goblins
 * about the place, drinkers in the tavern and slingers on the lookout ({@link GoblinBuildings}, {@link Goblins}). It
 * grows daily by its own hands (more goblins, more huts), and it doesn't raid: it's somewhere to go. Kill its king and it
 * is cleared like any camp ({@link Camps#chiefSlain}). A player in a goblin mask can walk in among them ({@link Disguise}).
 */
final class GoblinVillages {
	/** {@link Camps.CampData#kind} of a goblin village. */
	static final String KIND = "goblin";
	/** At most this many standing goblin villages near a kingdom (within {@link Camps#CAMP_AREA}); the chance one rises, each spawn check. */
	static final int VILLAGES_PER_KINGDOM = 1;
	static final float VILLAGE_CHANCE = 0.12F;
	/** The most the ground may rise and fall across a village. */
	static final int MAX_SPREAD = 5;
	/** A new village's people, and how it grows: another goblin every so many days, every so many of them a slinger, up to a most. */
	static final int START_GOBLINS = 6, START_DRINKERS = 2, START_SLINGERS = 2, DAYS_PER_GOBLIN = 2, SLINGER_EVERY = 4, MAX_GOBLINS = 16;
	/** (0.7.490) What a village takes in each day is its folk's jobs now ({@link HordeEconomy}). */
	/** The junk heap a new village starts with. */
	static final int START_LOGS = 24, START_MUD = 16, START_MUSHROOMS = 12, START_ARROWS = 24, START_NUGGETS = 12, START_BENT = 6;
	/** Raising a building: one a day at most, from this much of its heap; never with a player this near (a hut doesn't appear before your eyes). */
	static final int BUILD_LOGS = 4, BUILD_MUD = 6;
	static final double BUILD_HIDE_RANGE = 24.0;
	/** The king keeps this near his throne; drinkers to their tavern; a slinger to the lookout. */
	static final int KING_HOME_RADIUS = 4, DRINKER_RADIUS = 3, SLINGER_RADIUS = 2;
	/** A king missing (his village loaded, him nowhere) this long (ticks) is replaced. */
	static final long RESEAT_TICKS = 20 * 120;

	private static final String[] NAME_FIRST = {"Snag", "Grub", "Muck", "Rot", "Gnash", "Skulk", "Bog", "Wart", "Mold", "Grot", "Snot", "Fester",
		"Nib", "Scab", "Gob", "Sludge"};
	private static final String[] NAME_SECOND = {"hollow", "pit", "warren", "mire", "burrow", "heap", "stew", "nook", "gulch", "midden", "den",
		"bottom"};
	private static final DyeColor[] COLOURS = {DyeColor.GREEN, DyeColor.LIME, DyeColor.BROWN};

	/** Village id → ticks its king has been missing. */
	private static final Map<Integer, Long> MISSING = new HashMap<>();

	private GoblinVillages() {
	}

	static boolean is(MinecraftServer server, int camp) {
		Camps.CampData data = Camps.data(server, camp);
		return data != null && KIND.equals(data.kind());
	}

	/** Goblin country: woods, plains, swamps and jungles, and the mountain holds whose clans raid the realms below
	 *  (Raids#mountainGoblins); not deserts, flat snow or the sea. */
	static boolean land(ServerLevel level, BlockPos at) {
		return country(level.getBiome(at));
	}

	/** Whether {@code biome} is goblin country ({@link #land}): also read from the seed, for land not made yet. */
	static boolean country(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(Biomes.PLAINS)
			|| biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP) || biome.is(Biomes.MEADOW) || biome.is(Biomes.SUNFLOWER_PLAINS)
			|| biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL) || biome.is(Biomes.GROVE);
	}

	// ---- founding ------------------------------------------------------------------------------------------------------

	/** A new goblin village at {@code center} (its fire on {@code floor}), its gate facing {@code gate}: built, its king seated, peopled. */
	static Faction found(ServerLevel level, BlockPos center, int floor, Direction gate) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos fire = new BlockPos(center.getX(), floor, center.getZ());
		Faction village = Faction.create(Factions.nextId(server), FactionType.BARBARIAN, name(server, random), COLOURS[random.nextInt(COLOURS.length)], fire,
			KingdomEvents.claim(server, fire, Camps.CLAIM_RADIUS)).withAllegiance(FactionAllegiance.GREENSKIN);
		Factions.put(server, village);
		int id = village.id();
		long now = level.getGameTime();
		// (its data first: everything after asks what kind of camp it is)
		Camps.putData(server, id, new Camps.CampData(fire, gate, now, now, Production.day(server), -1L, List.of(), 0L, Map.of(), KIND, 0, 0));
		// (in a swamp it stands on stilts over the water: SwampGoblins)
		boolean swamp = SwampGoblins.swamp(level, center);
		GoblinBuildings.Layout layout = swamp ? SwampGoblins.build(level, center, floor, gate) : GoblinBuildings.build(level, center, floor, gate);
		Storage.register(server, id, layout.storage(), layout.depot());
		Faction stocked = Factions.get(server, id);
		Storage.put(level, stocked, Items.SPRUCE_LOG, START_LOGS);
		Storage.put(level, stocked, Items.MUD_BRICKS, START_MUD);
		Storage.put(level, stocked, Items.BROWN_MUSHROOM, START_MUSHROOMS);
		Storage.put(level, stocked, Items.ARROW, START_ARROWS);
		Storage.put(level, stocked, Items.GOLD_NUGGET, START_NUGGETS);
		Storage.put(level, stocked, BentIngots.BENT_COPPER, START_BENT);
		// ((0.7.490) and a king's hoard to start on)
		HordeEconomy.deposit(server, id, HordeEconomy.START_HOARD);
		Camps.takeSides(server, id, KIND);
		crown(level, Factions.get(server, id), layout.throne(), gate);
		// slingers on the lookout and up the gate towers, drinkers in the tavern, the rest about the fire
		spawn(level, id, Goblins.SLINGER, layout.lookout(), layout.lookout(), SLINGER_RADIUS);
		for (int i = 1; i < START_SLINGERS; i++) {
			if (swamp) {
				// (a stilt village has no gate towers: its slingers all keep the lookout)
				spawn(level, id, Goblins.SLINGER, layout.lookout(), layout.lookout(), SLINGER_RADIUS);
				continue;
			}
			int side = i % 2 == 1 ? 1 : -1;
			BlockPos tower = new CampBuildings.Placer(fire, gate, 0)
				.at(side * (GoblinBuildings.GATE_HALF + 2), GoblinBuildings.TOWER_HIGH + 1, -GoblinBuildings.RING_RADIUS + 1);
			spawn(level, id, Goblins.SLINGER, tower, tower, 1);
		}
		for (int i = 0; i < START_DRINKERS; i++) {
			spawn(level, id, Goblins.GOBLIN, layout.tavern(), layout.tavern(), DRINKER_RADIUS);
		}
		for (int i = START_DRINKERS; i < START_GOBLINS; i++) {
			spawn(level, id, Goblins.GOBLIN, spot(level, fire, random), fire, GoblinBuildings.HOME_RADIUS);
		}
		// (0.7.329) and scalebane sellswords
		ScalebaneArcher.hire(level, id, fire, ScalebaneArcher.START);
		// and the froglins it keeps
		CampBeasts.rise(level, id, fire);
		// (0.7.339) and its war barrel by the gate
		WarBarrel.hire(level, id);
		// and scouts ranging outside the ring
		GoblinScout.hire(level, id, fire, GoblinScout.START);
		JaymosKingdoms.LOGGER.info("A goblin village, {}, rose at {}", village.name(), fire);
		return Factions.get(server, id);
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

	/** Seats a new king on the throne and makes him the village's leader. Returns the village as stored. */
	static @Nullable Faction crown(ServerLevel level, @Nullable Faction village, BlockPos throne, Direction gate) {
		if (village == null) {
			return null;
		}
		Folk king = make(level, village, Goblins.KING, throne, throne, KING_HOME_RADIUS);
		if (king != null) {
			king.snapTo(throne.getX() + 0.5, throne.getY(), throne.getZ() + 0.5, gate.toYRot(), 0.0F);
		}
		return Factions.update(level.getServer(), village.id(), f -> f.withLeader(king == null ? Optional.empty() : Optional.of(king.getUUID())));
	}

	/** One of the village's goblins at {@code at}, keeping {@code radius} of {@code home}, counted on its roster. */
	static @Nullable PathfinderMob spawn(ServerLevel level, int id, int role, BlockPos at, BlockPos home, int radius) {
		Faction village = Factions.get(level.getServer(), id);
		if (village == null) {
			return null;
		}
		Folk goblin = make(level, village, role, at, home, radius);
		if (goblin == null) {
			return null;
		}
		Factions.update(level.getServer(), id, f -> f.withHoldings(f.holdings().adjust(role, 1)));
		// with MCA, one of MCA's villagers of the goblins' brood in its place from the start (Greenskins)
		return McaCompat.handOver(level, goblin);
	}

	private static @Nullable Folk make(ServerLevel level, Faction village, int role, BlockPos at, BlockPos home, int radius) {
		Folk goblin = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
		if (goblin == null) {
			return null;
		}
		goblin.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		goblin.setup(role, village, home, radius);
		level.addFreshEntity(goblin);
		return goblin;
	}

	/** Open ground on the village's floor near its fire (not in a hut), for one of its goblins to stand. */
	static BlockPos spot(ServerLevel level, BlockPos fire, RandomSource random) {
		for (int tries = 0; tries < 16; tries++) {
			BlockPos column = fire.offset(random.nextInt(15) - 7, 0, random.nextInt(15) - 7);
			if (column.distManhattan(fire) < 3 || !com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos at = ground(level, column);
			if (at.getY() == fire.getY() && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) {
				return at;
			}
		}
		return fire.offset(2, 0, 3);
	}

	private static BlockPos ground(ServerLevel level, BlockPos column) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
	}

	// ---- growing ---------------------------------------------------------------------------------------------------------

	/** {@code days}' growth: what the village takes in by its own hands, and (as it ages) more goblins. */
	static void grow(ServerLevel level, Faction village, int days) {
		MinecraftServer server = level.getServer();
		// ((0.7.490) its goblins' jobs bring in the goods and the hoard's wages, and everyone eats: HordeEconomy)
		HordeEconomy.day(level, village, false, days);
		Camps.updateData(server, village.id(), d -> d.withGrown(d.grown() + days));
		Camps.CampData data = Camps.data(server, village.id());
		if (data == null) {
			return;
		}
		long age = HordeEconomy.age(server, village.id(), data.grown());
		// ((0.7.475) the cap grows with its tier; (0.7.490) a village in plenty grows faster, a hungry one not at all)
		int cap = (int)Math.min(Hordes.folkCap(server, village.id(), false), START_GOBLINS + START_SLINGERS + age / DAYS_PER_GOBLIN);
		RandomSource random = level.getRandom();
		BlockPos fire = data.center();
		for (int i = 0; i < days * HordeEconomy.births(level, village); i++) {
			Faction now = Factions.get(server, village.id());
			if (now == null || goblins(now) >= cap || HordeEconomy.hungry(server, village.id())) {
				break;
			}
			int slingers = now.holdings().count(Goblins.SLINGER);
			int role = slingers * SLINGER_EVERY < goblins(now) ? Goblins.SLINGER : Goblins.GOBLIN;
			spawn(level, village.id(), role, spot(level, fire, random), fire, Hordes.homeRadius(server, village.id(), GoblinBuildings.HOME_RADIUS));
		}
		// a swamp village's own goods (caps, pads, lanterns, eels, shakers)
		if (SwampGoblins.is(level, fire)) {
			SwampGoblins.day(level, village, days);
		}
		// (0.7.475) and it may move up a tier
		Hordes.day(level, village.id());
	}

	/** Its goblins on the roster, or on their way back to it (a dead one's place still to fill). */
	static int goblins(Faction village) {
		Map<String, Integer> vacant = village.holdings().vacancies();
		return village.holdings().count(Goblins.GOBLIN) + village.holdings().count(Goblins.SLINGER)
			+ vacant.getOrDefault(Folk.roleName(Goblins.GOBLIN), 0) + vacant.getOrDefault(Folk.roleName(Goblins.SLINGER), 0);
	}

	static boolean wholeVillageLoaded(ServerLevel level, BlockPos fire) {
		int r = GoblinBuildings.RING_RADIUS;
		for (BlockPos corner : new BlockPos[] {fire, fire.offset(-r, 0, -r), fire.offset(r, 0, -r), fire.offset(-r, 0, r), fire.offset(r, 0, r)}) {
			if (!level.isPositionEntityTicking(corner)) {
				return false;
			}
		}
		return true;
	}

	/** Every {@link Camps#CHECK_TICKS} while a standing village is loaded: its king replaced if he's gone, its next building raised. */
	static void tick(ServerLevel level, Faction village, Camps.CampData data, boolean force) {
		MinecraftServer server = level.getServer();
		boolean present = village.leader().isPresent() && level.getEntity(village.leader().get()) != null;
		if (present || !wholeVillageLoaded(level, data.center())) {
			MISSING.remove(village.id());
		} else if (MISSING.merge(village.id(), (long)Camps.CHECK_TICKS, Long::sum) >= RESEAT_TICKS) {
			MISSING.remove(village.id());
			crown(level, village, GoblinBuildings.throne(data.center(), data.gate()), data.gate());
			JaymosKingdoms.LOGGER.info("{} has a new goblin king (the last was lost)", village.name());
		}
		// ((0.7.490) its market merchants stand about their stalls)
		GreenMarket.tick(level, village, data);
		// (goblin extras) its engineer, and a round at its tavern
		DrunkGoblins.look(level, village, data);
		// its band round the fire of an evening, and a swamp village's gardeners, homes and hedge witch
		GoblinBands.tick(level, village, data);
		boolean swamp = SwampGoblins.is(level, data.center());
		if (swamp) {
			SwampGoblins.tick(level, village, data);
		}
		// (0.7.475) past its first stockade: its tier's wall and band
		if (Hordes.tick(level, village, data, force)) {
			return;
		}
		// ((0.7.490) a hungry village raises nothing; one in plenty ages sooner)
		int allowed = Math.min(GoblinBuildings.GROWTH.size(), HordeEconomy.age(server, village.id(), data.grown()));
		if (data.built() >= allowed || !Storage.loaded(level, village) || HordeEconomy.hungry(server, village.id())) {
			return;
		}
		IllagerBuildings.Spot spot = GoblinBuildings.GROWTH.get(data.built());
		BlockPos where = spot.placer(data.center(), data.gate()).at(0, 0, 0);
		if (!force && Raids.playerNear(level, where, BUILD_HIDE_RANGE)) {
			return;
		}
		if (!swamp && !clear(level, spot, data.center(), data.gate())) {
			// (something's in the way: that one is skipped)
			Camps.updateData(server, village.id(), d -> d.withBuilt(d.built() + 1));
			return;
		}
		Map<Item, Integer> cost = Map.of(Items.SPRUCE_LOG, BUILD_LOGS, Items.MUD_BRICKS, BUILD_MUD);
		if (!Storage.has(level, village, cost)) {
			return;
		}
		for (var e : cost.entrySet()) {
			Storage.take(level, village, e.getKey(), e.getValue());
		}
		if (swamp) {
			SwampGoblins.raise(level, spot, data.center(), data.gate());
		} else {
			GoblinBuildings.place(level, spot, data.center(), data.gate());
		}
		Camps.updateData(server, village.id(), d -> d.withBuilt(d.built() + 1));
		JaymosKingdoms.LOGGER.debug("{} raised a {}", village.name(), spot.id());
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
