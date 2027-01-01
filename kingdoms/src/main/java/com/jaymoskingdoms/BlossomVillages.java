package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Shrine;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import com.jaymoskingdoms.seas.Mohknee;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.250) Blossom villages: the pack's Japan. Andy (2026-10-27) pointed at Tax' Village Architect's cherry blossom
 * village (all rights reserved, Forge 1.21.1 only: nothing of it is used). No village is generated among the cherry
 * trees, so one rises by itself on Mohknee's dry land, away from every other settlement, out of sight of the
 * player passing by, a ring of minka round a bell, a shrine at its heart, a torii over the road in, a butcher's shop, a
 * hunting lodge and two market stalls, all drawn in the Blossom way ({@link Blossom}, {@link JobHalls}). It is an
 * ordinary {@link FactionType#VILLAGE} from then on (an elder, a shed, a builder crew, its own growth, the Blossom
 * tongue), with a Blossom name.
 * <p>
 * Every settlement in the Blossom land dresses its guards in the ronin harness, the samurai armour of
 * {@link Armory}: a realm's folk guards through {@link Outfits}, and (with MCA) the village's own MCA guards here, in
 * the settlement's colour.
 */
public final class BlossomVillages {
	/** How often (ticks) a Blossom village may rise near a player, and the chance each time. */
	static final int RISE_TICKS = 20 * 60;
	static final float RISE_CHANCE = 0.35F;
	/** How far from a player it rises (at least, plus up to), and how near no player may be. */
	static final int SITE_MIN = 72, SITE_SPREAD = 48;
	static final double HIDE_RANGE = 56.0;
	/** No other settlement's seat this near (blocks), and no bell (a world's own village) this near. */
	static final int SPACING = 384, BELL_CLEARANCE = 128;
	/** The village's ground: its radius, how high it's cleared, the most the ground may rise and fall across it. */
	static final int RADIUS = 24, CLEAR_HEIGHT = 18, MAX_SPREAD = 8;
	/** Tries for a site each time. */
	static final int SITE_TRIES = 6;
	/**
	 * A site is by the water (Andy: "these should always spawn near water, but they need to be on a large landmass"):
	 * sea, river or lake at one of these distances from its middle, at one of this many points round.
	 */
	static final int[] WATER_RINGS = {48, 80, 112, 144};
	static final int WATER_POINTS = 12;
	/** Who moves in: villagers in each minka, in each job hall, and its iron golems. */
	static final int PER_HOUSE = 2, PER_HALL = 1, GOLEMS = 1;
	/** How often (ticks) the Blossom land's MCA guards are seen to, and how far from the seat. */
	static final int GUARD_TICKS = 20 * 10;
	static final double GUARD_RANGE = 64.0;

	/** Names: two halves, like Hanamura or Kirizawa. */
	private static final String[] NAME_FIRST = {"Hana", "Sakura", "Kiri", "Matsu", "Tsuki", "Kaze", "Shiro", "Taki", "Ishi", "Haru", "Mizu", "Hoshi",
		"Aki", "Yuki", "Kawa", "Mori", "Momo", "Fuji"};
	private static final String[] NAME_SECOND = {"mura", "zawa", "gawa", "yama", "saki", "hara", "dera", "shima", "oka", "tani", "bashi", "no"};
	private static final DyeColor[] COLOURS = {DyeColor.RED, DyeColor.PINK, DyeColor.WHITE, DyeColor.BLACK, DyeColor.MAGENTA};

	/**
	 * Its buildings, in the frame of its bell (the gate side is -z): what, where its front's middle is, which way it
	 * faces (turns clockwise from the gate: 1 for the left side facing in, 3 for the right), and its width.
	 */
	private record Spot(String id, int x, int z, int turns, int width) {
		/** (Wok & Bowl) This stall's spot as the noodle stall's, when {@code noodles} and Kitchen is here. */
		Spot noodles(boolean noodles) {
			return noodles && KitchenCompat.wok() != null ? new Spot(Blossom.NOODLE_STALL, x, z, turns, width) : this;
		}
	}

	private static final List<Spot> HOUSES = List.of(new Spot("house", -6, -8, 1, 0), new Spot("house", -6, 4, 1, 0),
		new Spot("house", 6, -8, 3, 0), new Spot("house", 6, 4, 3, 0));
	private static final List<Spot> HALLS = List.of(new Spot("butcher", -6, 15, 1, 7), new Spot("hunting_lodge", 6, 15, 3, 9));
	private static final List<Spot> STALLS = List.of(new Spot("stall", -5, -17, 1, 5), new Spot("stall", 5, -17, 3, 5));
	private static final Spot SHRINE = new Spot("blossom_shrine", 0, 5, 0, 7);
	/** Behind the shrine, between the halls: the paddy, or a market village's square. */
	private static final Spot PADDY = new Spot("blossom_paddy", 0, 14, 0, Blossom.PADDY_WIDTH);
	private static final Spot SQUARE = new Spot("market", 0, 13, 0, 9);
	/** A temple village's second torii, close before the shrine, and the lanterns behind it. */
	private static final Spot INNER_TORII = new Spot("blossom_torii", 0, 1, 0, 7);
	private static final int[][] TEMPLE_LANTERNS = {{-4, 12}, {4, 12}};

	/**
	 * What a village is, by its ground: a temple village on high ground (a second torii before its shrine, more
	 * lanterns), a market village now and then on low ground (a market square where the paddy would be), else a
	 * hamlet (its paddy behind the shrine). All of them thatch, and all send out farmsteads.
	 */
	enum Kind {
		HAMLET, MARKET, TEMPLE
	}

	/** A village this far above the sea is a temple village; lower, this share are market villages. */
	static final int TEMPLE_ABOVE_SEA = 40;
	static final float MARKET_SHARE = 0.3F;
	/** Farmsteads: how many are tried for, how far from the bell (at least, plus up to), their ground's radius and the most it may rise and fall. */
	static final int FARMSTEADS = 2, FARMSTEAD_MIN = 44, FARMSTEAD_SPREAD = 16, FARMSTEAD_RADIUS = 13, FARMSTEAD_SLOPE = 5, FARMSTEAD_TRIES = 6;
	/** A farmstead in the frame of its own middle, its front toward the village: the paddy before the house. */
	private static final Spot FARM_HOUSE = new Spot("house", 0, 1, 0, 0);
	private static final Spot FARM_PADDY = new Spot("blossom_paddy", 0, -8, 0, Blossom.PADDY_WIDTH);
	/** The ramie row along the paddy's other side. */
	private static final Spot FARM_FIBRE = new Spot("blossom_fibre", -5, -8, 0, 1);
	/** The watch tower: how far out along the road from the torii (at least, plus up to), its ground's radius, and the most that may rise and fall. */
	static final int WATCH_MIN = 52, WATCH_SPREAD = 12, WATCH_RADIUS = 4, WATCH_SLOPE = 4;
	private static final Spot WATCH = new Spot("blossom_watch", 0, -2, 0, Blossom.WATCH_SIZE);
	/** The wayside shrine by a farmstead's paddy, facing the way to the village. */
	private static final Spot FARM_SHRINE = new Spot("blossom_wayside", 7, -5, 0, 3);

	static Kind kind(ServerLevel level, int floor, RandomSource random) {
		return floor - level.getSeaLevel() >= TEMPLE_ABOVE_SEA ? Kind.TEMPLE : random.nextFloat() < MARKET_SHARE ? Kind.MARKET : Kind.HAMLET;
	}
	private static final Spot TORII = new Spot("blossom_torii", 0, -18, 0, 7);
	/** How far out from the bell a torii stands: a village's, a town's. */
	static final int[] TORII_OUT = {18, 36};
	private static final int[][] LANTERNS = {{-3, -12}, {3, -12}, {-3, -3}, {3, -3}};
	/** The gravel roads: from the torii to the shrine, and across to each pair of houses (x0, z0, x1, z1). */
	private static final int[][] ROADS = {{-1, -20, 1, 4}, {-6, -9, 6, -7}, {-6, 3, 6, 5}};

	// ---- the Blossom town: the same land's capital, at the scale of the great towns ----
	/** A Blossom town's ground: its radius, the most it may rise and fall, and how high it is cleared. */
	static final int TOWN_RADIUS = 42, TOWN_SPREAD = 10, TOWN_CLEAR = 32;
	/** A site with no kingdom's seat this near (blocks) raises a town and its kingdom; nearer one, a village as ever. */
	static final int TOWN_REALM_SPACING = 900;
	/** Its buildings, in the bell's frame as a village's are: two rows of minka each side of the road, the halls at the outer corners. */
	private static final List<Spot> TOWN_HOUSES = List.of(new Spot("house", -4, -28, 1, 0), new Spot("house", 4, -28, 3, 0),
		new Spot("house", -4, -15, 1, 0), new Spot("house", 4, -15, 3, 0), new Spot("house", -4, 11, 1, 0), new Spot("house", 4, 11, 3, 0),
		new Spot("house", -18, -15, 1, 0), new Spot("house", 18, -15, 3, 0), new Spot("house", -18, -2, 1, 0), new Spot("house", 18, -2, 3, 0));
	private static final List<Spot> TOWN_HALLS = List.of(new Spot("butcher", -18, -28, 1, 7), new Spot("hunting_lodge", 18, -28, 3, 9),
		new Spot("fishery", -18, 11, 1, 9), new Spot("training_hall", 18, 11, 3, 9));
	private static final List<Spot> TOWN_STALLS = List.of(new Spot("stall", -5, -4, 1, 5), new Spot("stall", 5, -4, 3, 5),
		new Spot("stall", -5, 3, 1, 5), new Spot("stall", 5, 3, 3, 5));
	/**
	 * The castle's front (where its moat begins) lies this far from the bell, past the halls' row, and its keep's middle is on the
	 * road's line. It is built at the full size of the Ninja Castle build it takes after ({@link Blossom#CASTLE_WIDTH} x
	 * {@link Blossom#CASTLE_DEPTH}), so it has ground of its own: a second levelled circle, {@link #CASTLE_REACH} round the
	 * castle's middle (its far corners are 39 from it), cleared {@link #CASTLE_CLEAR} high, joined to the town's.
	 */
	static final int CASTLE_FRONT = 26, CASTLE_REACH = 42, CASTLE_CLEAR = 46;
	private static final Spot TOWN_KEEP = new Spot("blossom_tenshu", Blossom.CASTLE_WIDTH / 2 - Blossom.CASTLE_MIDDLE, CASTLE_FRONT, 0, Blossom.CASTLE_WIDTH);
	/** The castle's middle in the bell's frame: x across, z ahead. */
	private static final int CASTLE_CX = Blossom.CASTLE_WIDTH / 2 - Blossom.CASTLE_MIDDLE + (Blossom.CASTLE_WIDTH - 1) / 2 - Blossom.CASTLE_WIDTH / 2,
		CASTLE_CZ = CASTLE_FRONT + Blossom.CASTLE_DEPTH / 2;
	private static final Spot TOWN_SHRINE = new Spot("blossom_shrine", -30, 6, 0, 7);
	private static final Spot TOWN_TORII = new Spot("blossom_torii", 0, -36, 0, 7);
	private static final int[][] TOWN_LANTERNS = {{-3, -33}, {3, -33}, {-3, -21}, {3, -21}, {-3, -8}, {3, -8}, {-3, 7}, {3, 7}, {-3, 15}, {3, 15}, {-3, 23}, {3, 23}};
	/** The main road from the torii to the keep, the lanes between the rows, and an alley behind each inner row. */
	private static final int[][] TOWN_ROADS = {{-1, -38, 1, CASTLE_FRONT - 1}, {-17, -22, 17, -21}, {-17, -9, 17, -8}, {-17, 4, 17, 5}, {-17, -34, -16, 17},
		{16, -34, 17, 17}, {-4, -5, 4, 5}};

	/** Settlement id → the land its seat stands in (it never changes). */
	static final Map<Integer, Climate> CLIMATES = new HashMap<>();

	private BlossomVillages() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BlossomVillages::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CLIMATES.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % RISE_TICKS == 0 && level.getRandom().nextFloat() < RISE_CHANCE) {
			tryRise(level);
		}
		if (now % GUARD_TICKS == 7) {
			dressGuards(level);
		}
	}

	// ---- rising --------------------------------------------------------------------------------------------------------

	/** Looks round a player on Mohknee's dry land for a site, and raises a village there. */
	private static void tryRise(ServerLevel level) {
		// only on Mohknee, the blossom folk's own continent: the home continent's cherry groves are wild ones
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && dryLand(level, p.blockPosition())).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < SITE_TRIES; tries++) {
			ServerPlayer player = players.get(random.nextInt(players.size()));
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = SITE_MIN + random.nextInt(SITE_SPREAD);
			BlockPos at = player.blockPosition().offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
			if (!open(level, at)) {
				continue;
			}
			int floor = IllagerBuildings.floor(level, at, MAX_SPREAD, RADIUS);
			if (floor == Integer.MIN_VALUE) {
				continue;
			}
			// the torii faces the way the player came from
			Direction gate = Direction.getApproximateNearest(player.getX() - at.getX(), 0, player.getZ() - at.getZ());
			// with no kingdom in reach and room enough, the land's capital; else a village
			int wide = townSite(level, at) ? IllagerBuildings.floor(level, at, TOWN_SPREAD, TOWN_RADIUS) : Integer.MIN_VALUE;
			if (wide != Integer.MIN_VALUE) {
				// the castle's ground, beyond the town's, must be loaded and level enough as well
				BlockPos castle = new CampBuildings.Placer(at, gate, 0).at(CASTLE_CX, 0, CASTLE_CZ);
				int castleFloor = IllagerBuildings.floor(level, castle, TOWN_SPREAD, CASTLE_REACH);
				if (castleFloor == Integer.MIN_VALUE || Math.abs(castleFloor - wide) > TOWN_SPREAD) {
					wide = Integer.MIN_VALUE;
				}
			}
			if (wide != Integer.MIN_VALUE && foundTown(level, at, wide, gate) != null) {
				return;
			}
			found(level, at, floor, gate);
			return;
		}
	}

	/**
	 * {@code pos} is Mohknee's dry land: any of its biomes but sea, river and beach. Cherry groves are only an eighth of
	 * the land and mostly steep, and Mohknee has no village of the home continent's (MohkneeStructureMixin), so asking
	 * for cherry grove left the land almost empty; every settlement on Mohknee is Blossom by its place ({@code Palette.at}).
	 */
	private static boolean dryLand(ServerLevel level, BlockPos pos) {
		if (!com.jaymoskingdoms.seas.Mohknee.on(level, pos)) {
			return false;
		}
		var biome = level.getBiome(pos);
		return !biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) && !biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)
			&& !biome.is(net.minecraft.tags.BiomeTags.IS_BEACH);
	}

	/** {@code at} is free for a Blossom village: loaded, Mohknee's dry land all round, nobody's land, no settlement or bell near, out of sight. */
	private static boolean open(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (!level.isPositionEntityTicking(at) || !com.jaymoskingdoms.seas.Mohknee.on(level, at)) {
			return false;
		}
		for (BlockPos corner : new BlockPos[] {at, at.offset(-RADIUS, 0, -RADIUS), at.offset(RADIUS, 0, -RADIUS), at.offset(-RADIUS, 0, RADIUS),
			at.offset(RADIUS, 0, RADIUS)}) {
			if (!com.jaymoskingdoms.Loaded.made(level, corner) || !dryLand(level, corner) || Factions.at(server, level, corner) != null) {
				return false;
			}
		}
		for (Faction f : Factions.all(server)) {
			if (Raids.horizontal(f.seat(), at) < (double)SPACING * SPACING) {
				return false;
			}
		}
		if (Raids.playerNear(level, at, HIDE_RANGE)) {
			return false;
		}
		// by the water, on the mainland: never an island off the shore
		if (!waterNear(level, at) || com.jaymoskingdoms.seas.Offshore.island(level, at.getX(), at.getZ())) {
			return false;
		}
		return !bellNear(level, at);
	}

	/**
	 * A bell within {@link #BELL_CLEARANCE} of {@code at}, looked for only in the chunks that are loaded. The site is up to
	 * 120 blocks from a player, so a search over the whole clearance reached far past the loaded land, and the bells of
	 * chunks not loaded were read from disk on the server thread every try, which can wait past the watchdog while the
	 * worldgen threads are busy. Unloaded land is passed over: Mohknee's world villages are rare (MohkneeStructureMixin),
	 * and other settlements' seats are kept off by {@link #SPACING}.
	 */
	private static boolean bellNear(ServerLevel level, BlockPos at) {
		PoiManager pois = level.getPoiManager();
		double reach = (double)BELL_CLEARANCE * BELL_CLEARANCE;
		for (int cx = (at.getX() - BELL_CLEARANCE) >> 4; cx <= (at.getX() + BELL_CLEARANCE) >> 4; cx++) {
			for (int cz = (at.getZ() - BELL_CLEARANCE) >> 4; cz <= (at.getZ() + BELL_CLEARANCE) >> 4; cz++) {
				if (!com.jaymoskingdoms.Loaded.made(level, cx << 4, cz << 4)) {
					continue;
				}
				if (pois.getInChunk(holder -> holder.is(PoiTypes.MEETING), new net.minecraft.world.level.ChunkPos(cx, cz), PoiManager.Occupancy.ANY)
					.anyMatch(r -> r.getPos().distSqr(at) <= reach)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Water within {@link #WATER_RINGS} of {@code at}, by the ground's shape (its bed under the sea's level): nothing is loaded. */
	private static boolean waterNear(ServerLevel level, BlockPos at) {
		// (the Overworld's own ground in a One Dimension world: the level's generator reads the clouds, no water anywhere)
		Stacked.Ground ground = Stacked.overworldGround(level);
		net.minecraft.world.level.chunk.ChunkGenerator generator = ground.generator();
		net.minecraft.world.level.levelgen.RandomState state = ground.randomState();
		int sea = generator.getSeaLevel();
		for (int r : WATER_RINGS) {
			for (int i = 0; i < WATER_POINTS; i++) {
				double a = Math.PI * 2.0 * i / WATER_POINTS;
				int x = at.getX() + (int)Math.round(Math.cos(a) * r), z = at.getZ() + (int)Math.round(Math.sin(a) * r);
				if (generator.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, ground.heights(), state) < sea) {
					return true;
				}
			}
		}
		return false;
	}

	/** {@code at} (already {@link #open}) could hold a town: its whole ground loaded, and no kingdom's seat within {@link #TOWN_REALM_SPACING}. */
	private static boolean townSite(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX() - TOWN_RADIUS, at.getZ() - TOWN_RADIUS, at.getX() + TOWN_RADIUS, at.getZ() + TOWN_RADIUS)) {
			return false;
		}
		for (Faction f : Factions.all(level.getServer())) {
			if (!f.fallen() && f.type().isRealm() && Raids.horizontal(f.seat(), at) < (double)TOWN_REALM_SPACING * TOWN_REALM_SPACING) {
				return false;
			}
		}
		return true;
	}

	/**
	 * A Blossom town round {@code center} on {@code floor}, and its kingdom: a road from the torii through the bell plaza
	 * to a castle keep in the Blossom way ({@link Blossom#tenshu}), ten minka in two rows each side, four job halls, four
	 * stalls round the bell, a shrine beside the keep. The keep is the seat (a throne at the back of its great room, a
	 * panic room under it, archers' posts), the kingdom has a Blossom name and is manned like any other, and its builders
	 * grow the town from there. Null (and nothing built) never: the site was checked before.
	 */
	static @Nullable Faction foundTown(ServerLevel level, BlockPos center, int floor, Direction gate) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos bell = new BlockPos(center.getX(), floor, center.getZ());
		CampBuildings.Placer frame = new CampBuildings.Placer(bell, gate, 0);
		CampBuildings.level(level, bell, TOWN_RADIUS, TOWN_CLEAR);
		// the castle's own ground, widened past the town's to hold a keep at the full size of its model
		CampBuildings.level(level, frame.at(CASTLE_CX, 0, CASTLE_CZ), CASTLE_REACH, CASTLE_CLEAR);
		for (int[] road : TOWN_ROADS) {
			for (int x = road[0]; x <= road[2]; x++) {
				for (int z = road[1]; z <= road[3]; z++) {
					level.setBlock(frame.at(x, -1, z), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				level.setBlock(frame.at(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		level.setBlock(bell, Blocks.BELL.defaultBlockState(), Block.UPDATE_ALL);
		Faction kingdom = Factions.update(server, KingdomEvents.create(level, bell).id(), f -> f.withName(name(server, random)));
		if (kingdom == null) {
			return null;
		}
		int id = kingdom.id();
		CLIMATES.put(id, Climate.CHERRY);
		List<Works.Built> built = new ArrayList<>();
		// the keep first: it is the seat
		List<Works.Built> keepBuilt = new ArrayList<>();
		place(level, Blossom.tenshu(kit(level, kingdom, random)), TOWN_KEEP, bell, gate, keepBuilt);
		Works.Built tenshu = keepBuilt.getFirst();
		BoundingBox keepBox = BoundingBox.fromCorners(tenshu.min(), tenshu.max());
		place(level, Blossom.shrine(), TOWN_SHRINE, bell, gate, null);
		place(level, Blossom.torii(), TOWN_TORII, bell, gate, null);
		for (int[] lantern : TOWN_LANTERNS) {
			place(level, Blossom.stoneLantern(), new Spot("blossom_lantern", lantern[0], lantern[1], 0, 1), bell, gate, null);
		}
		List<BlockPos> homes = new ArrayList<>(), halls = new ArrayList<>();
		for (Spot s : TOWN_HOUSES) {
			Blueprint house = Blossom.minka(kit(level, kingdom, random));
			homes.add(place(level, house, new Spot(s.id(), s.x(), s.z(), s.turns(), house.width()), bell, gate, built));
		}
		for (Spot s : TOWN_HALLS) {
			Buildings.Kit k = kit(level, kingdom, random);
			Blueprint hall = switch (s.id()) {
				case "butcher" -> JobHalls.butcher(k);
				case "fishery" -> JobHalls.fishery(k);
				case "training_hall" -> JobHalls.trainingHall(k);
				default -> JobHalls.huntingLodge(k);
			};
			halls.add(place(level, hall, new Spot(s.id(), s.x(), s.z(), s.turns(), hall.width()), bell, gate, built));
		}
		for (Spot s : TOWN_STALLS) {
			place(level, stall(kit(level, kingdom, random), s == TOWN_STALLS.getFirst()), s.noodles(s == TOWN_STALLS.getFirst()), bell, gate, built);
		}
		Works.update(server, id, w -> {
			List<Works.Built> all = new ArrayList<>(w.built());
			all.addAll(built);
			return w.withBuilt(all);
		});
		// the seat in the keep's great room; without one (it couldn't be read) the kingdom's own castle beside the town
		Seats.Room room = Seats.court(level, new Seats.Building(keepBox, "blossom_tenshu"), bell);
		Castle.Keep keep;
		if (room != null) {
			keep = Seats.keep(level, kingdom, room, bell, true, true);
			Holds.guard(server, id, keepBox);
		} else {
			keep = Castle.build(level, kingdom, bell, Castle.Kind.KEEP);
		}
		Factions.putKeep(server, id, keep);
		KingdomEvents.man(level, Factions.get(server, id), keep);
		Storehouse.build(level, Factions.get(server, id));
		KingdomEvents.settle(level, Factions.get(server, id), null, bell);
		for (BlockPos home : homes) {
			for (int i = 0; i < PER_HOUSE; i++) {
				EntityTypes.VILLAGER.spawn(level, Construction.standable(level, home, 3), EntitySpawnReason.STRUCTURE);
			}
		}
		for (BlockPos hall : halls) {
			for (int i = 0; i < PER_HALL; i++) {
				EntityTypes.VILLAGER.spawn(level, Construction.standable(level, hall, 3), EntitySpawnReason.STRUCTURE);
			}
		}
		WalledTowns.front(server, id, gate);
		// (ck-3) it is of one of the two clans: its own realm, or sworn to the nearer
		BlossomClans.join(level, Factions.get(server, id));
		BlossomClans.Clan clan = BlossomClans.of(server, Factions.get(server, id));
		if (clan != null) {
			BlossomClans.standards(level, bell, clan);
		}
		com.jaymoskingdoms.blossomland.BlossomPlaces.dressVillage(level, Factions.get(server, id), bell, gate, random);
		JaymosKingdoms.LOGGER.info("A Blossom town, {}, rose at {}; its keep's throne at {}", kingdom.name(), bell, keep.throne());
		return Factions.get(server, id);
	}

	/** A new Blossom village round {@code center} on {@code floor}, its torii toward {@code gate}: built, named, peopled. */
	static Faction found(ServerLevel level, BlockPos center, int floor, Direction gate) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		BlockPos bell = new BlockPos(center.getX(), floor, center.getZ());
		CampBuildings.level(level, bell, RADIUS, CLEAR_HEIGHT);
		CampBuildings.Placer frame = new CampBuildings.Placer(bell, gate, 0);
		// the roads, then the bell on its stone
		for (int[] road : ROADS) {
			for (int x = road[0]; x <= road[2]; x++) {
				for (int z = road[1]; z <= road[3]; z++) {
					level.setBlock(frame.at(x, -1, z), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				level.setBlock(frame.at(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		level.setBlock(bell, Blocks.BELL.defaultBlockState(), Block.UPDATE_ALL);
		Faction village = Faction.create(Factions.nextId(server), FactionType.VILLAGE, name(server, random), COLOURS[random.nextInt(COLOURS.length)],
			bell, KingdomEvents.claim(server, bell, Villages.CLAIM_RADIUS));
		Factions.put(server, village);
		int id = village.id();
		// (ck-3) it swears to the nearest of the clans' realms, if any stands yet (else when one does: BlossomClans)
		if (Mohknee.on(level, bell)) {
			BlossomClans.swear(level, village);
		}
		// what's drawn the same every time, then what's drawn from the village's own kit
		place(level, Blossom.shrine(), SHRINE, bell, gate, null);
		place(level, Blossom.torii(), TORII, bell, gate, null);
		for (int[] lantern : LANTERNS) {
			place(level, Blossom.stoneLantern(), new Spot("blossom_lantern", lantern[0], lantern[1], 0, 1), bell, gate, null);
		}
		List<BlockPos> homes = new ArrayList<>(), halls = new ArrayList<>();
		List<Works.Built> built = new ArrayList<>();
		Kind kind = kind(level, floor, random);
		Blueprint paddy = Blossom.paddy();
		if (kind == Kind.MARKET) {
			place(level, Buildings.market(kit(level, village, random)), SQUARE, bell, gate, built);
		} else if (paddy != null) {
			place(level, paddy, PADDY, bell, gate, null);
		}
		if (kind == Kind.TEMPLE) {
			place(level, Blossom.torii(), INNER_TORII, bell, gate, null);
			for (int[] lantern : TEMPLE_LANTERNS) {
				place(level, Blossom.stoneLantern(), new Spot("blossom_lantern", lantern[0], lantern[1], 0, 1), bell, gate, null);
			}
		}
		farmsteads(level, village, bell, random, homes, built);
		watchTower(level, village, bell, gate, random);
		ruin(level, village, bell, random);
		PsithurismCompat.onsen(level, village, bell, random);
		com.jaymoskingdoms.blossomland.BlossomWilds.plantRound(level, bell, random);
		for (Spot s : HOUSES) {
			Blueprint house = Blossom.minka(kit(level, village, random));
			homes.add(place(level, house, new Spot(s.id(), s.x(), s.z(), s.turns(), house.width()), bell, gate, built));
		}
		for (Spot s : HALLS) {
			Buildings.Kit k = kit(level, village, random);
			halls.add(place(level, s.id().equals("butcher") ? JobHalls.butcher(k) : JobHalls.huntingLodge(k), s, bell, gate, built));
		}
		for (Spot s : STALLS) {
			place(level, stall(kit(level, village, random), s == STALLS.getFirst()), s.noodles(s == STALLS.getFirst()), bell, gate, built);
		}
		// counted among its buildings, so it grows from here (and its job halls are its jobs' workplaces)
		Works.update(server, id, w -> {
			List<Works.Built> all = new ArrayList<>(w.built());
			all.addAll(built);
			return w.withBuilt(all);
		});
		// its shed and builder crew, like any village's
		Storehouse.build(level, Factions.get(server, id));
		// its people: villagers in the houses and the halls, a golem by the bell
		for (BlockPos home : homes) {
			for (int i = 0; i < PER_HOUSE; i++) {
				EntityTypes.VILLAGER.spawn(level, Construction.standable(level, home, 3), EntitySpawnReason.STRUCTURE);
			}
		}
		for (BlockPos hall : halls) {
			for (int i = 0; i < PER_HALL; i++) {
				EntityTypes.VILLAGER.spawn(level, Construction.standable(level, hall, 3), EntitySpawnReason.STRUCTURE);
			}
		}
		for (int i = 0; i < GOLEMS; i++) {
			EntityTypes.IRON_GOLEM.spawn(level, Construction.standable(level, frame.at(0, 0, -6), 3), EntitySpawnReason.STRUCTURE);
		}
		Faction stored = Factions.get(server, id);
		if (stored != null) {
			Villages.chooseElder(level, stored);
		}
		CLIMATES.put(id, Climate.CHERRY);
		// (0.7.490) its torii is its front, for the walls it will raise
		WalledTowns.front(server, id, gate);
		com.jaymoskingdoms.blossomland.BlossomPlaces.dressVillage(level, stored != null ? stored : village, bell, gate, random);
		JaymosKingdoms.LOGGER.info("A Blossom village, {}, rose at {}", village.name(), bell);
		Faction out = Factions.get(server, id);
		return out != null ? out : village;
	}

	/**
	 * Outlying farmsteads: up to {@link #FARMSTEADS} round the village on ground that will take one (loaded, dry, level
	 * enough), each a minka facing the village with its paddy before it. Their houses are the village's ({@code built})
	 * and are peopled as its own are ({@code homes}).
	 */
	private static void farmsteads(ServerLevel level, Faction village, BlockPos bell, RandomSource random, List<BlockPos> homes, List<Works.Built> built) {
		int raised = 0;
		for (int tries = 0; tries < FARMSTEAD_TRIES && raised < FARMSTEADS; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = FARMSTEAD_MIN + random.nextInt(FARMSTEAD_SPREAD);
			BlockPos at = bell.offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
			int floor = IllagerBuildings.floor(level, at, FARMSTEAD_SLOPE, FARMSTEAD_RADIUS);
			if (floor == Integer.MIN_VALUE || Math.abs(floor - bell.getY()) > MAX_SPREAD * 2) {
				continue;
			}
			// on the village's own land or nobody's
			Faction owner = Factions.at(level.getServer(), level, at);
			if (owner != null && owner.id() != village.id()) {
				continue;
			}
			BlockPos middle = new BlockPos(at.getX(), floor, at.getZ());
			CampBuildings.level(level, middle, FARMSTEAD_RADIUS, CLEAR_HEIGHT);
			Direction toVillage = Direction.getApproximateNearest(bell.getX() - at.getX(), 0, bell.getZ() - at.getZ());
			Blueprint house = Blossom.minka(kit(level, village, random));
			homes.add(place(level, house, new Spot(FARM_HOUSE.id(), FARM_HOUSE.x(), FARM_HOUSE.z(), FARM_HOUSE.turns(), house.width()), middle, toVillage, built));
			Blueprint paddy = Blossom.paddy();
			place(level, paddy != null ? paddy : Buildings.farm(kit(level, village, random)), FARM_PADDY, middle, toVillage, paddy != null ? null : built);
			if (paddy != null) {
				place(level, Blossom.fibreRow(), FARM_FIBRE, middle, toVillage, null);
			}
			// its wayside shrine, kept to one of the eight
			Shrine.Dedication[] patrons = Shrine.Dedication.values();
			Shrine.Dedication patron = patrons[random.nextInt(patrons.length)];
			place(level, Blossom.wayside(Healing.SHRINE.defaultBlockState().setValue(Shrine.DEDICATION, patron)), FARM_SHRINE, middle, toVillage, null);
			raised++;
		}
	}

	/** A ruin: how often a new village has one near, how far from the bell (at least, plus up to), its ground's radius and the most it may rise and fall. */
	static final float RUIN_CHANCE = 0.5F;
	static final int RUIN_MIN = 72, RUIN_SPREAD = 24, RUIN_RADIUS = 8, RUIN_SLOPE = 5, RUIN_TRIES = 4;
	/** What is left in a ruin's tansu. */
	static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> RUIN_LOOT = net.minecraft.resources.ResourceKey.create(
		net.minecraft.core.registries.Registries.LOOT_TABLE, JaymosKingdoms.id("chests/blossom_ruin"));

	/**
	 * Now and then, an older house that did not last: a ruined minka out beyond the farmsteads on nobody's land, what its
	 * people left still in its tansu.
	 */
	private static void ruin(ServerLevel level, Faction village, BlockPos bell, RandomSource random) {
		if (random.nextFloat() >= RUIN_CHANCE) {
			return;
		}
		for (int tries = 0; tries < RUIN_TRIES; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = RUIN_MIN + random.nextInt(RUIN_SPREAD);
			BlockPos at = bell.offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
			int floor = IllagerBuildings.floor(level, at, RUIN_SLOPE, RUIN_RADIUS);
			Faction owner = Factions.at(level.getServer(), level, at);
			if (floor == Integer.MIN_VALUE || owner != null && owner.id() != village.id()) {
				continue;
			}
			BlockPos middle = new BlockPos(at.getX(), floor, at.getZ());
			Blueprint house = Blossom.ruin(kit(level, village, random), random);
			BlockPos inside = place(level, house, new Spot("blossom_ruin", 0, -house.depth() / 2, 0, house.width()), middle, Direction.NORTH, null);
			for (BlockPos p : BlockPos.betweenClosed(inside.offset(-RUIN_RADIUS, -2, -RUIN_RADIUS), inside.offset(RUIN_RADIUS, 2, RUIN_RADIUS))) {
				if (level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity store
					&& level.getBlockState(p).is(com.jaymoskingdoms.blossomland.BlossomFurnishings.TANSU)) {
					store.setLootTable(RUIN_LOOT, random.nextLong());
				}
			}
			return;
		}
	}

	/** A watch tower out along the way to the village's torii, if the ground there will take one (loaded, dry, level enough, nobody else's). */
	private static void watchTower(ServerLevel level, Faction village, BlockPos bell, Direction gate, RandomSource random) {
		int r = WATCH_MIN + random.nextInt(WATCH_SPREAD);
		BlockPos at = bell.relative(gate, r);
		int floor = IllagerBuildings.floor(level, at, WATCH_SLOPE, WATCH_RADIUS);
		Faction owner = Factions.at(level.getServer(), level, at);
		if (floor == Integer.MIN_VALUE || owner != null && owner.id() != village.id()) {
			return;
		}
		BlockPos middle = new BlockPos(at.getX(), floor, at.getZ());
		CampBuildings.level(level, middle, WATCH_RADIUS, CLEAR_HEIGHT);
		place(level, Blossom.watchTower(kit(level, village, random)), WATCH, middle, gate, null);
	}

	/** One building's kit from the village's own look, its materials and details rolled (never the plain design). */
	private static Buildings.Kit kit(ServerLevel level, Faction village, RandomSource random) {
		long variant = random.nextLong();
		return Buildings.Kit.of(level, village, variant == 0L ? 1L : variant, variant == 0L ? 1L : variant);
	}

	/**
	 * Places {@code blueprint} at once at {@code spot} (its y = 0, the floor laid in place of the ground, on the ground's
	 * top), turned to face its way, its blocks joining up as they go; added to {@code built} (unless null) as one of the
	 * village's buildings. Returns the middle of its floor.
	 */
	private static BlockPos place(ServerLevel level, Blueprint blueprint, Spot spot, BlockPos bell, Direction gate, @Nullable List<Works.Built> built) {
		CampBuildings.Placer frame = new CampBuildings.Placer(bell, gate, 0);
		Direction facing = gate;
		for (int i = 0; i < spot.turns(); i++) {
			facing = facing.getClockWise();
		}
		CampBuildings.Placer placer = new CampBuildings.Placer(frame.at(spot.x(), -1, spot.z()), facing, spot.width());
		for (Blueprint.Placement p : blueprint.blocks()) {
			level.setBlock(placer.at(p.offset()), placer.turn(p.state()), Block.UPDATE_ALL);
		}
		BlockPos a = placer.at(0, 0, 0), b = placer.at(blueprint.width() - 1, blueprint.height() - 1, blueprint.depth() - 1);
		// (its trade's blocks ours, as a builder-built hall's are: the butcher's smoker the butcher block and its hooks)
		TownFitting.built(level, spot.id(), new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
			new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())));
		if (built != null) {
			built.add(new Works.Built(spot.id(), new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ())),
				new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()))));
		}
		return placer.at(blueprint.width() / 2, 1, blueprint.depth() / 2);
	}

	/** (Wok & Bowl) A market stall, or the village's noodle stall (its first stall, where Kitchen is here). */
	private static Blueprint stall(Buildings.Kit k, boolean noodles) {
		return noodles ? Blossom.noodleStall(k) : Buildings.stall(k);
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

	// ---- the Blossom land's guards -----------------------------------------------------------------------------------------

	/** One guard in this many is a sworn man in the ronin harness; the rest are the levy. */
	static final int SWORN_ONE_IN = 3;

	/** {@code guard} is one of the lord's sworn men (the same guard always is, or never). */
	static boolean sworn(Entity guard) {
		return sworn(guard.getUUID().hashCode());
	}

	static boolean sworn(int hash) {
		return Math.floorMod(hash, SWORN_ONE_IN) == 0;
	}

	/**
	 * With MCA: every settlement among the cherry trees arms its MCA guards its own way. One in {@link #SWORN_ONE_IN}
	 * is a sworn man, half of them in the ronin harness in its colour and half in a samurai's armour in the lacquer nearest it; the rest are the levy, in straw hats with spears.
	 */
	private static void dressGuards(ServerLevel level) {
		if (!McaCompat.LOADED) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat()) || climate(level, f) != Climate.CHERRY) {
				continue;
			}
			hats(level, f);
			DyeColor colour = f.styleColor(server);
			BlossomClans.Clan clan = BlossomClans.of(server, f);
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(GUARD_RANGE),
				v -> v.isAlive() && !v.isBaby() && McaCompat.isGuard(v))) {
				if (clan != null) {
					// (ck-3) a clan's men in its lacquer, by rank
					BlossomClans.dress(level, f, v, clan);
				} else if (sworn(v)) {
					if (EasternWear.wearsSamurai(v) || Outfits.wearsRonin(v)) {
						continue;
					}
					if (EasternWear.wears(v.getUUID().hashCode())) {
						EasternWear.dress(v, colour);
					} else {
						Outfits.ronin(v, colour);
					}
				} else if (!v.getItemBySlot(EquipmentSlot.HEAD).is(com.jaymoskingdoms.blossomland.BlossomDress.STRAW_HAT)) {
					// the levy: a straw hat and a spear, no harness
					v.setItemSlot(EquipmentSlot.HEAD, new ItemStack(com.jaymoskingdoms.blossomland.BlossomDress.STRAW_HAT));
					v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
				}
			}
		}
	}

	/** On a farmer once their straw hat was put on them: one that was taken off since stays off. */
	private static final String HAT_TAG = "jaymoskingdoms.paddy_hat";

	/** The farmers of a settlement among the cherry trees wear straw hats in the fields (Andy's Mohknee pick mo-watch). */
	private static void hats(ServerLevel level, Faction f) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(GUARD_RANGE),
			v -> v.isAlive() && !v.isBaby() && farmer(v) && v.getItemBySlot(EquipmentSlot.HEAD).isEmpty())) {
			hat(v);
		}
	}

	private static boolean farmer(Villager v) {
		return net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().equals("farmer");
	}

	static void hat(Villager v) {
		if (v.addTag(HAT_TAG)) {
			v.setItemSlot(EquipmentSlot.HEAD, new ItemStack(com.jaymoskingdoms.blossomland.BlossomDress.STRAW_HAT));
			v.setDropChance(EquipmentSlot.HEAD, 0.0F);
		}
	}

	/** (0.7.490) {@code f} stands among the cherry trees: it walls itself in the Blossom way ({@link WalledTowns}). */
	public static boolean blossom(ServerLevel level, Faction f) {
		return climate(level, f) == Climate.CHERRY;
	}

	private static Climate climate(ServerLevel level, Faction f) {
		return CLIMATES.computeIfAbsent(f.id(), x -> Climate.at(level, f.seat()));
	}

	// ---- the command -------------------------------------------------------------------------------------------------------

	/** {@code /kingdom found blossom}: a Blossom village round you, its torii the way you face. */
	static int foundHere(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		ServerLevel level = Factions.level(c.getSource().getServer());
		if (player.level() != level) {
			c.getSource().sendFailure(Component.literal("Blossom villages are only in the Overworld"));
			return 0;
		}
		BlockPos at = player.blockPosition();
		Faction village = found(level, at, at.getY(), player.getDirection());
		c.getSource().sendSuccess(() -> Component.literal("Founded the Blossom village of " + village.name()), true);
		return 1;
	}

	/** {@code /kingdom found blossomtown}: a Blossom town and its kingdom round you, its torii behind you and its keep ahead. */
	static int foundTownHere(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		ServerLevel level = Factions.level(c.getSource().getServer());
		if (player.level() != level) {
			c.getSource().sendFailure(Component.literal("Blossom towns are only in the Overworld"));
			return 0;
		}
		BlockPos at = player.blockPosition();
		Faction town = foundTown(level, at, at.getY(), player.getDirection().getOpposite());
		if (town == null) {
			c.getSource().sendFailure(Component.literal("No Blossom town could be founded here"));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.literal("Founded the Blossom kingdom of " + town.name()), true);
		return 1;
	}
}
