package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick k1 (2026-12-22, after his clip of an outlaw camp shelling a city from a hill): "A realm at war,
 * or an outlaw band, now and then sets up a fortified siege camp within engine range of a walled city: stakes, tents,
 * engines and crews, shelling the wall until broken up. You can join either side, wreck the engines, or take the camp".
 * <ul>
 * <li><b>Outlaw bands</b>: now and then ({@link #CHANCE}, from {@link Camps}' spawn check) a band of road bandits pitches
 * a camp before a walled city ({@link CityWalls}) someone is about, out of their sight: its palisade, punji stakes and
 * tents ({@link BanditCamps#found}), {@link #OUT} blocks out from the wall, its gate toward it, and {@link #ENGINES}
 * mangonels inside the palisade worked by its bandits, throwing at whoever's on the wall in reach, else at the stretch
 * of wall before them, day after day. Engines aren't saved (as a war party's aren't): whenever the camp's ground is loaded
 * and nobody is near their spots, any it's lost are put back while it has the bandits to work them. One siege camp a city.</li>
 * <li><b>Broken up</b>: once its chief falls (the camp's cleared) or its band is gone, the camp's siege is over; its
 * engines stand unmanned for anyone to take ({@link SiegeTakeover}), and what its stones broke of the city's wall is its
 * builders' to mend ({@link CityMending}).</li>
 * <li><b>Sides</b>: for the city, wreck its engines (a player's blows break one, as any) or take the camp. With the band:
 * a siege camp takes in outlaws as a barbarian camp does ({@link Barbarians#spares}), and one it spares may take a turn at
 * one of its engines ({@link #mans}).</li>
 * <li><b>A realm at war</b>: a war party besieging a walled city pitches a camp where it camps between its waves
 * ({@link Sieges#begin}): a fire, three tents in its colour and a line of punji stakes before it toward the wall, struck
 * when its siege is over ({@link #fortify}, {@link #strike}).</li>
 * </ul>
 */
final class SiegeCamps {
	/** Each spawn check of {@link Camps}, the chance a band looks for a walled city to besiege. */
	static final float CHANCE = 0.03F;
	/** A player this near a walled city (blocks from its middle) is who a band rises near (out of their sight). */
	static final double NEAR_CITY = 224.0;
	/** The camp's fire stands this far out from the wall's inner face; its engines this much nearer the wall, this far to either side. */
	static final double OUT = CityWallPlan.BANK_OUT + 26.0, ENGINES_IN = 7.0, ENGINES_ASIDE = 5.0;
	static final int ENGINES = 2, CREW = 2;
	/** A site may stand up to this much further out than {@link #OUT}, the engines still in reach of the wall walk. */
	static final int OUT_MORE = 6;
	/** Spokes tried round a city for a site. */
	static final int TRIES = 8;
	/** How often the camps are looked at (ticks); nobody this near an engine's spot when it's put back. */
	static final int STEP = 100;
	static final double UNSEEN = 48.0;
	/** Its bandits this near its fire are who work its engines. */
	static final double MUSTER = 40.0;
	/** At most this many broken blocks of the wall are kept for its builders. */
	static final int BROKEN_MOST = 2000;
	/** A war party's camp: its stakes this far out from its fire toward the wall, this wide. */
	static final int STAKES_OUT = 6, STAKES_HALF = 6, TENTS_OUT = 4;

	/** A band's siege camp: its camp's id, the city it besieges, the spoke it faces, and what its stones broke there. */
	record Siege(int camp, int city, int spoke, Map<String, BlockState> broken) {
		static final Codec<Siege> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Siege::camp),
				Codec.INT.fieldOf("city").forGetter(Siege::city),
				Codec.INT.fieldOf("spoke").forGetter(Siege::spoke),
				Codec.unboundedMap(Codec.STRING, BlockState.CODEC).optionalFieldOf("broken", Map.of()).forGetter(Siege::broken))
			.apply(i, Siege::new));
	}

	/** On the Overworld (Factions' level), by camp id. */
	static final AttachmentType<Map<String, Siege>> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("siege_camps"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Siege.CODEC)));

	/** Each camp's engines in the world now, and their crews (in memory: engines aren't saved). */
	private static final Map<Integer, List<UUID>> ENGINES_UP = new HashMap<>();
	private static final Set<UUID> CREWS = new HashSet<>();
	private static final Map<UUID, List<UUID>> CREW_OF = new HashMap<>();

	private SiegeCamps() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % STEP == 0) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ENGINES_UP.clear();
			CREW_OF.clear();
			PITCHED.clear();
			CREWS.clear();
		});
	}

	private static Map<String, Siege> book(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BOOK, Map.of());
	}

	private static void put(MinecraftServer server, @Nullable Siege siege, int camp) {
		Map<String, Siege> book = new HashMap<>(book(server));
		if (siege == null) {
			book.remove(Integer.toString(camp));
		} else {
			book.put(Integer.toString(camp), siege);
		}
		Factions.level(server).setAttached(BOOK, book);
	}

	/** {@code camp} is a band's siege camp before a walled city. */
	static boolean is(MinecraftServer server, int camp) {
		return book(server).containsKey(Integer.toString(camp));
	}

	/** The siege camp before {@code city}'s wall, or null. */
	private static @Nullable Siege against(MinecraftServer server, int city) {
		for (Siege s : book(server).values()) {
			if (s.city() == city) {
				return s;
			}
		}
		return null;
	}

	// ---- a band pitches before a city ------------------------------------------------------------------------------------

	/** Now and then, a band pitches before a walled city someone is about (from {@link Camps}' spawn check). */
	static boolean trySpawn(MinecraftServer server, ServerLevel level) {
		RandomSource random = level.getRandom();
		if (level.getDifficulty() == Difficulty.PEACEFUL || random.nextFloat() >= CHANCE) {
			return false;
		}
		List<Faction> cities = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.type() != FactionType.BARBARIAN && Loaded.made(level, f.seat()) && Sieges.of(f.id()) == null && against(server, f.id()) == null
				&& Raids.playerNear(level, f.seat(), NEAR_CITY) && CityGates.wall(level, f) != null) {
				cities.add(f);
			}
		}
		if (cities.isEmpty()) {
			return false;
		}
		Faction city = cities.get(random.nextInt(cities.size()));
		CityWalls.Wall wall = CityGates.wall(level, city);
		if (wall == null) {
			return false;
		}
		CityWallPlan plan = wall.plan;
		for (int tries = 0; tries < TRIES; tries++) {
			int spoke = random.nextInt(CityWallPlan.SPOKES);
			double[] xz = plan.out(spoke, OUT + random.nextInt(OUT_MORE + 1));
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(xz[0], 0, xz[1]));
			if (!site(server, level, city, plan, at)) {
				continue;
			}
			int floor = CampBuildings.floor(level, at, Camps.MAX_SPREAD);
			if (floor == Integer.MIN_VALUE) {
				continue;
			}
			double a = CityWallPlan.angle(spoke);
			Direction gate = Direction.getApproximateNearest(-Math.cos(a), 0, -Math.sin(a));
			Faction camp = BanditCamps.found(level, at, floor, gate);
			put(server, new Siege(camp.id(), city.id(), spoke, Map.of()), camp.id());
			JaymosKingdoms.LOGGER.info("A band, {}, pitched a siege camp before {} at {}", camp.name(), city.name(), at);
			return true;
		}
		return false;
	}

	/**
	 * Whether a band may pitch at {@code at} before {@code city}: its ground made, nobody's land but the city's, wild
	 * (nothing anyone built or tilled where it would clear, and clear of the wall's ditch and bank), no camp near, out of sight.
	 */
	private static boolean site(MinecraftServer server, ServerLevel level, Faction city, CityWallPlan plan, BlockPos at) {
		if (!level.isPositionEntityTicking(at) || !level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) {
			return false;
		}
		int reach = CampBuildings.CLEAR_RADIUS;
		for (BlockPos corner : new BlockPos[] {at, at.offset(-reach, 0, -reach), at.offset(reach, 0, -reach), at.offset(-reach, 0, reach),
			at.offset(reach, 0, reach)}) {
			Faction there = Factions.at(server, level, corner);
			if (there != null && there.id() != city.id() || !Loaded.made(level, corner)) {
				return false;
			}
		}
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < Camps.CAMP_SPACING * Camps.CAMP_SPACING) {
				return false;
			}
		}
		if (Raids.playerNear(level, at, Camps.HIDE_RANGE)) {
			return false;
		}
		for (int dx = -reach; dx <= reach; dx += 3) {
			for (int dz = -reach; dz <= reach; dz += 3) {
				if (dx * dx + dz * dz > reach * reach) {
					continue;
				}
				int x = at.getX() + dx, z = at.getZ() + dz;
				if (plan.offset(x, z) < CityWallPlan.BANK_OUT + 2.0) {
					return false;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				if (built(level.getBlockState(top.below())) || built(level.getBlockState(top))) {
					return false;
				}
			}
		}
		return true;
	}

	/** {@code state} is something someone built or tilled (a field, a road, a house, a fence), not the wild. */
	private static boolean built(BlockState state) {
		return state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) || state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS)
			|| state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCES) || state.is(BlockTags.WOOL)
			|| state.is(BlockTags.BEDS) || state.is(BlockTags.DOORS) || state.is(BlockTags.CROPS) || state.is(Blocks.COBBLESTONE)
			|| state.is(Blocks.STONE_BRICKS) || state.is(Blocks.BRICKS) || state.is(Blocks.GLASS) || state.is(Blocks.HAY_BLOCK)
			|| state.is(Blocks.CHEST) || state.is(Blocks.TORCH) || state.is(Blocks.LANTERN) || state.is(Blocks.CAMPFIRE);
	}

	// ---- the camp at its work ----------------------------------------------------------------------------------------

	private static void tick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		for (Siege s : List.copyOf(book(server).values())) {
			Faction camp = Factions.get(server, s.camp());
			Faction city = Factions.get(server, s.city());
			Camps.CampData data = Camps.data(server, s.camp());
			if (camp == null || camp.fallen() || data == null || data.clearedAt() >= 0 || city == null || city.fallen()) {
				end(level, s, city);
				continue;
			}
			if (!Loaded.made(level, camp.seat())) {
				continue;
			}
			CityWalls.Wall wall = CityGates.wall(level, city);
			if (wall == null) {
				continue;
			}
			man(level, s, camp, wall.plan);
		}
	}

	/** {@code s}'s engines up and crewed, while it has the bandits to work them. */
	private static void man(ServerLevel level, Siege s, Faction camp, CityWallPlan plan) {
		List<UUID> up = ENGINES_UP.computeIfAbsent(s.camp(), id -> new ArrayList<>());
		up.removeIf(id -> {
			if (level.getEntity(id) instanceof Mangonel m && m.isAlive()) {
				return false;
			}
			// (wrecked, taken or gone: its crew are free again)
			release(CREW_OF.remove(id));
			return true;
		});
		int[] walk = plan.walkAt(s.spoke());
		BlockPos aim = new BlockPos(walk[0], walk[1], walk[2]);
		List<PathfinderMob> free = new ArrayList<>();
		for (UUID id : camp.members().keySet()) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive() && !Downed.isDowned(m) && !CREWS.contains(id)
				&& m.distanceToSqr(Vec3.atBottomCenterOf(camp.seat())) < MUSTER * MUSTER && camp.leader().map(l -> !l.equals(id)).orElse(true)) {
				free.add(m);
			}
		}
		for (UUID id : up) {
			if (!(level.getEntity(id) instanceof Mangonel m)) {
				continue;
			}
			m.haul.crew.removeIf(c -> {
				if (level.getEntity(c) instanceof PathfinderMob p && p.isAlive() && !Downed.isDowned(p)) {
					return false;
				}
				CREWS.remove(c);
				SiegeTrain.release(c);
				return true;
			});
			while (m.haul.crew.size() < CREW && !free.isEmpty()) {
				enlist(m, free.removeLast());
			}
			List<PathfinderMob> crew = m.haul.crew(level);
			if (!crew.isEmpty()) {
				m.seat = aim;
				SiegeTrain.work(m, crew);
			}
		}
		for (int i = up.size(); i < ENGINES && free.size() >= CREW; i++) {
			BlockPos spot = spot(level, s, camp, i);
			if (spot == null || level.getNearestPlayer(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, UNSEEN, false) != null) {
				continue;
			}
			Mangonel m = new Mangonel(Mangonel.TYPE, level);
			double dx = aim.getX() - spot.getX(), dz = aim.getZ() - spot.getZ();
			m.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, (float)(Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG), 0.0F);
			level.addFreshEntity(m);
			for (int n = 0; n < CREW; n++) {
				enlist(m, free.removeLast());
			}
			m.seat = aim;
			SiegeTrain.work(m, m.haul.crew(level));
			up.add(m.getUUID());
		}
	}

	private static void enlist(Mangonel m, PathfinderMob hand) {
		SiegeTrain.crewField(m.haul, hand);
		CREWS.add(hand.getUUID());
		CREW_OF.computeIfAbsent(m.getUUID(), id -> new ArrayList<>()).add(hand.getUUID());
	}

	private static void release(@Nullable List<UUID> crew) {
		if (crew != null) {
			for (UUID c : crew) {
				CREWS.remove(c);
				SiegeTrain.release(c);
			}
		}
	}

	/**
	 * Where {@code s}'s engine {@code i} stands: inside its palisade, between its fire and the wall, to one side or the
	 * other, on its levelled ground (not on a tent, its loot pile or a bench), or null if there's no such spot.
	 */
	private static @Nullable BlockPos spot(ServerLevel level, Siege s, Faction camp, int i) {
		double a = CityWallPlan.angle(s.spoke());
		// (toward the wall is -cos, -sin of the spoke: the camp stands out along it)
		double tx = -Math.cos(a), tz = -Math.sin(a), sx = -tz, sz = tx;
		BlockPos fire = camp.seat();
		int sign = i % 2 == 0 ? 1 : -1;
		for (double in = ENGINES_IN; in <= ENGINES_IN + 3.0; in += 1.0) {
			for (double aside = ENGINES_ASIDE; aside <= ENGINES_ASIDE + 5.0; aside += 1.0) {
				BlockPos column = BlockPos.containing(fire.getX() + 0.5 + tx * in + sx * aside * sign, 0, fire.getZ() + 0.5 + tz * in + sz * aside * sign);
				if (!Loaded.made(level, column)) {
					return null;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (Math.abs(top.getY() - fire.getY()) <= 1 && level.getFluidState(top).isEmpty() && level.getFluidState(top.below()).isEmpty()
					&& level.getBlockState(top.above()).isAir() && level.getBlockState(top.above(2)).isAir()
					&& level.getEntitiesOfClass(Mangonel.class, new AABB(top).inflate(2.5)).isEmpty()) {
					return top;
				}
			}
		}
		return null;
	}

	/** {@code s}'s siege broken up: its engines left unmanned, the wall it broke its city's builders' to mend. */
	private static void end(ServerLevel level, Siege s, @Nullable Faction city) {
		MinecraftServer server = level.getServer();
		List<UUID> up = ENGINES_UP.remove(s.camp());
		if (up != null) {
			for (UUID id : up) {
				release(CREW_OF.remove(id));
				if (level.getEntity(id) instanceof Mangonel m) {
					// (left standing, unmanned: anyone's to take)
					m.haul.crew.clear();
					m.seat = null;
				}
			}
		}
		CityWalls.Wall wall = city == null ? null : CityGates.wall(level, city);
		if (city != null && !city.fallen() && wall != null && !s.broken().isEmpty()) {
			Map<Long, BlockState> broken = new HashMap<>();
			s.broken().forEach((k, v) -> {
				try {
					broken.put(Long.parseLong(k), v);
				} catch (NumberFormatException ex) {
					// (a bad line in the books: skipped)
				}
			});
			CityMending.after(level, city, wall.plan, s.spoke(), broken, List.of());
		}
		put(server, null, s.camp());
	}

	/** (Bombardment, from {@link Sieges#broken}) {@code state} at {@code pos} broken: kept if it was the wall of a city a band besieges. */
	static void broken(ServerLevel level, BlockPos pos, BlockState state) {
		MinecraftServer server = level.getServer();
		Map<String, Siege> book = book(server);
		if (book.isEmpty() || state.isAir()) {
			return;
		}
		for (Siege s : book.values()) {
			Faction city = Factions.get(server, s.city());
			if (city == null || s.broken().size() >= BROKEN_MOST || !CitySieges.wallOf(level, city, pos) || s.broken().containsKey(Long.toString(pos.asLong()))) {
				continue;
			}
			Map<String, BlockState> more = new HashMap<>(s.broken());
			more.put(Long.toString(pos.asLong()), state);
			put(server, new Siege(s.camp(), s.city(), s.spoke(), more), s.camp());
			return;
		}
	}

	/** (pick k1, {@link SiegeTakeover}) {@code player}, whom a band's siege camp spares, may take a turn at one of its engines. */
	static boolean mans(ServerLevel level, Haul haul, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		for (Map.Entry<Integer, List<UUID>> e : ENGINES_UP.entrySet()) {
			for (UUID id : e.getValue()) {
				Entity engine = level.getEntity(id);
				if (engine instanceof Mangonel m && m.haul == haul) {
					return is(server, e.getKey()) && Barbarians.spares(player, e.getKey());
				}
			}
		}
		return false;
	}

	// ---- a war party's camp --------------------------------------------------------------------------------------------

	/** What each war party's camp before a walled city set up, to be taken down when its siege is over (in memory). */
	private static final Map<WarParties.Party, Map<Long, BlockState>> PITCHED = new java.util.IdentityHashMap<>();

	/**
	 * (pick k1) A war party camps at {@code fire} before a walled city, the wall toward {@code toward}: a fire, three tents
	 * of its realm's colour (wool over a fence pole) beside and behind it, and a line of punji stakes before it toward the wall, with a
	 * way through in the middle. Nothing is levelled or knocked down: each piece goes only where there's air over firm ground.
	 */
	static void fortify(ServerLevel level, WarParties.Party party, Faction from, BlockPos fire, BlockPos toward) {
		if (PITCHED.containsKey(party) || !Loaded.made(level, fire.offset(-TENTS_OUT - 2, 0, -TENTS_OUT - 2), fire.offset(TENTS_OUT + 2, 0, TENTS_OUT + 2))
			|| !Loaded.made(level, fire, toward)) {
			return;
		}
		Map<Long, BlockState> pitched = new HashMap<>();
		Direction front = Direction.getApproximateNearest(toward.getX() - fire.getX(), 0, toward.getZ() - fire.getZ());
		Direction along = front.getClockWise();
		BlockState wool = Blocks.WOOL.pick(from.color()).defaultBlockState();
		set(level, pitched, ground(level, fire), Blocks.CAMPFIRE.defaultBlockState());
		// (tents beside and behind the fire: two deep, a pole under a ridge of the realm's wool, its sides sloping to the ground)
		for (Direction side : new Direction[] {along, along.getOpposite(), front.getOpposite()}) {
			Direction ridge = side.getClockWise();
			for (int deep = 0; deep < 2; deep++) {
				BlockPos mid = ground(level, fire.relative(side, TENTS_OUT + deep));
				if (mid == null) {
					continue;
				}
				set(level, pitched, mid, Blocks.SPRUCE_FENCE.defaultBlockState());
				set(level, pitched, mid.above(), wool);
				for (int k = -1; k <= 1; k += 2) {
					set(level, pitched, ground(level, mid.relative(ridge, k)), wool);
				}
			}
		}
		// (the stakes before it, toward the wall)
		BlockPos line = fire.relative(front, STAKES_OUT);
		for (int k = -STAKES_HALF; k <= STAKES_HALF; k++) {
			if (Math.abs(k) <= 1) {
				continue;
			}
			BlockPos at = ground(level, line.relative(along, k));
			if (at != null) {
				set(level, pitched, at, com.jaymoskingdoms.creatures.Creatures.PUNJI.defaultBlockState());
			}
		}
		PITCHED.put(party, pitched);
	}

	/** The air block over firm ground at {@code column}, or null. */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos column) {
		if (!Loaded.made(level, column)) {
			return null;
		}
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		return level.getBlockState(at).isAir() && level.getFluidState(at).isEmpty()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP) ? at : null;
	}

	private static void set(ServerLevel level, Map<Long, BlockState> pitched, @Nullable BlockPos at, BlockState state) {
		if (at != null && level.getBlockState(at).isAir() && !pitched.containsKey(at.asLong())) {
			level.setBlock(at, state, net.minecraft.world.level.block.Block.UPDATE_ALL);
			pitched.put(at.asLong(), state);
		}
	}

	/** (from {@link Sieges#end}) {@code party}'s siege is over: its camp struck, what of it still stands as it was put up. */
	static void strike(ServerLevel level, WarParties.Party party) {
		Map<Long, BlockState> pitched = PITCHED.remove(party);
		if (pitched == null) {
			return;
		}
		pitched.forEach((key, state) -> {
			BlockPos at = BlockPos.of(key);
			if (level.isLoaded(at) && level.getBlockState(at).is(state.getBlock())) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
			}
		});
	}
}
