package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Scout;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper's gates: his portal ruin put up on the joined land where Jaymo's Powers says ({@code incursion.Orchestrator}),
 * and finding the nearest of his ruined portals on the Overworld for the heart shard trail ({@link #nearest}).
 */
public final class GatekeeperGate {
	/** All five portal ruins structures where he may sit. */
	public static final TagKey<Structure> PORTAL_RUINS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("portal_ruins"));
	/** How many structure-spacing rings out {@link #nearest} looks (zero chunks made: {@link Scout}), and loaded-boss reach (blocks). */
	private static final int RINGS = 16;
	private static final double LIVE_REACH = 256.0;
	/** Per 8x8 chunk cell cache on the Overworld, cleared on server stop. */
	private static final Map<Long, BlockPos> CACHE = new HashMap<>();
	private static boolean registered;

	private GatekeeperGate() {
	}

	private static void ensureStopClear() {
		if (!registered) {
			registered = true;
			ServerLifecycleEvents.SERVER_STOPPED.register(server -> CACHE.clear());
		}
	}

	/** (Called by Powers) a ruin like its surroundings' stands with its middle at {@code ground}; false if it couldn't be. */
	public static boolean raise(ServerLevel level, BlockPos ground) {
		Identifier id = JaymosKingdoms.id("starlight/portal_ruins/" + kind(level.getBiome(ground)));
		StructureTemplate template = level.getServer().getStructureTemplateManager().get(id).orElse(null);
		if (template == null || template.getSize().getX() == 0) {
			JaymosKingdoms.LOGGER.warn("The Gatekeeper's gate can't be put up: no build {}", id);
			return false;
		}
		BlockPos origin = ground.offset(-template.getSize().getX() / 2, 0, -template.getSize().getZ() / 2);
		return template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);
	}

	/**
	 * (Called by Powers' {@code incursion.HeartShard}) The nearest gate where the Gatekeeper sits from {@code from} on the
	 * Overworld: a loaded Gatekeeper within {@link #LIVE_REACH} blocks first, else the nearest portal ruin found by
	 * {@link Scout} without generating chunks. Null off the Overworld or if none is found.
	 */
	public static @Nullable BlockPos nearest(ServerLevel level, BlockPos from) {
		if (level.dimension() != Level.OVERWORLD) {
			return null;
		}
		ensureStopClear();
		List<TheGatekeeper> live = level.getEntitiesOfClass(TheGatekeeper.class, new AABB(from).inflate(LIVE_REACH), Entity::isAlive);
		if (!live.isEmpty()) {
			return live.stream().min(Comparator.comparingDouble(g -> g.blockPosition().distSqr(from))).get().blockPosition();
		}
		long cell = ((long)(from.getX() >> 7) << 32) ^ ((from.getZ() >> 7) & 0xFFFFFFFFL);
		if (CACHE.containsKey(cell)) {
			return CACHE.get(cell);
		}
		BlockPos found = Scout.nearest(level, PORTAL_RUINS, from, RINGS);
		CACHE.put(cell, found);
		return found;
	}

	private static String kind(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_JUNGLE) ? "jungle" : biome.is(BiomeTags.HAS_DESERT_PYRAMID) ? "desert" : biome.value().getBaseTemperature() < 0.3F ? "cold"
			: biome.is(BiomeTags.IS_FOREST) ? "forest" : "common";
	}
}
