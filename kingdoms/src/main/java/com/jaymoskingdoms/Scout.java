package com.jaymoskingdoms;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jspecify.annotations.Nullable;

/**
 * Where the nearest structure of a kind stands, worked out without making a single chunk. Vanilla's
 * findNearestMapStructure asks the same question (vanilla's own check whether a start can be made in a candidate chunk:
 * placement, biome, layout), but then makes each likely chunk on the server thread to be sure; right after someone
 * joins, the world generation queue is full of their land, and the server thread waited behind it past its 60 s
 * watchdog (crashes 2026-11-13 07:02 and 07:43, Steam Deck). This takes the prediction as the answer. A start that
 * vanilla predicts and then fails to make is rare; the place is still in land where one fits.
 * <p>
 * Candidates are the start chunks of each structure's spacing grid out to {@code rings} rings (findNearestMapStructure's
 * unit), nearest first. A cheap biome check at the candidate's surface (no chunk made: the biome comes from the
 * generator when the chunk isn't there) skips the ones that can't hold it before vanilla's costlier check lays it out.
 */
public final class Scout {
	/** How far apart (blocks) the heights are sampled down a column when looking for the biome an underground structure starts in. */
	private static final int COLUMN_STEP = 8;

	private Scout() {
	}

	private record Spot(ChunkPos chunk, StructurePlacement placement, List<Holder<Structure>> structures, int distance) {
	}

	/** The nearest start of a structure tagged {@code tag} within {@code rings} rings round {@code from}, or null. */
	public static @Nullable BlockPos nearest(ServerLevel level, TagKey<Structure> tag, BlockPos from, int rings) {
		Optional<HolderSet.Named<Structure>> set = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(tag);
		return set.isEmpty() ? null : nearest(level, set.get(), from, rings);
	}

	/**
	 * {@link #nearest(ServerLevel, TagKey, BlockPos, int)} leaving out the start chunks {@code skip} is true of. With
	 * {@code unmade}, a start chunk the game hasn't made yet isn't foreseen ({@link PoolPick#winner} lays each candidate out
	 * whole, seconds on the server thread for a village: 10 s raising a wild camp on the Deck, 2026-12-20): it's put in
	 * {@code unmade} instead, for the caller to have its starts made ({@link PoolPick#starts}) and ask again.
	 */
	public static @Nullable BlockPos nearest(ServerLevel level, TagKey<Structure> tag, BlockPos from, int rings, Predicate<ChunkPos> skip,
		@Nullable List<ChunkPos> unmade) {
		Optional<HolderSet.Named<Structure>> set = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(tag);
		if (set.isEmpty()) {
			return null;
		}
		Pair<BlockPos, Holder<Structure>> found = Stacked.searchingOverworld(level, () -> {
			Search search = new Search(level, set.get(), from, rings, skip, false);
			search.unmade = unmade;
			search.run();
			return search.result;
		});
		return found == null ? null : found.getFirst();
	}

	/** The nearest start of any of {@code wanted} within {@code rings} rings round {@code from}, or null. */
	public static @Nullable BlockPos nearest(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings) {
		Pair<BlockPos, Holder<Structure>> found = find(level, wanted, from, rings);
		return found == null ? null : found.getFirst();
	}

	/**
	 * {@link #nearest(ServerLevel, HolderSet, BlockPos, int)} leaving out the starts an earlier map already claimed when
	 * {@code requireUnreferenced} (vanilla's skipKnownStructures). It reads only the structure cache and saved chunk data,
	 * so a start not made yet can't be told claimed.
	 */
	public static @Nullable BlockPos nearest(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings, boolean requireUnreferenced) {
		Pair<BlockPos, Holder<Structure>> found = Stacked.searchingOverworld(level, () -> findHere(level, wanted, from, rings, chunk -> false, requireUnreferenced));
		return found == null ? null : found.getFirst();
	}

	/** {@link #nearest(ServerLevel, HolderSet, BlockPos, int)} with which structure it is, as findNearestMapStructure gives. */
	public static @Nullable Pair<BlockPos, Holder<Structure>> find(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings) {
		return find(level, wanted, from, rings, chunk -> false);
	}

	/** {@link #find(ServerLevel, HolderSet, BlockPos, int)} leaving out the start chunks {@code skip} is true of. */
	public static @Nullable Pair<BlockPos, Holder<Structure>> find(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings,
		Predicate<ChunkPos> skip) {
		// (in a One Dimension world, the Overworld band's own placements, ground and structure checks: the stacked level's
		// have no placements at all and read the clouds as ground, so nothing was ever found)
		return Stacked.searchingOverworld(level, () -> findHere(level, wanted, from, rings, skip, false));
	}

	private static @Nullable Pair<BlockPos, Holder<Structure>> findHere(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings,
		Predicate<ChunkPos> skip, boolean requireUnreferenced) {
		Search search = new Search(level, wanted, from, rings, skip, requireUnreferenced);
		search.run();
		return search.result;
	}

	/**
	 * What {@link #locate} found: the start and which structure it is (null if none), whether the search ran out of time
	 * before it had looked everywhere, whether Scout could search any of these structures (false when none of them is
	 * placed on a spacing grid), and the ones it left out because they're placed on rings round the world's centre
	 * (strongholds), for the game's own ring search.
	 */
	public record Located(@Nullable Pair<BlockPos, Holder<Structure>> found, boolean outOfTime, boolean searchable,
		List<Holder<Structure>> onRings) {
	}

	/**
	 * {@link #find(ServerLevel, HolderSet, BlockPos, int)} that gives up after {@code nanos}, for a search a player asks
	 * for (the /locate command) over a radius that can hold tens of thousands of candidates. Nearest first, so what it
	 * finds in time is still the nearest. It searches the realm at {@code from}'s height (in a stacked world the band the
	 * player stands in, as CustomChunks' own search does), not always the Overworld.
	 */
	public static Located locate(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings, long nanos) {
		ResourceKey<Level> realm = Stacked.realm(level, from.getY());
		return Stacked.searching(level, realm, () -> {
			Search search = new Search(level, wanted, from, rings, chunk -> false, false);
			search.realm = realm;
			search.deadline = System.nanoTime() + nanos;
			search.run();
			return new Located(search.result, search.outOfTime, search.spots != null, List.copyOf(search.onRings));
		});
	}

	/** One {@link #find}: its spots taken nearest first, ending at the first hit. */
	private static final class Search {
		private final ServerLevel level;
		private final HolderSet<Structure> wanted;
		private final BlockPos from;
		private final int rings;
		private final Predicate<ChunkPos> skip;
		private final boolean requireUnreferenced;
		private @Nullable List<Spot> spots;
		private Stacked.@Nullable Ground ground;
		private net.minecraft.world.level.biome.Climate.@Nullable Sampler climate;
		private @Nullable Pair<BlockPos, Holder<Structure>> result;
		/** When ({@link System#nanoTime}) the search gives up, for {@link #locate}; never for everything else. */
		private long deadline = Long.MAX_VALUE;
		private boolean outOfTime;
		/** The realm whose structures are searched: the Overworld (its band, in a stacked world) unless {@link #locate} says. */
		private ResourceKey<Level> realm = Level.OVERWORLD;
		/** Where start chunks not made yet go instead of being foreseen; null: they're foreseen ({@link PoolPick#winner}). */
		private @Nullable List<ChunkPos> unmade;
		/** The structures wanted that are placed on rings, which this search leaves out. */
		private final Set<Holder<Structure>> onRings = new LinkedHashSet<>();

		private Search(ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int rings, Predicate<ChunkPos> skip, boolean requireUnreferenced) {
			this.level = level;
			this.wanted = wanted;
			this.from = from;
			this.rings = rings;
			this.skip = skip;
			this.requireUnreferenced = requireUnreferenced;
		}

		private void run() {
			if (!prepare()) {
				return;
			}
			for (Spot spot : this.spots) {
				if (this.deadline != Long.MAX_VALUE && System.nanoTime() > this.deadline) {
					this.outOfTime = true;
					return;
				}
				if (test(spot)) {
					return;
				}
			}
		}

		/** The spots to look at, nearest first. False if there are none (no structures here, or none of these placed by spacing). */
		private boolean prepare() {
			StructureManager structures = this.level.structureManager();
			if (!structures.shouldGenerateStructures()) {
				return false;
			}
			this.ground = Stacked.ground(this.level, this.realm);
			ChunkGeneratorStructureState state = this.ground.structures();
			// the structures that share a placement are looked at together, as vanilla does
			Map<StructurePlacement, Set<Holder<Structure>>> byPlacement = new LinkedHashMap<>();
			for (Holder<Structure> structure : this.wanted) {
				for (StructurePlacement placement : state.getPlacementsForStructure(structure)) {
					// (the concentric rings of strongholds aren't searched: no start needs one)
					if (placement instanceof RandomSpreadStructurePlacement) {
						byPlacement.computeIfAbsent(placement, p -> new LinkedHashSet<>()).add(structure);
					} else if (placement instanceof ConcentricRingsStructurePlacement) {
						this.onRings.add(structure);
					}
				}
			}
			if (byPlacement.isEmpty()) {
				return false;
			}
			ChunkPos origin = ChunkPos.containing(this.from);
			List<Spot> found = new ArrayList<>();
			for (Map.Entry<StructurePlacement, Set<Holder<Structure>>> e : byPlacement.entrySet()) {
				// (a wide tag can span many sets, each a square of spots: building them counts against a /locate's time too)
				if (this.deadline != Long.MAX_VALUE && System.nanoTime() > this.deadline) {
					this.outOfTime = true;
					break;
				}
				RandomSpreadStructurePlacement spread = (RandomSpreadStructurePlacement)e.getKey();
				int spacing = spread.spacing();
				List<Holder<Structure>> kinds = List.copyOf(e.getValue());
				for (int dx = -this.rings; dx <= this.rings; dx++) {
					for (int dz = -this.rings; dz <= this.rings; dz++) {
						ChunkPos chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), origin.x() + dx * spacing, origin.z() + dz * spacing);
						found.add(new Spot(chunk, spread, kinds, chunk.distanceSquared(origin)));
					}
				}
			}
			found.sort(Comparator.comparingInt(Spot::distance));
			this.spots = found;
			return true;
		}

		/** Whether one of the structures wanted starts at {@code spot} (then {@link #result} says which). */
		private boolean test(Spot spot) {
			if (this.skip.test(spot.chunk())) {
				return false;
			}
			Stacked.Ground ground = this.ground;
			ChunkGeneratorStructureState state = ground.structures();
			// the cheap placement cut (frequency, exclusion zone) comes before any sampling: spacing-1 sets (buried treasure,
			// mineshafts) have thousands of candidates and almost none pass. A start already stored where the cut now fails
			// (a pack changed the frequency after the world made it) isn't found; that needs a data change on a made world.
			if (!spot.placement().isStructureChunk(state, spot.chunk().x(), spot.chunk().z())) {
				return false;
			}
			ChunkGenerator generator = ground.generator();
			RandomState random = ground.randomState();
			StructureManager structures = this.level.structureManager();
			int x = spot.chunk().getMinBlockX() + 8, z = spot.chunk().getMinBlockZ() + 8;
			Holder<Biome> biome = null;
			Set<Holder<Biome>> column = null;
			for (Holder<Structure> structure : spot.structures()) {
				if (biome == null) {
					// (kept inside the realm: under a solid roof the top is one past it, which in a stacked world is the band above)
					int y = Math.min(generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ground.heights(), random), ground.heights().getMaxY())
						+ ground.shift();
					biome = this.level.getUncachedNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(y),
						net.minecraft.core.QuartPos.fromBlock(z));
				}
				// (an underground structure starts at its own depth, not under the surface: ancient cities are in the deep dark)
				if (!structure.value().biomes().contains(biome)) {
					// (under a roof the top says nothing about the ground a structure stands on: its column is looked at too)
					if (!underground(structure.value()) && this.realm != Level.NETHER) {
						continue;
					}
					if (column == null) {
						column = columnBiomes(this.level, ground, x, z);
					}
					if (column.stream().noneMatch(structure.value().biomes()::contains)) {
						continue;
					}
				}
				StructureCheckResult result = structures.checkStructurePresence(spot.chunk(), structure.value(), spot.placement(), this.requireUnreferenced);
				// START_PRESENT: made already; CHUNK_LOAD_NEEDED: vanilla's check says one could be made there (the chunk isn't
				// made yet), which in a set of many (the shared village pool) only means it's in the draw: it counts only if it
				// wins it (PoolPick; at the Deck's first start most woken villages had "no town started there")
				if (result == StructureCheckResult.START_PRESENT) {
					this.result = Pair.of(spot.placement().getLocatePos(spot.chunk()), structure);
					return true;
				}
				if (result == StructureCheckResult.CHUNK_LOAD_NEEDED) {
					if (this.unmade != null) {
						this.unmade.add(spot.chunk());
						return false;
					}
					if (this.climate == null) {
						this.climate = random.createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.builder().enableCaches().build());
					}
					Holder<Structure> winner = PoolPick.winner(this.level.registryAccess(), this.level.getServer().getStructureTemplateManager(), ground,
						this.climate, spot.chunk(), spot.placement(), this.realm);
					for (Holder<Structure> wantedHere : spot.structures()) {
						if (winner != null && winner.value() == wantedHere.value()) {
							this.result = Pair.of(spot.placement().getLocatePos(spot.chunk()), wantedHere);
							return true;
						}
					}
					// a structure not asked for wins this spot's draw
					return false;
				}
			}
			return false;
		}
	}

	/** Whether {@code structure} is placed underground, where the biome at the surface says nothing about its start. */
	private static boolean underground(Structure structure) {
		return structure.step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_DECORATION
			|| structure.step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_STRUCTURES;
	}

	/** The biomes in the column at (x, z), from the ground's floor up to its top (sampled every {@link #COLUMN_STEP} blocks). */
	private static Set<Holder<Biome>> columnBiomes(ServerLevel level, Stacked.Ground ground, int x, int z) {
		Set<Holder<Biome>> found = new LinkedHashSet<>();
		for (int y = ground.heights().getMinY(); y <= ground.heights().getMaxY(); y += COLUMN_STEP) {
			found.add(level.getUncachedNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x),
				net.minecraft.core.QuartPos.fromBlock(y + ground.shift()), net.minecraft.core.QuartPos.fromBlock(z)));
		}
		return found;
	}
}
