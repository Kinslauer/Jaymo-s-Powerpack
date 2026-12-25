package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A walled city in use (Andy's walled-city picks d4 and g1, 2026-12-22): the wall the world raised round it
 * ({@link CityWalls}) is kept and manned by its realm.
 * <ul>
 * <li><b>Gates</b>: open by day, shut at dusk and the moment a siege of the city starts. Shut, the portcullis is down at the
 * passage's outer end and the heavy doors are closed behind it; the guard in the guard room over the gate works them (its
 * chains and the doors are heard). By night a lone traveller on foot is let through: the guards open for a player at the
 * gate, and shut again behind them. Never while the city is besieged.</li>
 * <li><b>The wall manned</b>: every tower's roof is one of the realm's archers' posts ({@link WalledTowns#post}), so it
 * takes on archers to man them ({@link WallArchers}, {@link GuardBeats}) and a prosperous realm sets its bolt throwers up
 * there ({@link WallEngines}). Each gate's guard room is a post one of its guards keeps, and some of its guards walk the
 * wall walk as the watch ({@link GuardBeats}).</li>
 * <li><b>The engine yard</b>: a wealthy realm keeps a trebuchet in a yard behind the wall, near a gate, with an archer to
 * work it. While the city is besieged it throws at the enemy's engines outside the wall ({@link #enemyEngine}); it goes
 * if the realm grows poorer.</li>
 * <li><b>Under siege</b> ({@link CitySieges}): a gate the besiegers' men inside the wall have thrown open stands open
 * while the siege lasts ({@link #force}), and one whose portcullis or doors the ram brought down stands open
 * ({@link #broken}) until the realm's builders mend it ({@link CityMending}).</li>
 * <li><b>Posterns</b> (pick g2): each small door out through a tower's foot is barred with planks, opened only while the
 * city's men sally out through it and come back ({@link CitySallies}).</li>
 * <li><b>Shut to an enemy</b> (pick s5): while a player at war with the realm is about the city, its gates stay shut and
 * nobody is let through by night: they must get through the wall.</li>
 * </ul>
 */
final class CityGates {
	/** How often the walled cities' gates are looked at (ticks), and how often their yards and posts are. */
	static final int CHECK = 20, YARD_CHECK = 1200;
	/** A player this near a shut gate's passage (blocks) is let through by night, and it shuts again this long after (ticks). */
	static final double LET_IN = 5.0;
	static final int LET_IN_FOR = 160;
	/** The yard's trebuchet stands this far in from the wall, beside a gate (spokes round from it), on this level a square. */
	static final int YARD_IN = 13, YARD_BESIDE = 16, YARD_HALF = 2, YARD_ROOM = 7;
	/** How far round a besieged city's trebuchet looks for the enemy's engines (blocks). */
	static final double ENGINE_REACH = 96.0;
	/** A player at war with the realm this far out past the wall's mean ring (blocks) keeps its gates shut. */
	static final double ENEMY_NEAR = 48.0;

	/** Each walled city's wall, as last found (by settlement, with the seat it was found for). */
	private record Found(long seat, CityWalls.Wall wall) {
	}

	private static final Map<Integer, Found> WALLS = new HashMap<>();
	/** Each gate as it stands, shut or not (by its portcullis's foot); until when a gate stays open for a traveller (game time). */
	private static final Map<Long, Boolean> SHUT = new HashMap<>();
	private static final Map<Long, Long> HELD_OPEN = new HashMap<>();
	/** Settlements whose tower posts have been given their keep since the server started (seat by settlement). */
	private static final Map<Integer, Long> MANNED = new HashMap<>();
	/**
	 * (walled-city picks s1, s2) Gates a besieging party's men inside the wall have thrown open, held open while its siege
	 * lasts; and gates whose portcullis or doors a siege broke, standing open (by their portcullis's foot).
	 */
	private static final Set<Long> FORCED = new HashSet<>(), BROKEN = new HashSet<>();
	/** Posterns opened for a sally (by their door's foot), and whether each was last barred. */
	private static final Set<Long> SALLYING = new HashSet<>();
	private static final Map<Long, Boolean> BARRED = new HashMap<>();

	private CityGates() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			long now = level.getGameTime();
			if (now % CHECK == 0) {
				tick(server, level, now);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WALLS.clear();
			SHUT.clear();
			HELD_OPEN.clear();
			MANNED.clear();
			FORCED.clear();
			BROKEN.clear();
			SALLYING.clear();
			BARRED.clear();
		});
	}

	/** The wall round settlement {@code f}'s seat, if one rings it and its seat is loaded. */
	static CityWalls.@Nullable Wall wall(ServerLevel level, Faction f) {
		long seat = f.seat().asLong();
		Found found = WALLS.get(f.id());
		if (found != null && found.seat() == seat) {
			return found.wall();
		}
		if (!CityWalls.ringed(level, f)) {
			return null;
		}
		CityWalls.Wall wall = CityWalls.wallAround(level, f.seat());
		if (wall != null) {
			WALLS.put(f.id(), new Found(seat, wall));
		}
		return wall;
	}

	private static void tick(MinecraftServer server, ServerLevel level, long now) {
		boolean night = !Royals.daytime(level);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !Loaded.made(level, f.seat())) {
				continue;
			}
			CityWalls.Wall wall = wall(level, f);
			if (wall == null) {
				continue;
			}
			boolean besieged = Sieges.of(f.id()) != null || enemyNear(level, f, wall.plan);
			for (int g = 0; g < wall.plan.gateCount(); g++) {
				gate(level, wall, g, night || besieged, besieged, now);
			}
			for (int p = 0; p < wall.plan.posternCount(); p++) {
				postern(level, wall, p);
			}
			if ((now + f.id() * 37L) % YARD_CHECK == 0) {
				man(level, f, wall);
				yard(level, f, wall);
			}
		}
	}

	// ---- the gates ----------------------------------------------------------------------------------------------------

	/** Gate {@code g} shut or opened to {@code shut}, unless a traveller is being let through (never while besieged). */
	private static void gate(ServerLevel level, CityWalls.Wall wall, int g, boolean shut, boolean besieged, long now) {
		CityWallPlan plan = wall.plan;
		int[] bars = plan.gateLeaf(g, false), doors = plan.gateLeaf(g, true);
		BlockPos foot = new BlockPos(bars[0], bars[1], bars[2]);
		if (!Loaded.made(level, new BlockPos(bars[0], 0, bars[2]), new BlockPos(doors[doors.length - 3], 0, doors[doors.length - 1]))) {
			return;
		}
		long key = foot.asLong();
		if (FORCED.contains(key) || BROKEN.contains(key)) {
			// (thrown open by the enemy inside, or broken: it stands open)
			shut = false;
			besieged = true;
		}
		if (shut && !besieged) {
			// (a lone traveller at the gate by night is let through)
			Long held = HELD_OPEN.get(key);
			if (traveller(level, plan, g)) {
				HELD_OPEN.put(key, now + LET_IN_FOR);
				shut = false;
			} else if (held != null && now < held) {
				shut = false;
			} else {
				HELD_OPEN.remove(key);
			}
		} else {
			HELD_OPEN.remove(key);
		}
		Boolean was = SHUT.get(key);
		if (was == null) {
			was = level.getBlockState(foot).is(Blocks.IRON_BARS);
			SHUT.put(key, was);
		}
		if (was == shut) {
			return;
		}
		SHUT.put(key, shut);
		Direction across = CityWalls.FACINGS[(plan.gateOut(g) + 1) % 4];
		boolean alongX = across.getAxis() == Direction.Axis.X;
		BlockState portcullis = Blocks.IRON_BARS.defaultBlockState().setValue(CrossCollisionBlock.EAST, alongX)
			.setValue(CrossCollisionBlock.WEST, alongX).setValue(CrossCollisionBlock.NORTH, !alongX).setValue(CrossCollisionBlock.SOUTH, !alongX);
		BlockState leaf = CityWalls.PALETTES.get(Math.max(0, Math.min(CityWalls.PALETTES.size() - 1, wall.palette))).planks();
		set(level, bars, shut ? portcullis : null, Blocks.IRON_BARS);
		set(level, doors, shut ? leaf : null, leaf.getBlock());
		int[] room = plan.guardRoom(g);
		level.playSound(null, room[0] + 0.5, room[1], room[2] + 0.5, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.2F, 0.6F);
		level.playSound(null, foot.getX() + 0.5, foot.getY() + 2, foot.getZ() + 0.5, shut ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN,
			SoundSource.BLOCKS, 1.0F, 0.5F);
		level.playSound(null, doors[6] + 0.5, doors[7], doors[8] + 0.5, shut ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_OPEN,
			SoundSource.BLOCKS, 1.0F, 0.6F);
	}

	/** Postern {@code p} barred, or opened for a sally ({@link #sally}). */
	private static void postern(ServerLevel level, CityWalls.Wall wall, int p) {
		int[] leaf = wall.plan.posternLeaf(p);
		BlockPos foot = new BlockPos(leaf[0], leaf[1], leaf[2]);
		if (!Loaded.made(level, foot)) {
			return;
		}
		long key = foot.asLong();
		boolean barred = !SALLYING.contains(key);
		BlockState planks = CityWalls.PALETTES.get(Math.max(0, Math.min(CityWalls.PALETTES.size() - 1, wall.palette))).planks();
		Boolean was = BARRED.get(key);
		if (was == null) {
			was = level.getBlockState(foot).is(planks.getBlock());
			BARRED.put(key, was);
		}
		if (was == barred) {
			return;
		}
		BARRED.put(key, barred);
		set(level, leaf, barred ? planks : null, planks.getBlock());
		level.playSound(null, foot, barred ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.7F);
	}

	/** (walled-city pick g2) Postern {@code p} of {@code f}'s city opened for a sally ({@code open}), or barred again. */
	static void sally(ServerLevel level, Faction f, int p, boolean open) {
		CityWalls.Wall wall = wall(level, f);
		if (wall == null || p < 0 || p >= wall.plan.posternCount()) {
			return;
		}
		int[] leaf = wall.plan.posternLeaf(p);
		long key = BlockPos.asLong(leaf[0], leaf[1], leaf[2]);
		if (open) {
			SALLYING.add(key);
		} else {
			SALLYING.remove(key);
		}
		postern(level, wall, p);
	}

	/** (pick s5) A player at war with realm {@code f} about its city: its gates stay shut against them. */
	private static boolean enemyNear(ServerLevel level, Faction f, CityWallPlan plan) {
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			if (plan.offset(p.getBlockX(), p.getBlockZ()) < ENEMY_NEAR && Wars.enemy(p, f)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Fills a leaf's blocks with {@code to}, or clears them ({@code to} null) where they still hold {@code was}'s block: whatever
	 * else stands there (a body, a cart, a block someone put) is left be, and a shut leaf won't close on a living thing.
	 */
	private static void set(ServerLevel level, int[] leaf, @Nullable BlockState to, Block was) {
		for (int i = 0; i < leaf.length; i += 3) {
			BlockPos p = new BlockPos(leaf[i], leaf[i + 1], leaf[i + 2]);
			BlockState here = level.getBlockState(p);
			if (to == null) {
				if (here.is(was)) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			} else if (here.isAir() && level.getEntities((Entity)null, new AABB(p)).stream().noneMatch(Entity::isAlive)) {
				level.setBlock(p, to, Block.UPDATE_ALL);
			}
		}
	}

	/** A player on foot at gate {@code g}'s passage, inside or out. */
	private static boolean traveller(ServerLevel level, CityWallPlan plan, int g) {
		int floor = plan.gateFloor(g);
		for (int a : new int[] {-2, CityWallPlan.GATE_DEPTH + 1}) {
			int[] xz = plan.gateAt(g, a, 0);
			Vec3 at = new Vec3(xz[0] + 0.5, floor + 1, xz[1] + 0.5);
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator() && !p.isPassenger() && p.position().distanceToSqr(at) <= LET_IN * LET_IN) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether gate {@code g} of the wall round settlement {@code f} stands shut just now (as last set). */
	static boolean shut(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		if (wall == null) {
			return false;
		}
		int[] bars = wall.plan.gateLeaf(g, false);
		return Boolean.TRUE.equals(SHUT.get(BlockPos.asLong(bars[0], bars[1], bars[2])));
	}

	/** Whether a city wall has been found round settlement {@code f}'s seat this run. */
	static boolean known(Faction f) {
		Found found = WALLS.get(f.id());
		return found != null && found.seat() == f.seat().asLong();
	}

	/** Gate {@code g}'s key: its portcullis's foot. */
	private static long key(CityWallPlan plan, int g) {
		int[] bars = plan.gateLeaf(g, false);
		return BlockPos.asLong(bars[0], bars[1], bars[2]);
	}

	/** (walled-city pick s2) A besieging party's men inside the wall throw gate {@code g} of {@code f}'s city open: it stays open. */
	static void force(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		if (wall != null && g >= 0 && g < wall.plan.gateCount()) {
			FORCED.add(key(wall.plan, g));
		}
	}

	/** The siege is over: gate {@code g} is the city's to shut again. */
	static void unforce(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		if (wall != null && g >= 0 && g < wall.plan.gateCount()) {
			FORCED.remove(key(wall.plan, g));
		}
	}

	/** (walled-city pick s1) Gate {@code g} of {@code f}'s city was broken in a siege: it stands open. */
	static void broken(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		if (wall != null && g >= 0 && g < wall.plan.gateCount()) {
			BROKEN.add(key(wall.plan, g));
		}
	}

	/** (pick s3) Gate {@code g} of {@code f}'s city mended by its builders: it shuts and opens again as before. */
	static void mended(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		if (wall != null && g >= 0 && g < wall.plan.gateCount()) {
			BROKEN.remove(key(wall.plan, g));
		}
	}

	/** A gate broken in a siege before the server last stopped, by its key ({@link CityMending}'s books): it stands open still. */
	static void stillBroken(long key) {
		BROKEN.add(key);
	}

	/** Gate {@code g}'s key in {@code f}'s city, or 0 with no wall known. */
	static long gateKey(ServerLevel level, Faction f, int g) {
		CityWalls.Wall wall = wall(level, f);
		return wall == null || g < 0 || g >= wall.plan.gateCount() ? 0L : key(wall.plan, g);
	}

	/** The settlement whose city wall (its band, a tower or a gatehouse) stands at {@code pos}, of those found this run; or null. */
	static @Nullable Faction owner(ServerLevel level, BlockPos pos) {
		CityWallPlan.Cell c = new CityWallPlan.Cell();
		for (Map.Entry<Integer, Found> e : WALLS.entrySet()) {
			CityWallPlan plan = e.getValue().wall().plan;
			if (plan.classify(pos.getX(), pos.getZ(), c)
				&& (c.kind == CityWallPlan.C_BAND || c.kind == CityWallPlan.C_TOWER || c.kind == CityWallPlan.C_GATE)) {
				Faction f = Factions.get(level.getServer(), e.getKey());
				if (f != null && !f.fallen() && f.seat().asLong() == e.getValue().seat()) {
					return f;
				}
			}
		}
		return null;
	}

	// ---- the wall manned -------------------------------------------------------------------------------------------------

	/** The towers' roofs among realm {@code f}'s archers' posts, once a server run (it adds only those its keep lacks). */
	private static void man(ServerLevel level, Faction f, CityWalls.Wall wall) {
		Long done = MANNED.get(f.id());
		if (done != null && done == f.seat().asLong() || Factions.keep(level.getServer(), f.id()) == null) {
			return;
		}
		List<BlockPos> posts = new ArrayList<>();
		for (int t = 0; t < wall.plan.towerCount(); t++) {
			int[] p = wall.plan.towerPost(t);
			posts.add(new BlockPos(p[0], p[1], p[2]));
		}
		WalledTowns.post(level.getServer(), f, posts);
		MANNED.put(f.id(), f.seat().asLong());
	}

	/** Where gate guards stand ({@link GuardBeats}): each gate's guard room, facing out of the gate. */
	static List<BlockPos> guardRooms(CityWallPlan plan) {
		List<BlockPos> out = new ArrayList<>();
		for (int g = 0; g < plan.gateCount(); g++) {
			int[] p = plan.guardRoom(g);
			out.add(new BlockPos(p[0], p[1], p[2]));
		}
		return out;
	}

	// ---- the engine yard ---------------------------------------------------------------------------------------------------

	/** A wealthy realm's trebuchet behind its wall: set if it has none, sent off if the realm can't keep one. */
	private static void yard(ServerLevel level, Faction f, CityWalls.Wall wall) {
		CityWallPlan plan = wall.plan;
		double reach = 0;
		for (float r : plan.r) {
			reach = Math.max(reach, r);
		}
		AABB round = new AABB(plan.cx - reach, level.getMinY(), plan.cz - reach, plan.cx + reach, level.getMaxY(), plan.cz + reach);
		List<Trebuchet> have = level.getEntitiesOfClass(Trebuchet.class, round, e -> e.isAlive() && e.wallFaction() == f.id());
		boolean keeps = f.type().isRealm() && Wealth.atLeast(level.getServer(), f, Wealth.Tier.WEALTHY);
		if (!keeps) {
			for (Trebuchet t : have) {
				t.ejectPassengers();
				t.discard();
			}
			return;
		}
		for (Trebuchet t : have) {
			// (crewed by an archer of the realm's; one is taken on for it if none is near: WallEngines)
			if (t.getPassengers().isEmpty() && WallEngines.archer(level, t, WallEngines.HIRE_REACH) == null) {
				WallEngines.hire(level, f, t);
			}
		}
		if (!have.isEmpty() || plan.gateCount() == 0) {
			return;
		}
		BlockPos spot = yardSpot(level, plan, f.id());
		if (spot == null) {
			return;
		}
		Trebuchet engine = Trebuchet.TYPE.create(level, EntitySpawnReason.STRUCTURE);
		if (engine == null) {
			return;
		}
		double dx = spot.getX() - plan.cx, dz = spot.getZ() - plan.cz;
		engine.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, (float)(Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG), 0.0F);
		engine.setOnWall(f.id());
		level.addFreshEntity(engine);
		JaymosKingdoms.LOGGER.debug("{} set a trebuchet in its yard at {}", f.name(), spot);
	}

	/**
	 * A spot for the yard's trebuchet: behind the wall beside one of its gates, on open, level ground with room about it and
	 * nothing built over it; null if none is loaded and clear.
	 */
	private static @Nullable BlockPos yardSpot(ServerLevel level, CityWallPlan plan, int salt) {
		for (int i = 0; i < plan.gateCount() * 2; i++) {
			int g = Math.floorMod(salt + i / 2, plan.gateCount());
			int spoke = CityWallPlan.wrap(plan.gates[g * 4] + (i % 2 == 0 ? YARD_BESIDE : -YARD_BESIDE));
			double a = spoke * 2.0 * Math.PI / CityWallPlan.SPOKES, d = plan.r[spoke] - YARD_IN;
			int x = (int)Math.floor(plan.cx + Math.cos(a) * d), z = (int)Math.floor(plan.cz + Math.sin(a) * d);
			if (!Loaded.made(level, x - YARD_HALF, z - YARD_HALF, x + YARD_HALF, z + YARD_HALF)) {
				continue;
			}
			int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			boolean clear = true;
			for (int ox = -YARD_HALF; ox <= YARD_HALF && clear; ox++) {
				for (int oz = -YARD_HALF; oz <= YARD_HALF && clear; oz++) {
					int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + ox, z + oz);
					BlockPos under = new BlockPos(x + ox, h - 1, z + oz);
					clear = Math.abs(h - ground) <= 1 && level.getFluidState(under).isEmpty() && level.canSeeSky(under.above())
						&& !level.getBlockState(under).is(net.minecraft.tags.BlockTags.LEAVES);
				}
			}
			if (clear && level.getEntitiesOfClass(Entity.class, new AABB(x - YARD_HALF, ground, z - YARD_HALF, x + YARD_HALF + 1, ground + YARD_ROOM,
				z + YARD_HALF + 1), e -> !(e instanceof ServerPlayer)).isEmpty()) {
				return new BlockPos(x, ground, z);
			}
		}
		return null;
	}

	/**
	 * For a walled city's own engine: the nearest of the enemy's engines outside its wall while the city is besieged (a war
	 * party's mangonels and trebuchets, anyone's field engines), to throw at; null if none, or no siege.
	 */
	static @Nullable Entity enemyEngine(ServerLevel level, SiegeEngine engine) {
		int realm = engine.wallFaction();
		if (realm < 0 || Sieges.of(realm) == null) {
			return null;
		}
		Faction f = Factions.get(level.getServer(), realm);
		CityWalls.Wall wall = f == null ? null : wall(level, f);
		Entity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Entity e : level.getEntities(engine, engine.getBoundingBox().inflate(ENGINE_REACH), e -> e.isAlive()
			&& (e instanceof Mangonel || e instanceof SiegeEngine s && s.wallFaction() < 0))) {
			if (wall != null && wall.plan.inside(e.getBlockX(), e.getBlockZ())) {
				continue;
			}
			double d = e.distanceToSqr(engine);
			if (d < bestDistance) {
				bestDistance = d;
				best = e;
			}
		}
		return best;
	}
}
