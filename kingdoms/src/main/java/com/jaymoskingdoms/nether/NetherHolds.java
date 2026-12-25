package com.jaymoskingdoms.nether;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LavaRovers;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.MapBuilds;
import com.jaymoskingdoms.Stacked;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * The two castles of the Nether cut from downloaded maps ({@link MapBuilds}; Andy's placement and card picks, 2026-12-23),
 * manned the first time a player comes near:
 * <ul>
 * <li><b>Netherwind</b> ("in the Nether, held by monsters, with loot"; "wither skeletons and a fortress knight"): wither
 * skeletons through its halls, blazes over them, and a {@link FortressKnight} by its heart.</li>
 * <li><b>The piglin castle</b> on the lava sea: piglins and brutes inside, and seven ships of theirs ({@link LavaRovers})
 * put out one at a time on the lava round it, never close by a player. A ship sunk stays sunk.</li>
 * </ul>
 * None on Peaceful (they come once it isn't). State per castle on the level that holds the Nether, {@code nether_holds}.
 */
public final class NetherHolds {
	/** A player this near the middle (blocks) has it manned; starts are looked for this far round each player. */
	private static final double WAKE = 112.0;
	private static final int LOOK = 144, CHECK_TICKS = 40;
	private static final int WITHER_SKELETONS = 12, BLAZES = 4, PIGLINS = 12, BRUTES = 5;
	/** Her garrison keeps this near its posts (blocks). */
	private static final int HOME = 32;
	/** The piglins' ships: how many (that they were given on the map), how many with guns, and where they're put out (blocks off the walls). */
	private static final int SHIPS = 7, GUNNED = 3, OUT_LEAST = 16, OUT_MOST = 96;
	/** Open lava wanted round a new ship, places tried a look, and no player nearer than this (blocks). */
	private static final int BERTH = 12, BERTH_TRIES = 6;
	private static final double SHIP_HIDE = 40.0;
	/** A floor is looked for this many times for each of a garrison; a roof within this over it. */
	private static final int CELL_TRIES = 60, ROOF = 16;

	private static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("nether_holds"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private NetherHolds() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NetherHolds::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Stacked.level(server, Level.NETHER);
		if (level == null || level.getGameTime() % CHECK_TICKS != 10 || level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		List<ServerPlayer> players = Stacked.players(server, Level.NETHER);
		if (players.isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Structure netherwind = structures.getValue(JaymosKingdoms.id("netherwind")), piglins = structures.getValue(JaymosKingdoms.id("piglin_castle"));
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : players) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, s -> s != null && (s == netherwind || s == piglins))) {
						if (seen.add(start.getChunkPos().pack())) {
							look(level, start, players, start.getStructure() == piglins);
						}
					}
				}
			}
		}
	}

	private static void look(ServerLevel level, StructureStart start, List<ServerPlayer> players, boolean piglins) {
		String key = Long.toString(start.getChunkPos().pack());
		// (0: manned; for the piglins, how many of their ships are out)
		Integer state = level.getAttachedOrElse(STATE, Map.of()).get(key);
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (state != null && (!piglins || state >= SHIPS)) {
			return;
		}
		if (nearest(players, middle) > WAKE || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !level.isPositionEntityTicking(middle)) {
			return;
		}
		if (state == null) {
			if (piglins) {
				garrison(level, start, EntityTypes.PIGLIN, PIGLINS);
				garrison(level, start, EntityTypes.PIGLIN_BRUTE, BRUTES);
			} else {
				garrison(level, start, EntityTypes.WITHER_SKELETON, WITHER_SKELETONS);
				garrison(level, start, EntityTypes.BLAZE, BLAZES);
				BlockPos heart = heart(level, start);
				if (heart != null) {
					FortressKnight.rise(level, heart);
				}
			}
			put(level, key, 0);
			return;
		}
		if (ship(level, start, players, state < GUNNED)) {
			put(level, key, state + 1);
		}
	}

	/** One of the piglins' ships put out on open lava off the walls, where no player's close by: false if no berth was found this look. */
	private static boolean ship(ServerLevel level, StructureStart start, List<ServerPlayer> players, boolean guns) {
		if (!(start.getPieces().getFirst() instanceof MapBuilds.Piece piece)) {
			return true;
		}
		BoundingBox box = start.getBoundingBox();
		RandomSource random = level.getRandom();
		BlockPos home = box.getCenter().atY(piece.ground());
		for (int i = 0; i < BERTH_TRIES; i++) {
			Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			int out = OUT_LEAST + random.nextInt(OUT_MOST - OUT_LEAST);
			boolean x = side.getAxis() == Direction.Axis.X;
			int along = random.nextInt((x ? box.getZSpan() : box.getXSpan()) + OUT_LEAST) - (x ? box.getZSpan() : box.getXSpan()) / 2;
			BlockPos at = home.relative(side, (x ? box.getXSpan() : box.getZSpan()) / 2 + out).relative(side.getClockWise(), along);
			if (level.isPositionEntityTicking(at) && nearest(players, at) >= SHIP_HIDE && LavaRovers.berth(level, at, BERTH)
				&& LavaRovers.launch(level, guns, at, side.getClockWise(), home) != null) {
				JaymosKingdoms.LOGGER.info("The piglins put out a {} at {}", guns ? "gunned ship" : "ship", at);
				return true;
			}
		}
		return false;
	}

	private static void garrison(ServerLevel level, StructureStart start, EntityType<? extends Mob> type, int count) {
		int came = 0;
		for (int i = 0; i < count; i++) {
			BlockPos at = floor(level, start);
			Mob mob = at == null ? null : type.spawn(level, at, EntitySpawnReason.STRUCTURE);
			if (mob != null) {
				mob.setPersistenceRequired();
				mob.setHomeTo(at, HOME);
				if (mob instanceof AbstractPiglin piglin) {
					// (in a stacked world the Nether is a band of the Overworld: they'd turn there)
					piglin.setImmuneToZombification(true);
				}
				came++;
			}
		}
		JaymosKingdoms.LOGGER.info("{} of {} {} man the castle at {}", came, count, EntityType.getKey(type), start.getBoundingBox().getCenter());
	}

	/** A floor under a roof somewhere in the castle, with room for a tall one to stand; null if none was hit on. */
	private static @Nullable BlockPos floor(ServerLevel level, StructureStart start) {
		RandomSource random = level.getRandom();
		List<StructurePiece> pieces = start.getPieces();
		for (int i = 0; i < CELL_TRIES; i++) {
			BoundingBox box = pieces.get(random.nextInt(pieces.size())).getBoundingBox();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Mth.nextInt(random, box.minX(), box.maxX()), Mth.nextInt(random, box.minY(), box.maxY()),
				Mth.nextInt(random, box.minZ(), box.maxZ()));
			while (at.getY() > box.minY() && level.getBlockState(at.below()).isAir()) {
				at.move(Direction.DOWN);
			}
			if (stands(level, at) && roofed(level, at)) {
				return at.immutable();
			}
		}
		return null;
	}

	/** The roofed floor nearest the castle's middle, of a good many hit on. */
	private static @Nullable BlockPos heart(ServerLevel level, StructureStart start) {
		BlockPos middle = start.getBoundingBox().getCenter();
		List<BlockPos> floors = new ArrayList<>();
		for (int i = 0; i < CELL_TRIES; i++) {
			BlockPos at = floor(level, start);
			if (at != null) {
				floors.add(at);
			}
		}
		return floors.stream().min(java.util.Comparator.comparingDouble(p -> p.distSqr(middle))).orElse(null);
	}

	private static boolean stands(ServerLevel level, BlockPos at) {
		BlockState under = level.getBlockState(at.below());
		return under.isFaceSturdy(level, at.below(), Direction.UP) && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
			&& level.getBlockState(at.above(2)).isAir();
	}

	private static boolean roofed(ServerLevel level, BlockPos at) {
		for (int y = 3; y <= ROOF; y++) {
			if (!level.getBlockState(at.above(y)).isAir()) {
				return true;
			}
		}
		return false;
	}

	private static double nearest(List<ServerPlayer> players, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : players) {
			if (!p.isSpectator()) {
				best = Math.min(best, Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()));
			}
		}
		return best;
	}

	private static void put(ServerLevel level, String key, int state) {
		Map<String, Integer> states = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		states.put(key, state);
		level.setAttached(STATE, Map.copyOf(states));
	}
}
