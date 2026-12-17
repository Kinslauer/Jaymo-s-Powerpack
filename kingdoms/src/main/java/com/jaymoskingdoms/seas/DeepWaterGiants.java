package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.Loaded;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The sea's giants (our great whales, Naturalist's whales, Alex's Mobs' cachalots, orcas and giant squid, and any other
 * water mob as big as a whale) spawn on their own only in deep, open water: a deep column under them and deep water all
 * round, so none turns up in the shoals over a shallow shelf of a deep-ocean biome (Andy 2026-12-01, a whale on a sandy
 * bank a few blocks deep). Spawn eggs, spawners, commands and the whalers' pods are untouched.
 */
public final class DeepWaterGiants {
	/** A water mob at least this wide (blocks) is a giant. A manta ray (2.2) isn't. */
	static final float GIANT_WIDTH = 3.0F;
	/** Water mobs whose name has one of these in it are giants whatever their size (a giant squid's box is small). */
	static final List<String> GIANT_NAMES = List.of("whale", "cachalot", "orca", "giant_squid", "kraken", "leviathan");
	/** Water over the spot it spawns at, surface to sea floor (blocks). */
	static final int MIN_DEPTH = 14;
	/** Water at each point of the ring round it (blocks), so it isn't at the edge of a lone deep hole or a trench's lip. */
	static final int RING_DEPTH = 10;
	/** How far out the ring lies (blocks), and how many points on it are looked at. */
	static final int RING_RADIUS = 12, RING_POINTS = 8;
	/** How many points of the ring may be shallower (a rock or a small island off to one side). */
	static final int RING_SHALLOW_MOST = 1;
	/** Which entity types are giants (worked out once each). */
	private static final Map<EntityType<?>, Boolean> GIANT = new ConcurrentHashMap<>();

	private DeepWaterGiants() {
	}

	/** Whether {@code type} is one of the sea's giants: it spawns in water, and it's whale-sized or named as one. */
	public static boolean giant(EntityType<?> type) {
		return GIANT.computeIfAbsent(type, DeepWaterGiants::isGiant);
	}

	private static boolean isGiant(EntityType<?> type) {
		if (SpawnPlacements.getPlacementType(type) != SpawnPlacementTypes.IN_WATER) {
			return false;
		}
		if (type.getWidth() >= GIANT_WIDTH) {
			return true;
		}
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		if (path.contains("aer")) {
			// the Aether's sky whales, never the sea's
			return false;
		}
		for (String name : GIANT_NAMES) {
			if (path.contains(name)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a giant may spawn at {@code pos}: deep water under it and deep water all round. */
	public static boolean deepEnough(LevelAccessor level, BlockPos pos) {
		if (depth(level, pos.getX(), pos.getZ()) < MIN_DEPTH) {
			return false;
		}
		int shallow = 0;
		for (int i = 0; i < RING_POINTS; i++) {
			double angle = Math.PI * 2.0 * i / RING_POINTS;
			int x = pos.getX() + (int) Math.round(Math.cos(angle) * RING_RADIUS);
			int z = pos.getZ() + (int) Math.round(Math.sin(angle) * RING_RADIUS);
			if (!Loaded.made(level, x, z)) {
				// not loaded (or outside the chunk being made): it can't be told, so it isn't held against the spot
				continue;
			}
			if (depth(level, x, z) < RING_DEPTH && ++shallow > RING_SHALLOW_MOST) {
				return false;
			}
		}
		return true;
	}

	/** How deep the water is at a column: from the surface (water's top, or ice) down to the sea floor. */
	static int depth(LevelAccessor level, int x, int z) {
		int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
		return surface - floor;
	}
}
