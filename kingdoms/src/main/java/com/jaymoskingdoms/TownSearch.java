package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * The search for the nearest of some towns, on a background thread: {@link TownWakes}' for a land's own, and
 * {@link EpicTowns}' for any Epic town further out. Which village wins a spot's draw is found by
 * laying out village after village there ({@link PoolPick#winner}), and a spot can't be left half done: on the server's
 * tick it stopped the game however small the share it was given. Everything it needs of the level is taken on the server
 * thread when it's made; the background reads only the generator and the templates, as the capital's search
 * ({@link StoryGround}) does. The spots come nearest first and the first hit ends it.
 */
final class TownSearch {
	private record Spot(StructurePlacement placement, ChunkPos chunk, int distance) {
	}

	private final CompletableFuture<@Nullable ChunkPos> answer;
	private volatile boolean cancelled;

	/**
	 * Starts looking for the nearest of {@code towns} within {@code rings} spacings of {@code from}, leaving out the start chunks (packed) in
	 * {@code skip}. {@code winners} keeps each spot's winner, so the next land's search (the same spots) needn't draw again.
	 */
	TownSearch(ServerLevel level, List<Holder<Structure>> towns, ChunkPos from, int rings, Set<Long> skip, Map<Long, Optional<Holder<Structure>>> winners) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		ChunkGeneratorStructureState state = ground.structures();
		List<Spot> spots = new ArrayList<>();
		// (towns that share a placement share its spots: each is looked at once)
		Set<StructurePlacement> placements = new LinkedHashSet<>();
		for (Holder<Structure> town : towns) {
			placements.addAll(state.getPlacementsForStructure(town));
		}
		for (StructurePlacement placement : placements) {
			if (!(placement instanceof RandomSpreadStructurePlacement spread)) {
				continue;
			}
			for (int dx = -rings; dx <= rings; dx++) {
				for (int dz = -rings; dz <= rings; dz++) {
					ChunkPos chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), from.x() + dx * spread.spacing(), from.z() + dz * spread.spacing());
					if (!skip.contains(chunk.pack())) {
						spots.add(new Spot(placement, chunk, chunk.distanceSquared(from)));
					}
				}
			}
		}
		spots.sort(Comparator.comparingInt(Spot::distance));
		RegistryAccess registries = level.registryAccess();
		StructureTemplateManager templates = level.getServer().getStructureTemplateManager();
		this.answer = CompletableFuture.supplyAsync(() -> look(registries, templates, ground, towns, spots, winners), Util.backgroundExecutor());
	}

	private @Nullable ChunkPos look(RegistryAccess registries, StructureTemplateManager templates, Stacked.Ground ground, List<Holder<Structure>> towns,
		List<Spot> spots, Map<Long, Optional<Holder<Structure>>> winners) {
		// (this thread's own: a climate sampler's caches aren't shared between threads)
		Climate.Sampler climate = ground.randomState().createClimateSampler(SamplerContext.builder().enableCaches().build());
		BiomeResolver biomes = ground.generator().getBiomeSource().createResolver(climate);
		for (Spot spot : spots) {
			if (this.cancelled) {
				return null;
			}
			ChunkPos chunk = spot.chunk();
			if (!spot.placement().isStructureChunk(ground.structures(), chunk.x(), chunk.z())) {
				continue;
			}
			Optional<Holder<Structure>> winner = winners.get(chunk.pack());
			if (winner == null) {
				// the land's own biome first: cheap, and most spots aren't on these towns' land
				int x = chunk.getMinBlockX() + 8, z = chunk.getMinBlockZ() + 8;
				int y = ground.generator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ground.heights(), ground.randomState());
				Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
				if (towns.stream().noneMatch(town -> town.value().biomes().contains(biome))) {
					continue;
				}
				winner = Optional.ofNullable(PoolPick.winner(registries, templates, ground, climate, chunk, spot.placement()));
				winners.put(chunk.pack(), winner);
			}
			if (winner.isPresent()) {
				Structure won = winner.get().value();
				if (towns.stream().anyMatch(town -> town.value() == won)) {
					return chunk;
				}
			}
		}
		return null;
	}

	/** Whether it has found one, looked everywhere, or failed. */
	boolean done() {
		return this.answer.isDone();
	}

	/** Once {@link #done}: whether it broke off with an error, so that it has no answer. */
	boolean failed() {
		return this.answer.isCompletedExceptionally();
	}

	/** Once {@link #done} and not {@link #failed}: the town's start chunk, or null for none. */
	@Nullable ChunkPos found() {
		return this.answer.join();
	}

	/** The error it broke off with ({@link #failed}). */
	Throwable error() {
		return this.answer.exceptionNow();
	}

	/** Stops the looking at the next spot. */
	void cancel() {
		this.cancelled = true;
	}
}
