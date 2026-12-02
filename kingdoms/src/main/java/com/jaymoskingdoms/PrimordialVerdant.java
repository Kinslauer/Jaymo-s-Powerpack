package com.jaymoskingdoms;

import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * Alex's Caves' Primordial Caves lie under the Verdant World, not the Overworld (Andy, 2026-12-01: "the primordial caves
 * should spawn on verdant instead, and be even larger"). {@link AlexsCavesCompat#keeps} turns every Overworld primordial
 * cell down, and here the Verdant World gets its own, much larger ones:
 * <ul>
 * <li>the Verdant World is cut into squares {@link #CELL} quarts across (2400 blocks); each holds one cavern round a
 * point somewhere near its middle, about {@link #RADIUS} quarts (640 blocks) out, each a little bigger or smaller
 * ({@link #SIZE_SPREAD}) and with a ragged edge ({@link #WOBBLE}). Alex's own in the Overworld were about 300 blocks
 * out, 900 apart;</li>
 * <li>only underground: from Alex's own depth for them ({@link #DEPTH_MIN}, a little below the surface) down.</li>
 * </ul>
 * {@code mixin/alexscaves/VerdantPrimordialMixin} puts the biome in the Verdant World's biome lookups. Alex's caves are
 * dug by structures that follow the biome (its Dino Bowl hollows), and its plants by the biome's features, so
 * {@link #setUp} adds the biome to the Verdant World's possible biomes as the server starts, as Alex's does for the
 * Overworld. Only new chunks are affected.
 */
public final class PrimordialVerdant {
	public static final ResourceKey<Biome> PRIMORDIAL_CAVES = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(AlexsCavesCompat.MOD_ID, "primordial_caves"));
	/** Alex's place for the Primordial Caves in its list of cave biomes (its rarity offset). */
	public static final int PRIMORDIAL_OFFSET = 1;
	static final ResourceKey<LevelStem> VERDANT = ResourceKey.create(Registries.LEVEL_STEM, Identifier.fromNamespaceAndPath("jaymospowers", "verdant_world"));
	/** One cavern per square this many quarts across. */
	static final int CELL = 600;
	/** A cavern's mean radius, in quarts. */
	static final double RADIUS = 160.0;
	/** How far a cavern's middle may stray from its square's middle, as a share of the square. */
	static final double JITTER = 0.3;
	/** Each cavern's radius is RADIUS times 1 - SIZE_SPREAD/2 up to 1 + SIZE_SPREAD/2. */
	static final double SIZE_SPREAD = 0.35;
	/** How ragged the edge is, as a share of the radius, and the edge noise's scale in quarts. */
	static final double WOBBLE = 0.15, WOBBLE_SCALE = 48.0;
	/** Alex's own depth range for the Primordial Caves. */
	static final float DEPTH_MIN = 0.15F, DEPTH_MAX = 1.5F;
	private static final SimplexNoise EDGE = new SimplexNoise(new LegacyRandomSource(0x9E1D0DA7L));

	private static volatile BiomeSource source;
	private static volatile Holder<Biome> biome;
	private static volatile long seed;

	private PrimordialVerdant() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(PrimordialVerdant::setUp);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			source = null;
			biome = null;
		});
	}

	private static void setUp(MinecraftServer server) {
		source = null;
		biome = null;
		try {
			var stem = server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).get(VERDANT).orElse(null);
			var holder = server.registryAccess().lookupOrThrow(Registries.BIOME).get(PRIMORDIAL_CAVES).orElse(null);
			if (stem == null || holder == null) {
				return;
			}
			BiomeSource verdant = stem.value().generator().getBiomeSource();
			if (verdant instanceof com.github.alexmodguy.alexscaves.server.level.biome.BiomeSourceAccessor expandable) {
				expandable.expandBiomesWith(Set.of(holder));
			}
			seed = server.getWorldGenSettings().options().seed();
			biome = holder;
			source = verdant;
		} catch (RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Could not move Alex's Primordial Caves to the Verdant World", e);
		}
	}

	/** The Verdant World's resolver with the Primordial Caves laid over it, or {@code base} for any other biome source. */
	public static BiomeResolver wrap(Object biomeSource, BiomeResolver base, Climate.Sampler sampler) {
		Holder<Biome> caves = biome;
		if (base == null || caves == null || biomeSource != source) {
			return base;
		}
		long s = seed;
		return (qx, qy, qz) -> inside(s, qx, qz) && underground(sampler, qx, qy, qz) ? caves : base.getNoiseBiome(qx, qy, qz);
	}

	private static boolean underground(Climate.Sampler sampler, int qx, int qy, int qz) {
		float depth = Climate.unquantizeCoord(sampler.sample(qx, qy, qz).depth());
		return depth >= DEPTH_MIN && depth <= DEPTH_MAX;
	}

	/** Whether quart column (qx, qz) lies inside one of the Verdant World's primordial caverns. */
	static boolean inside(long seed, int qx, int qz) {
		int cx = Math.floorDiv(qx, CELL), cz = Math.floorDiv(qz, CELL);
		double wobble = 1.0 + WOBBLE * EDGE.get(qx / WOBBLE_SCALE, qz / WOBBLE_SCALE);
		for (int i = cx - 1; i <= cx + 1; i++) {
			for (int j = cz - 1; j <= cz + 1; j++) {
				long h = mix(seed ^ (i * 0x9E3779B97F4A7C15L) ^ (j * 0xC2B2AE3D27D4EB4FL));
				double mx = (i + 0.5 + JITTER * (unit(h) * 2 - 1)) * CELL;
				double mz = (j + 0.5 + JITTER * (unit(h >>> 21) * 2 - 1)) * CELL;
				double r = RADIUS * (1.0 - SIZE_SPREAD / 2 + SIZE_SPREAD * unit(h >>> 42)) * wobble;
				double dx = qx - mx, dz = qz - mz;
				if (dx * dx + dz * dz < r * r) {
					return true;
				}
			}
		}
		return false;
	}

	/** The low 21 bits of {@code bits} as a number from 0 to 1. */
	private static double unit(long bits) {
		return (bits & 0x1FFFFFL) / (double)0x1FFFFF;
	}

	private static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}
}
