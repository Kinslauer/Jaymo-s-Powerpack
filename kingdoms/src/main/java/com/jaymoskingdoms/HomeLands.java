package com.jaymoskingdoms;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): the heritages of a harsher land wake in it ("yes thats the point"). Each heritage's own land, as its
 * villages are of it ({@code LifeStory.villages}): the Frostborn's snow, the Dawnborn's desert (and, one in five, the
 * savanna), the savanna of the Beastfolk, Emberborn and Warrior-born, the taiga of the Stoneborn, Sylvan, Nightborn and
 * Hollow, and (his second round of picks) the coasts of the Tideborn, the jungles and swamps of the Rubber-folk. The Divine-born
 * (Andy: "strictly in the aether kingdoms/ villages") are at home only in the Aether ({@link Land#SKY}): one on the
 * Overworld is a fallen angel, and out of place anywhere there. Every other heritage is at home in the mild lands, anywhere; the Verdant go "any and
 * everywhere they please". The land is read ahead from the seed, as /locate reads it, to find the nearest of one; and
 * where someone stands, to say whether they're at home there ({@link #atHome}: villagers born to it, {@code
 * VillagerHeritage.roll}; and those out of it remarked on, {@link OutOfPlace}).
 */
public final class HomeLands {
	/** The heights a column's biomes are read at, from sea level (blocks): from just under it to high in the mountains. */
	static final int READ_FROM = -16, READ_TO = 192, READ_STEP = 32;
	/** Columns read at most in one search: past this it gives up (a server-thread search mustn't hold the server long). */
	static final int MOST_READS = 120_000;

	/** How near the sea a column must be to count as the coast (blocks). */
	static final int COAST_NEAR = 24;
	/** (Andy: "80/20 split desert and savanna") the share of Dawnborn starts that set out from the savanna instead. */
	static final float DAWN_SAVANNA = 0.2F;

	/** The lands of the harsher climates; anywhere none of them is, the mild lands. */
	public enum Land {
		SNOW, DESERT, SAVANNA, TAIGA, COAST, WET,
		/** The Aether, the Divine-born's (never one of the Overworld's lands). */
		SKY;

		/** Its name in line keys. */
		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private HomeLands() {
	}

	/** {@code kind}'s own land (a Dawnborn's first, the desert); null: the mild lands, at home anywhere. */
	public static @Nullable Land home(Heritage.@Nullable Kind kind) {
		if (kind == null) {
			return null;
		}
		return switch (kind) {
			case FROSTBORN -> Land.SNOW;
			case DAWNBORN -> Land.DESERT;
			case BEASTFOLK, EMBERBORN, WARRIORBORN -> Land.SAVANNA;
			case STONEBORN, SYLVAN, NIGHTBORN, HOLLOW -> Land.TAIGA;
			case TIDEBORN -> Land.COAST;
			case RUBBERFOLK -> Land.WET;
			case DIVINE -> Land.SKY;
			default -> null;
		};
	}

	/** Whether {@code land} is one of {@code kind}'s own (a Dawnborn has two, the desert and the savanna). */
	static boolean homeIs(Heritage.Kind kind, Land land) {
		return home(kind) == land || kind == Heritage.Kind.DAWNBORN && land == Land.SAVANNA;
	}

	/** The harsher lands {@code pos} is in (none: the mild lands). Read where the land is loaded or, past it, from the seed. */
	public static Set<Land> landsAt(Level level, BlockPos pos) {
		Set<Land> lands = EnumSet.noneOf(Land.class);
		Holder<Biome> biome = biome(level, pos);
		if (snowy(biome)) {
			lands.add(Land.SNOW);
		} else if (biome.is(BiomeTags.IS_TAIGA)) {
			lands.add(Land.TAIGA);
		}
		if (biome.is(ConventionalBiomeTags.IS_DESERT)) {
			lands.add(Land.DESERT);
		}
		if (biome.is(BiomeTags.IS_SAVANNA) || biome.is(ConventionalBiomeTags.IS_SAVANNA)) {
			lands.add(Land.SAVANNA);
		}
		if (wet(biome)) {
			lands.add(Land.WET);
		}
		if (coast(level, pos, biome)) {
			lands.add(Land.COAST);
		}
		return lands;
	}

	/** Whether {@code kind} is at home at {@code pos}: one of the mild lands' (and the Verdant) anywhere, the rest in their own land. */
	public static boolean atHome(Heritage.Kind kind, Level level, BlockPos pos) {
		if (home(kind) == null) {
			return true;
		}
		if (kind == Heritage.Kind.DIVINE) {
			return SkyFolk.at(level, pos);
		}
		for (Land land : landsAt(level, pos)) {
			if (homeIs(kind, land)) {
				return true;
			}
		}
		return false;
	}

	/** The jungles and the swamps. */
	static boolean wet(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_JUNGLE) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP) || biome.is(ConventionalBiomeTags.IS_SWAMP);
	}

	/** The beach or the sea, at {@code pos} or within {@link #COAST_NEAR} of it (a coastal village stands back from the sand). */
	static boolean coast(Level level, BlockPos pos, Holder<Biome> biome) {
		if (shore(biome)) {
			return true;
		}
		for (int[] d : new int[][] {{COAST_NEAR, 0}, {-COAST_NEAR, 0}, {0, COAST_NEAR}, {0, -COAST_NEAR}}) {
			if (shore(biome(level, pos.offset(d[0], 0, d[1])))) {
				return true;
			}
		}
		return false;
	}

	/** The biome at {@code pos}, without loading or making land for it on the server ({@link Loaded#biome}). */
	private static Holder<Biome> biome(Level level, BlockPos pos) {
		return level instanceof ServerLevel server ? Loaded.biome(server, pos) : level.getBiome(pos);
	}

	private static boolean shore(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_OCEAN) || biome.is(ConventionalBiomeTags.IS_BEACH);
	}

	/**
	 * The land {@code kind} sets out from at the start: {@link #of}, but a Dawnborn one in five ({@link #DAWN_SAVANNA})
	 * from the savanna. Null: the mild lands.
	 */
	public static @Nullable Predicate<Holder<Biome>> startLand(Heritage.@Nullable Kind kind, RandomSource random) {
		if (kind == Heritage.Kind.DAWNBORN && random.nextFloat() < DAWN_SAVANNA) {
			return b -> b.is(BiomeTags.IS_SAVANNA) || b.is(ConventionalBiomeTags.IS_SAVANNA);
		}
		return of(kind);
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
			// (round two) the sand of the coasts, and the jungles and swamps (a Divine-born's is the Aether: no Overworld start for it)
			case TIDEBORN -> b -> b.is(BiomeTags.IS_BEACH) && !snowy(b);
			case RUBBERFOLK -> HomeLands::wet;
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
