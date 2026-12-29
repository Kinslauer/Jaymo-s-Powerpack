package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Stacked;
import java.util.Arrays;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Where everything is in the {@link Spared}: the line, and the seven places by it, all measured from one middle. The middle is the
 * nearest spot to where our own world begins with dry, fairly level land under every one of them; it's looked for once, the first time
 * any of that land is wanted, and kept from then on ({@link #MIDDLE}). World generation asks from its own threads, so nothing here changes
 * once it's worked out.
 */
public final class SparedPlan {
	// ---- tuning ----
	/** The looks for a middle: how far apart (blocks), how many, and how many of them may have their ground read, which is slow. */
	private static final int STEP = 288, LOOKS = 400, READS = 14;
	/** The ground under a place may rise and fall this much, and stand this high over the sea, and be the best there is. */
	private static final int LEVEL = 18, HIGHEST = 60;
	/** How far the line sways either side of straight (blocks), in a long wave and a short one, and how long those are. */
	private static final double SWAY = 14.0, SWAY_SHORT = 6.0, WAVE = 170.0, WAVE_SHORT = 61.0;
	/** The road along the line lies this far east of it, and both roads are this wide either side of their middles. */
	static final int ROAD_OFF = 36, ROAD_HALF = 2;
	/** How far north and south of the middle the road along the line goes. */
	static final int ROAD_LONG = 430;

	/** On the Spared itself: its middle. */
	static final AttachmentType<BlockPos> MIDDLE = AttachmentRegistry.create(JaymosKingdoms.id("spared_middle"), b -> b.persistent(BlockPos.CODEC));

	/** A place: how far east and south of the middle it lies (east of the line itself, for {@code on} it), and how far round it the line leaves be. */
	public enum Place {
		/** The walled city that keeps the Roll. */
		CITY(252, 20, 120, false),
		/** Where the east's weapons are made. */
		FOUNDRY(270, 330, 60, false),
		/** Where the two sides meet to talk, on the line itself. */
		FIELD(0, -150, 34, true),
		/** The rocks a shot could come from. */
		RIDGE(-96, -236, 24, false),
		/** The free town, with no wall. */
		TOWN(-240, 30, 66, false),
		/** The gate to the prison. */
		PRISON(236, -336, 40, false),
		/** The way down to what's under the line. */
		UNDER(0, 196, 52, true);

		final int dx, dz, clear;
		final boolean on;

		Place(int dx, int dz, int clear, boolean on) {
			this.dx = dx;
			this.dz = dz;
			this.clear = clear;
			this.on = on;
		}
	}

	/** The land as it's laid out: the middle, and its sway. */
	public record Country(int x, int z, double turn) {
		/** Where the line runs, that far south. */
		public double line(double z) {
			double d = z - this.z;
			return this.x + SWAY * Math.sin(d / WAVE + this.turn) + SWAY_SHORT * Math.sin(d / WAVE_SHORT + this.turn * 2.7);
		}

		/** The chunk {@code place} is built from; its middle is the place's. */
		public ChunkPos chunk(Place place) {
			int z = this.z + place.dz;
			return new ChunkPos(Mth.floor((place.on ? this.line(z) : this.x) + place.dx) >> 4, z >> 4);
		}

		/** The middle of {@code place}. */
		public BlockPos at(Place place) {
			ChunkPos chunk = this.chunk(place);
			return new BlockPos(chunk.getMiddleBlockX(), 0, chunk.getMiddleBlockZ());
		}

		/** The place that starts in chunk (x, z), or null. */
		public @Nullable Place starting(int x, int z) {
			for (Place place : Place.values()) {
				ChunkPos chunk = this.chunk(place);
				if (chunk.x() == x && chunk.z() == z) {
					return place;
				}
			}
			return null;
		}

		/** How much of what the line does to the land it does at (x, z): none at a place, all a little way off one. */
		double wild(double x, double z) {
			double least = 1.0;
			for (Place place : Place.values()) {
				BlockPos at = this.at(place);
				least = Math.min(least, (Math.hypot(x - at.getX(), z - at.getZ()) - place.clear) / 14.0);
			}
			return Mth.clamp(least, 0.0, 1.0);
		}

		/** Where the road along the line runs, that far south. */
		double along(double z) {
			return this.line(z) + ROAD_OFF;
		}

		/** Where the road between the free town and the city's gate runs, that far east. */
		double across(double x) {
			BlockPos town = this.at(Place.TOWN), city = this.at(Place.CITY);
			double from = town.getX() + SparedDraw.TOWN_ROUND - 4.0, to = city.getX() - SparedDraw.WALL_X;
			double share = Mth.clamp((x - from) / (to - from), 0.0, 1.0);
			return Mth.lerp(share * share * (3.0 - 2.0 * share), town.getZ(), city.getZ() + SparedDraw.GATE_Z);
		}

		/** Whether (x, z) is on one of the two roads, or within {@code more} of it. */
		public boolean road(double x, double z, double more) {
			BlockPos town = this.at(Place.TOWN), city = this.at(Place.CITY);
			if (Math.abs(z - this.z) <= ROAD_LONG && Math.abs(x - this.along(z)) <= ROAD_HALF + more) {
				return true;
			}
			return x >= town.getX() + SparedDraw.TOWN_ROUND - 6 && x <= city.getX() - SparedDraw.WALL_X && Math.abs(z - this.across(x)) <= ROAD_HALF + more;
		}

		/** The gate in the city's west wall, just outside it. */
		public BlockPos gate() {
			return this.at(Place.CITY).offset(-SparedDraw.WALL_X - 3, 0, SparedDraw.GATE_Z);
		}

		/** Where the two roads cross. */
		public BlockPos cross() {
			double x = this.along(this.z), z = this.across(x);
			return BlockPos.containing(this.along(z), 0.0, z);
		}

		/** Whether any other building would be in the way at (x, z). */
		public boolean taken(double x, double z) {
			for (Place place : Place.values()) {
				BlockPos at = this.at(place);
				if (Math.hypot(x - at.getX(), z - at.getZ()) < place.clear + 70.0) {
					return true;
				}
			}
			return this.road(x, z, 24.0) || Math.abs(x - this.line(z)) < SparedLine.WIDE;
		}
	}

	private static volatile @Nullable Country now;
	private static volatile @Nullable ServerLevel level;

	private SparedPlan() {
	}

	static void begin(MinecraftServer server) {
		level = Spared.level(server);
		now = null;
	}

	static void end() {
		level = null;
		now = null;
	}

	/** The land as it's laid out (worked out the first time it's asked for), or null with no such land. From any thread. */
	public static @Nullable Country now() {
		Country known = now;
		return known != null || level == null ? known : find();
	}

	private static synchronized @Nullable Country find() {
		ServerLevel there = level;
		if (now != null || there == null) {
			return now;
		}
		BlockPos kept = there.getAttached(MIDDLE);
		if (kept == null) {
			BlockPos begins = there.getServer().overworld().getRespawnData().pos();
			kept = look(there, begins.getX(), begins.getZ());
			JaymosKingdoms.LOGGER.info("The Spared is laid out about {}, {}", kept.getX(), kept.getZ());
		}
		return now = country(kept.getX(), kept.getZ(), there.getSeed());
	}

	static Country country(int x, int z, long seed) {
		return new Country(x, z, Math.floorMod(seed * 31L + 7L, 6283L) / 1000.0);
	}

	/** On the server's own thread, with somebody there: the middle is kept. */
	static void keep(ServerLevel there) {
		Country known = now();
		if (known != null && !there.hasAttached(MIDDLE)) {
			there.setAttached(MIDDLE, new BlockPos(known.x(), 0, known.z()));
		}
	}

	/** Whose law holds at (x, z). */
	public static Spared.Side side(double x, double z) {
		Country known = now();
		return known == null || x >= known.line(z) ? Spared.Side.EAST : Spared.Side.WEST;
	}

	/** The nearest middle to (x, z) with good land under every place, or the best of those looked at. */
	private static BlockPos look(ServerLevel there, int x, int z) {
		Stacked.Ground ground = Stacked.ground(there, Spared.LEVEL);
		BiomeResolver biomes = ground.generator().getBiomeSource().createUncachedResolver(ground.randomState());
		int sea = ground.generator().getSeaLevel(), reads = 0;
		BlockPos best = null;
		double least = Double.MAX_VALUE;
		for (int n = 0; n < LOOKS && reads < READS; n++) {
			// (a square spiral, the nearest first)
			int ring = (int) Math.ceil((Math.sqrt(n + 1.0) - 1.0) / 2.0), side = ring == 0 ? 0 : (n - (2 * ring - 1) * (2 * ring - 1)) / (2 * ring);
			int along = ring == 0 ? 0 : (n - (2 * ring - 1) * (2 * ring - 1)) % (2 * ring);
			int ox = ring == 0 ? 0 : side == 0 ? ring : side == 1 ? ring - 1 - along : side == 2 ? -ring : along - ring + 1;
			int oz = ring == 0 ? 0 : side == 0 ? along - ring + 1 : side == 1 ? ring : side == 2 ? ring - 1 - along : -ring;
			Country one = country(x + ox * STEP, z + oz * STEP, there.getSeed());
			int wet = 0;
			for (Place place : Place.values()) {
				BlockPos at = one.at(place);
				int off = place.clear * 2 / 3;
				for (int[] d : new int[][] {{0, 0}, {-off, 0}, {off, 0}, {0, -off}, {0, off}}) {
					Holder<Biome> land = biomes.getNoiseBiome(QuartPos.fromBlock(at.getX() + d[0]), QuartPos.fromBlock(sea + 4), QuartPos.fromBlock(at.getZ() + d[1]));
					if (land.is(BiomeTags.IS_OCEAN) || land.is(BiomeTags.IS_RIVER) || land.is(BiomeTags.IS_MOUNTAIN)) {
						wet++;
					}
				}
			}
			if (best == null || wet == 0 || wet * 1000.0 < least) {
				double bad = wet * 1000.0;
				if (wet <= 2) {
					reads++;
					bad += rough(ground, one, sea);
				}
				if (bad < least) {
					least = bad;
					best = new BlockPos(one.x(), 0, one.z());
				}
				if (bad <= 0.0) {
					break;
				}
			}
		}
		return best;
	}

	/** How far {@code one}'s places are from standing on good ground: 0 when they all do. */
	private static double rough(Stacked.Ground ground, Country one, int sea) {
		double bad = 0.0;
		for (Place place : Place.values()) {
			BlockPos at = one.at(place);
			int off = place.clear * 2 / 3;
			int[] tops = Arrays.stream(new int[][] {{0, 0}, {-off, -off}, {off, -off}, {-off, off}, {off, off}})
				.mapToInt(d -> ground.generator().getBaseHeight(at.getX() + d[0], at.getZ() + d[1], Heightmap.Types.OCEAN_FLOOR_WG, ground.heights(), ground.randomState()))
				.sorted().toArray();
			bad += Math.max(0, tops[4] - tops[0] - LEVEL) + Math.max(0, sea + 1 - tops[0]) * 8.0 + Math.max(0, tops[2] - sea - HIGHEST);
		}
		return bad;
	}
}
