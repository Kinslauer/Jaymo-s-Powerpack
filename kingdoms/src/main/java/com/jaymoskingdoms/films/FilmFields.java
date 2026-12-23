package com.jaymoskingdoms.films;

import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Stacked;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import org.jspecify.annotations.Nullable;

/**
 * Finds ground for a film that is staged on the world's own land (Andy, of the teaser's frozen field: "Both: it plays
 * where I stand, and a second command finds a fitting place and takes me there"). The land is read as the world would
 * make it, so nothing has to be loaded to look: only what the terrain, the kind of country and the realms' borders tell.
 * What has been built or has grown there isn't seen from here (a village, each tree): the film leaves those standing,
 * so bare country is looked for first, and the asker looks the place over before recording.
 */
public final class FilmFields {
	/**
	 * The frozen field's reach from where its two lines meet (blocks): behind the men, ahead to where the orcs come from,
	 * and to the left and the right of the way the film faces.
	 */
	public static final int BACK = 50, AHEAD = 78, LEFT = 60, RIGHT = 26;
	/** Fields are looked for on rings about the asker, this far apart (and about this far apart along each ring), out to the farthest. */
	static final int RING = 96, FARTHEST = 1536;
	/** The most columns of land read in one search (each is the terrain's own arithmetic, a fraction of a millisecond). */
	static final int MOST_COLUMNS = 6000;
	/** How much of a search may go on a better field in country where trees grow, once one is in hand; the rest is for bare country alone. */
	static final int AMONG_TREES = MOST_COLUMNS / 3;
	/** How far the land may rise or fall from where the lines meet: where they fight, behind the men, and toward the orcs' end. */
	static final int LEVEL = 3, LEVEL_BEHIND = 6, FAR_FALL = 4, FAR_RISE = 22;
	/** Where the fighting is (blocks behind and ahead of the meeting), where the far end begins, and the rise there that makes it the orcs' hill. */
	static final int FIGHT_BACK = 30, FIGHT_AHEAD = 22, FAR_FROM = 52, HILL = 5;
	/** A field keeps this far from any realm's land or seat. */
	static final double CLEAR_OF_REALMS = 64.0;

	private FilmFields() {
	}

	/**
	 * A field, whether its far end rises, and whether it lies in bare country (grassland, snowfield or desert, where next
	 * to nothing stands taller than a man) and not in country where scattered trees grow (a savanna, a mountain meadow).
	 */
	public record Field(BlockPos at, boolean hill, boolean bare) {
	}

	/**
	 * Open, dry, fairly level land for the frozen field, facing east (so a dawn sun stands behind the orcs): the nearest
	 * bare field to {@code from} whose far end rises into a hill, or failing that the nearest bare one that is level all
	 * the way, or failing that one in country where scattered trees grow (with a hill, if one is soon found); null when
	 * none is found within reach. {@code at} is where the lines meet, a block above the ground.
	 */
	public static @Nullable Field frozenField(ServerLevel level, BlockPos from) {
		Stacked.Ground ground = Stacked.overworldGround(level);
		Look look = new Look(level, ground.generator(), ground.randomState(), ground, ground.generator().getBiomeSource().createUncachedResolver(ground.randomState()),
			ground.generator().getSeaLevel() + 1);
		Field best = null;
		for (int r = RING; r <= FARTHEST && look.columns < MOST_COLUMNS; r += RING) {
			int n = Math.max(6, (int)(Mth.TWO_PI * r / RING));
			for (int i = 0; i < n && look.columns < MOST_COLUMNS; i++) {
				double a = Mth.TWO_PI * i / n;
				int x = from.getX() + (int)Math.round(Math.cos(a) * r), z = from.getZ() + (int)Math.round(Math.sin(a) * r);
				// (with a field among trees in hand, more of those are only worth reading for a hill, and not for long)
				int fit = look.fit(x, z, best != null && (best.hill() || look.columns > AMONG_TREES));
				if (fit == 0) {
					continue;
				}
				Field field = new Field(new BlockPos(x, look.high(x, z) + ground.shift() + 1, z), (fit & HILLED) != 0, (fit & BARE) != 0);
				if (field.hill() && field.bare()) {
					return field;
				}
				if (best == null || worth(field) > worth(best)) {
					best = field;
				}
			}
		}
		return best;
	}

	/** What {@link Look#fit} tells of a field that will do: its far end rises, it lies in bare country. */
	static final int FITS = 1, HILLED = 2, BARE = 4;

	/** Bare country counts for more than a hill: trees stand in the middle of the lines, and without a hill the orcs only come across the flat. */
	private static int worth(Field field) {
		return (field.bare() ? 2 : 0) + (field.hill() ? 1 : 0);
	}

	/** One search: the land as the world would make it, and how much of it has been read. */
	private static final class Look {
		final ServerLevel level;
		final ChunkGenerator generator;
		final RandomState state;
		final Stacked.Ground ground;
		final BiomeResolver biomes;
		final int dry;
		int columns;

		Look(ServerLevel level, ChunkGenerator generator, RandomState state, Stacked.Ground ground, BiomeResolver biomes, int dry) {
			this.level = level;
			this.generator = generator;
			this.state = state;
			this.ground = ground;
			this.biomes = biomes;
			this.dry = dry;
		}

		int high(int x, int z) {
			this.columns++;
			return this.generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, this.ground.heights(), this.state);
		}

		/** The land's height at {@code x, z}, or the lowest there is when it lies under water. */
		int dryHigh(int x, int z) {
			this.columns++;
			return this.generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, this.ground.heights(), this.state) < this.dry ? Integer.MIN_VALUE : high(x, z);
		}

		/**
		 * The country at {@code x, y, z}: 0 no place for the field (a wood to run through, a swamp, a shore, a realm's
		 * land), {@link #FITS} open, with {@link #BARE} where next to nothing stands taller than a man.
		 */
		int country(int x, int y, int z) {
			Holder<Biome> biome = this.biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
			if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(BiomeTags.IS_TAIGA) || biome.is(ConventionalBiomeTags.IS_SWAMP)
				|| biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)
				|| Factions.around(this.level.getServer(), this.level, new BlockPos(x, y + this.ground.shift(), z), CLEAR_OF_REALMS) != null) {
				return 0;
			}
			return biome.is(ConventionalBiomeTags.IS_PLAINS) || biome.is(ConventionalBiomeTags.IS_SNOWY_PLAINS) || biome.is(ConventionalBiomeTags.IS_DESERT)
				? FITS | BARE : FITS;
		}

		/**
		 * The field with its lines meeting at {@code x, z}, facing east: 0 it won't do (or it isn't bare and only bare
		 * country is wanted), else {@link #FITS} with {@link #HILLED} for a hill at the far end and {@link #BARE} when
		 * the fighting is all in bare country.
		 */
		int fit(int x, int z, boolean onlyBare) {
			int h = dryHigh(x, z);
			int country = h == Integer.MIN_VALUE ? 0 : country(x, h, z);
			if (country == 0 || onlyBare && (country & BARE) == 0) {
				return 0;
			}
			// first the four corners of where they fight (most ground fails here, cheaply)
			for (int dx : new int[] {-FIGHT_BACK, FIGHT_AHEAD}) {
				for (int dz : new int[] {-LEFT + 12, RIGHT - 12}) {
					int c = dryHigh(x + dx, z + dz);
					int there = c == Integer.MIN_VALUE || Math.abs(c - h) > LEVEL ? 0 : country(x + dx, c, z + dz);
					country &= there;
					if (there == 0 || onlyBare && (country & BARE) == 0) {
						return 0;
					}
				}
			}
			for (int dx = -BACK; dx < FAR_FROM; dx += 12) {
				int most = dx < -FIGHT_BACK ? LEVEL_BEHIND : dx <= FIGHT_AHEAD ? LEVEL : LEVEL_BEHIND;
				for (int dz = -LEFT; dz <= RIGHT; dz += 12) {
					if (Math.abs(dryHigh(x + dx, z + dz) - h) > most) {
						return 0;
					}
				}
			}
			int rise = 0, n = 0;
			for (int dx = FAR_FROM; dx <= AHEAD; dx += 12) {
				for (int dz = -LEFT + 10; dz <= RIGHT - 6; dz += 16) {
					int c = dryHigh(x + dx, z + dz);
					if (c - h < -FAR_FALL || c - h > FAR_RISE) {
						return 0;
					}
					rise += c - h;
					n++;
				}
			}
			return rise >= HILL * n ? country | HILLED : country;
		}
	}
}
