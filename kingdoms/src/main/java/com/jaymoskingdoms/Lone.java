package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.StructureStateAccessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jspecify.annotations.Nullable;

/**
 * A structure set's placement in one spot of the whole world (Andy's "one in the world" and "one in the land" picks,
 * 2026-12-23 and 24): a ring {@code near} to {@code far} blocks round {@code x}, {@code z} is searched, by the world's seed,
 * for the place whose land (or sea) is best for so great a build: every point {@code round} blocks about its middle in
 * {@code biomes}, and of those the flattest. {@code dx}, {@code dz} (chunks) set a piece of a wide build off its middle.
 * <p>
 * The spot is worked out once for a world, from its climate alone (nothing is generated), so it can also be asked for by
 * whoever knows the way there ({@link #find}). Nothing else that stands on the ground starts inside its circle
 * ({@link #taken}).
 */
public record Lone(int x, int z, int near, int far, HolderSet<Biome> biomes, int round, int salt, int dx, int dz) implements StructurePlacement {
	static final MapCodec<Lone> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
		Codec.INT.optionalFieldOf("x", 0).forGetter(Lone::x),
		Codec.INT.optionalFieldOf("z", 0).forGetter(Lone::z),
		Codec.INT.fieldOf("near").forGetter(Lone::near),
		Codec.INT.fieldOf("far").forGetter(Lone::far),
		RegistryCodecs.holderSet(Registries.BIOME).fieldOf("biomes").forGetter(Lone::biomes),
		Codec.INT.fieldOf("round").forGetter(Lone::round),
		Codec.INT.fieldOf("salt").forGetter(Lone::salt),
		Codec.INT.optionalFieldOf("dx", 0).forGetter(Lone::dx),
		Codec.INT.optionalFieldOf("dz", 0).forGetter(Lone::dz)).apply(i, Lone::new));

	/** How many places are looked at, and the points read round each (a middle ring and an outer one). */
	private static final int TRIES = 128, POINTS = 8;
	/** Biomes are read this high (blocks): over every cave. */
	private static final int READ_Y = 256;
	/** Of the points read, at least this share must be the right land, or the world has no such place. */
	private static final double LEAST = 0.7;
	/** A chunk this far (blocks) past the ring's edges needs no search. */
	private static final int SLACK = 512;

	/** The spots worked out, by the random state of the world (or the band of one) they were read from. */
	private static final Map<RandomState, Map<Integer, Optional<ChunkPos>>> FOUND = java.util.Collections.synchronizedMap(new WeakHashMap<>());
	/** The lone placements a world's data has, each once. */
	private static final Map<RegistryAccess, List<Lone>> ALL = java.util.Collections.synchronizedMap(new WeakHashMap<>());

	@Override
	public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
		int mx = x - this.dx, mz = z - this.dz;
		if (!this.reaches((mx << 4) + 8, (mz << 4) + 8, 0)) {
			return false;
		}
		ChunkPos spot = this.spot(state.randomState(), ((StructureStateAccessor)state).jaymoskingdoms$biomeSource(), state.getLevelSeed());
		return spot != null && spot.x() == mx && spot.z() == mz;
	}

	/** Whether {@code bx}, {@code bz} lies in the ring at all, or within {@code more} blocks of it. */
	private boolean reaches(int bx, int bz, int more) {
		double d = Math.sqrt(Mth.square((double)bx - this.x) + Mth.square((double)bz - this.z));
		return d >= this.near - SLACK - more && d <= this.far + SLACK + more;
	}

	/** The build's middle chunk, or null (no such land in the ring). */
	private @Nullable ChunkPos spot(RandomState random, BiomeSource source, long seed) {
		return FOUND.computeIfAbsent(random, r -> new ConcurrentHashMap<>()).computeIfAbsent(this.salt, s -> Optional.ofNullable(this.search(random, source, seed))).orElse(null);
	}

	private @Nullable ChunkPos search(RandomState state, BiomeSource source, long seed) {
		BiomeResolver resolver = source.createUncachedResolver(state);
		Climate.Sampler climate = state.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		RandomSource random = RandomSource.create(seed ^ this.salt * 0x9E3779B97F4A7C15L);
		ChunkPos best = null;
		double most = 0.0;
		for (int i = 0; i < TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0, far = Math.sqrt(Mth.lerp(random.nextDouble(), (double)this.near * this.near, (double)this.far * this.far));
			int bx = this.x + (int)(Math.cos(angle) * far), bz = this.z + (int)(Math.sin(angle) * far);
			int right = 0, read = 0;
			double flat = 0.0;
			for (int p = 0; p <= POINTS * 2; p++) {
				double a = Math.PI * 2.0 * p / POINTS, r = p == 0 ? 0.0 : p <= POINTS ? this.round * 0.5 : this.round;
				int qx = bx + (int)(Math.cos(a) * r) >> 2, qz = bz + (int)(Math.sin(a) * r) >> 2;
				right += this.biomes.contains(resolver.getNoiseBiome(qx, READ_Y >> 2, qz)) ? 1 : 0;
				flat += Climate.unquantizeCoord(climate.sample(qx, READ_Y >> 2, qz).erosion());
				read++;
			}
			double share = (double)right / read, score = share + flat / read * 0.1;
			if (share >= LEAST && score > most) {
				best = new ChunkPos(bx >> 4, bz >> 4);
				most = score;
			}
		}
		return best;
	}

	@Override
	public MapCodec<? extends StructurePlacement> codec() {
		return CODEC;
	}

	// FrozenLib (in the pack, for Luna Slimes) calls these three on every structure set's placement while the datapacks
	// load, and a placement class without its own throws an AssertionError there and the server won't start. Matched by
	// name (FrozenLib isn't on our compile path). No mod in the pack adds generation conditions, so they hold nothing.

	public void frozenLib$addGenerationConditions(List<?> conditions) {
	}

	public List<?> frozenLib$getGenerationConditions() {
		return List.of();
	}

	public void frozenLib$addExclusions(List<?> exclusions) {
	}

	// ---- asking for it ------------------------------------------------------------------------------------------------

	/** Where the build of structure set {@code set} stands in the Overworld {@code level} (its middle column, at the sea's height), or null. */
	static @Nullable BlockPos find(ServerLevel level, Identifier set) {
		StructureSet found = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(set);
		if (found == null || !(found.placement() instanceof Lone lone)) {
			return null;
		}
		Stacked.Ground ground = Stacked.overworldGround(level);
		ChunkPos spot = lone.spot(ground.randomState(), ground.generator().getBiomeSource(), ground.structures().getLevelSeed());
		return spot == null ? null : new BlockPos(spot.getMiddleBlockX(), level.getSeaLevel(), spot.getMiddleBlockZ());
	}

	/** Whether the ground {@code context} would start a structure on is kept for a lone build. */
	public static boolean taken(Structure structure, Structure.GenerationContext context) {
		if (structure instanceof MapBuilds.Site || structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return false;
		}
		int bx = context.chunkPos().getMiddleBlockX(), bz = context.chunkPos().getMiddleBlockZ();
		for (Lone lone : ALL.computeIfAbsent(context.registryAccess(), Lone::all)) {
			if (lone.reaches(bx, bz, lone.round)) {
				ChunkPos spot = lone.spot(context.randomState(), context.biomeSource(), context.seed());
				if (spot != null && Mth.square((double)spot.getMiddleBlockX() - bx) + Mth.square((double)spot.getMiddleBlockZ() - bz) < Mth.square(lone.round + 48.0)) {
					return true;
				}
			}
		}
		return false;
	}

	private static List<Lone> all(RegistryAccess registries) {
		List<Lone> out = new ArrayList<>();
		registries.lookupOrThrow(Registries.STRUCTURE_SET).forEach(set -> {
			if (set.placement() instanceof Lone lone && out.stream().noneMatch(l -> l.salt == lone.salt)) {
				out.add(lone);
			}
		});
		return List.copyOf(out);
	}
}
