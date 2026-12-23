package com.jaymoskingdoms;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * A real capital for the teaser's city shots ({@code films.LoreFilms#TEASER_CITY}; Andy, 2026-12-23: the teaser's sets are
 * "In real places of a world prepared for filming: a real capital, a real sea, the real Aether"). The film is told only
 * where the capital's own places are, as numbers ({@link #site}): the bell in its square, where its ruler stands at the
 * throne, the keep's door, its hall and its cellar, and the gate in its wall that lies across the square from the keep.
 * Everything else the film reads from the blocks themselves, on the player's game.
 */
public final class FilmCity {
	/** Where each place starts in a site's numbers (x, y, z each), the way the gate faces out, and how many numbers there are. */
	public static final int BELL = 0, THRONE = 3, DOOR = 6, HALL = 9, CELLAR = 12, GATE = 15, GATE_OUT = 18, SIZE = 19;
	/** {@link #GATE_OUT} of a capital no wall rings (or whose wall isn't loaded to be read). */
	public static final int NO_WALL = -1;
	/** A capital this near the player is the one they stand in; the finder looks this far for one (blocks). */
	public static final double NEAR = 200.0;
	public static final int FARTHEST = 12000;

	private FilmCity() {
	}

	/** The finder reads the land of this many of the nearest capitals, looking for one a wall rings. */
	static final int LOOKED_AT = 12;

	/**
	 * The nearest capital to {@code from} within {@code within} blocks that the city shots can be set in: a kingdom that
	 * stands, with a keep (a throne to film). A fiefdom's seat only where no kingdom is in reach.
	 */
	public static @Nullable Faction capital(ServerLevel level, BlockPos from, double within) {
		List<Faction> realms = capitals(level, from, within);
		return realms.isEmpty() ? null : realms.get(0);
	}

	/**
	 * The capital the finder takes a player to: of the {@link #LOOKED_AT} nearest within {@code within} blocks, the
	 * nearest a city wall rings (the first shot goes in under its gate), kingdoms before fiefdoms; the nearest of all where
	 * none of them is walled. Each one's seat is loaded to be read (a command's doing, once: never in play).
	 */
	public static @Nullable Faction finest(ServerLevel level, BlockPos from, double within) {
		List<Faction> realms = capitals(level, from, within);
		Faction walled = null;
		for (Faction f : realms.subList(0, Math.min(LOOKED_AT, realms.size()))) {
			boolean ringed = walled(level, f);
			JaymosKingdoms.LOGGER.info("city finder: {} ({}) {} blocks off, {}", f.name(), f.type(), Math.round(far(f, from)), ringed ? "walled" : "no wall");
			if (ringed && (walled == null || walled.type() != FactionType.KINGDOM && f.type() == FactionType.KINGDOM)) {
				walled = f;
			}
		}
		return walled != null ? walled : realms.isEmpty() ? null : realms.get(0);
	}

	private static List<Faction> capitals(ServerLevel level, BlockPos from, double within) {
		if (level != Factions.level(level.getServer())) {
			return List.of();
		}
		return Factions.all(level.getServer()).stream()
			.filter(f -> f.type().isRealm() && !f.fallen() && Factions.keep(level.getServer(), f.id()) != null && far(f, from) <= within)
			.sorted(Comparator.<Faction>comparingInt(f -> f.type() == FactionType.KINGDOM ? 0 : 1).thenComparingDouble(f -> far(f, from)))
			.toList();
	}

	/** Whether a city wall rings {@code f}'s seat, its land (and the land its town was laid out from) loaded to be read. */
	private static boolean walled(ServerLevel level, Faction f) {
		BlockPos seat = f.seat();
		for (LongSet starts : level.getChunk(seat.getX() >> 4, seat.getZ() >> 4).getAllReferences().values()) {
			for (long start : starts) {
				ChunkPos at = ChunkPos.unpack(start);
				level.getChunk(at.x(), at.z());
			}
		}
		return CityWalls.around(level, seat) != null;
	}

	/** How far {@code f}'s bell is from {@code from}, over the ground (blocks). */
	public static double far(Faction f, BlockPos from) {
		double dx = f.seat().getX() - from.getX(), dz = f.seat().getZ() - from.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/**
	 * {@code f}'s places as the film is told them, or null if it has no keep. The gate is the one whose way in runs
	 * most nearly on toward the keep's door past the bell; {@link #NO_WALL} where no wall rings the city or its land isn't
	 * loaded.
	 */
	public static int @Nullable [] site(ServerLevel level, Faction f) {
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep == null) {
			return null;
		}
		int[] site = new int[SIZE];
		put(site, BELL, f.seat());
		put(site, THRONE, keep.throne());
		put(site, DOOR, keep.gate());
		put(site, HALL, keep.hall());
		put(site, CELLAR, keep.cellar());
		site[GATE_OUT] = NO_WALL;
		CityWallPlan plan = Loaded.made(level, f.seat()) ? CityWalls.around(level, f.seat()) : null;
		if (plan != null && plan.gateCount() > 0) {
			BlockPos bell = f.seat(), door = keep.gate();
			double wayX = door.getX() - bell.getX(), wayZ = door.getZ() - bell.getZ(), way = Math.max(1.0E-3, Math.sqrt(wayX * wayX + wayZ * wayZ));
			int best = 0;
			double bestScore = -Double.MAX_VALUE;
			for (int g = 0; g < plan.gateCount(); g++) {
				int[] at = plan.gateAt(g, 0, 0);
				double inX = bell.getX() - at[0], inZ = bell.getZ() - at[1], in = Math.max(1.0E-3, Math.sqrt(inX * inX + inZ * inZ));
				double score = (inX * wayX + inZ * wayZ) / (in * way);
				if (score > bestScore) {
					bestScore = score;
					best = g;
				}
			}
			int[] at = plan.gateAt(best, 0, 0);
			site[GATE] = at[0];
			site[GATE + 1] = plan.gateFloor(best);
			site[GATE + 2] = at[1];
			site[GATE_OUT] = plan.gateOut(best);
		}
		return site;
	}

	private static void put(int[] site, int at, BlockPos pos) {
		site[at] = pos.getX();
		site[at + 1] = pos.getY();
		site[at + 2] = pos.getZ();
	}

	/**
	 * Somewhere to stand by {@code f}'s bell: the nearest column to it, a little off, with footing and two blocks of air
	 * under the open sky. The bell's own place if its land isn't loaded.
	 */
	public static BlockPos stand(ServerLevel level, Faction f) {
		BlockPos bell = f.seat();
		if (!Loaded.made(level, bell.getX() - 4, bell.getZ() - 4, bell.getX() + 4, bell.getZ() + 4)) {
			return bell;
		}
		BlockPos best = bell.above();
		double bestD = Double.MAX_VALUE;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				double d = dx * dx + dz * dz;
				if (d < 4.0 || d >= bestD) {
					continue;
				}
				int x = bell.getX() + dx, z = bell.getZ() + dz, y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				if (Math.abs(y - bell.getY()) > 3) {
					continue;
				}
				BlockState under = level.getBlockState(pos.set(x, y - 1, z));
				if (under.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP) && level.getBlockState(pos.set(x, y, z)).isAir()
					&& level.getBlockState(pos.set(x, y + 1, z)).isAir()) {
					best = new BlockPos(x, y, z);
					bestD = d;
				}
			}
		}
		return best;
	}
}
