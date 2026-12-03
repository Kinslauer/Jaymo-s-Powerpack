package com.jaymoskingdoms;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): the heritages of a harsher land wake in it ("yes thats the point"). Each heritage's own land, as its
 * villages are of it ({@code LifeStory.villages}): the Frostborn's snow, the Dawnborn's desert, the savanna of the Beastfolk,
 * Emberborn and Warrior-born, the taiga of the Stoneborn, Sylvan, Nightborn and Hollow. Every other heritage is at home in
 * the mild lands, anywhere. And the land read ahead from the seed, as /locate reads it, to find the nearest of one.
 */
public final class HomeLands {
	/** The heights a column's biomes are read at, from sea level (blocks): from just under it to high in the mountains. */
	static final int READ_FROM = -16, READ_TO = 192, READ_STEP = 32;
	/** Columns read at most in one search: past this it gives up (a server-thread search mustn't hold the server long). */
	static final int MOST_READS = 120_000;

	private HomeLands() {
	}

	/** {@code kind}'s own land, by its biome; null: the mild lands, at home anywhere. */
	public static @Nullable Predicate<Holder<Biome>> of(Heritage.@Nullable Kind kind) {
		if (kind == null) {
			return null;
		}
		return switch (kind) {
			case FROSTBORN -> HomeLands::snowy;
			case DAWNBORN -> b -> b.is(ConventionalBiomeTags.IS_DESERT);
			case BEASTFOLK, EMBERBORN, WARRIORBORN -> b -> b.is(BiomeTags.IS_SAVANNA) || b.is(ConventionalBiomeTags.IS_SAVANNA);
			case STONEBORN, SYLVAN, NIGHTBORN, HOLLOW -> b -> b.is(BiomeTags.IS_TAIGA) && !snowy(b);
			default -> null;
		};
	}

	/** Snow and ice lands. */
	static boolean snowy(Holder<Biome> biome) {
		return biome.is(ConventionalBiomeTags.IS_SNOWY) || biome.is(ConventionalBiomeTags.IS_ICY);
	}

	/**
	 * The nearest column to {@code from} ({@code y} 0) whose land the seed says is of {@code biome} at some height from sea
	 * level up ({@link #READ_FROM} to {@link #READ_TO}), and that {@code column} takes (null: any), looked for in square
	 * rings {@code step} apart out to {@code radius}; {@code madeOnly}: only in the land Chunky has made ({@link Pregen}).
	 * Nothing is made or loaded to read it. Null: none that near.
	 */
	static @Nullable BlockPos nearest(ServerLevel level, BlockPos from, int radius, int step, boolean madeOnly, Predicate<Holder<Biome>> biome,
		@Nullable Predicate<BlockPos> column) {
		if (madeOnly && Pregen.of(level) == null) {
			// (no made land known: the searches past it that follow cover it)
			return null;
		}
		Stacked.Ground ground = Stacked.overworldGround(level);
		var biomes = ground.generator().getBiomeSource().createUncachedResolver(ground.randomState());
		int sea = ground.generator().getSeaLevel();
		int reads = 0;
		for (int r = 0; r <= radius; r += step) {
			for (int dz = -r; dz <= r; dz += Math.max(step, 1)) {
				boolean edge = Math.abs(dz) == r;
				for (int dx = -r; dx <= r; dx += Math.max(step, 1)) {
					if (!edge && Math.abs(dx) != r) {
						continue;
					}
					BlockPos at = new BlockPos(from.getX() + dx, 0, from.getZ() + dz);
					if (madeOnly && !Pregen.inside(level, at) || !level.getWorldBorder().isWithinBounds(at)) {
						continue;
					}
					if (++reads > MOST_READS) {
						return null;
					}
					int qx = QuartPos.fromBlock(at.getX()), qz = QuartPos.fromBlock(at.getZ());
					for (int y = sea + READ_FROM; y <= sea + READ_TO; y += READ_STEP) {
						if (biome.test(biomes.getNoiseBiome(qx, QuartPos.fromBlock(y), qz))) {
							if (column == null || column.test(at)) {
								return at;
							}
							break;
						}
					}
				}
				if (r == 0) {
					break;
				}
			}
		}
		return null;
	}

	/** The height of the ground at {@code (x, z)} as the seed makes it (above sea level, blocks), nothing made to read it. */
	static int heightAboveSea(ServerLevel level, int x, int z) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		return ground.generator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ground.heights(), ground.randomState())
			- ground.generator().getSeaLevel();
	}
}
