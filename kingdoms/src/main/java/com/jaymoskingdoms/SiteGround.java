package com.jaymoskingdoms;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Whether a seat may be raised on a site: its builders clear the land from the floor up over the whole of it
 * ({@link GrandSeats#clear}), so a site is turned down if that would cut through anything. Andy, 2026-12-23, waking in a
 * trench beside Selcrest's seat, half of it sliced off by the pattern books' Lost Castle raised beside the town on the
 * sea: "these kingdoms are meant to be generated as if its inhabitants built every building. they would never chop one in
 * half like this". So a site is refused if, within {@link #GAP} of it:
 * <ul>
 * <li>any piece of a structure the world made (a house, a tower, a buried room, a ruin; not a street) stands from a
 * little under its floor to as high as it is cleared;</li>
 * <li>a building a realm holds stands ({@link Holds}), or a city wall's ring crosses it;</li>
 * <li>water stands at or over its floor (it would flood in), or more than {@link #WATER_SHARE} of it is water (a seat
 * is built on land, never out on the sea);</li>
 * <li>more than {@link #BUILT_SHARE} of its ground is something someone built;</li>
 * <li>the ground under its trees rises more than {@link #CUT_MAX} over its floor (a hill would be cut away; what is
 * cut is banked back from it, {@link GrandSeats#clear}).</li>
 * </ul>
 */
final class SiteGround {
	/** How far round the site nothing may stand: as far as the cut land is banked back from it. */
	static final int GAP = GrandSeats.BANK + 1;
	/** A structure's pieces this far under the floor and lower are left be (mineshafts, deep dungeons). */
	static final int BELOW = 12;
	/** The most of a site that may be water, and that may be built on. */
	static final double WATER_SHARE = 0.04, BUILT_SHARE = 0.02;
	/** The most the ground may rise over the floor. */
	static final int CUT_MAX = 8;

	/** What a site must keep clear of. */
	enum Need {
		/** Buildings, walls, water and hills. */
		WHOLE,
		/** Buildings and walls: a seat that has to stand somewhere may be dug into a hill or stand by water. */
		NOTHING_BUILT
	}

	private SiteGround() {
	}

	/**
	 * Why a seat {@code half} either way of {@code center}, its floor at {@code floor} (the first air over the land), can't
	 * be raised there by {@code need}; null if it can.
	 */
	static @Nullable String unfit(ServerLevel level, BlockPos center, int half, int floor, Need need) {
		int x0 = center.getX() - half - GAP, x1 = center.getX() + half + GAP, z0 = center.getZ() - half - GAP, z1 = center.getZ() + half + GAP;
		if (Holds.guarded(level.getServer(), x0, z0, x1, z1, 0)) {
			return "a realm's building stands there";
		}
		String piece = piece(level, x0, z0, x1, z1, floor);
		if (piece != null) {
			return piece;
		}
		return land(level, center, half, floor, GAP, need);
	}

	/** The structure piece (or city wall) a clearing of {@code x0..x1, z0..z1} from {@code floor} up would cut; null if none. */
	private static @Nullable String piece(ServerLevel level, int x0, int z0, int x1, int z1, int floor) {
		BoundingBox clearing = new BoundingBox(x0, floor - BELOW, z0, x1, floor + GrandSeats.CLEAR_MAX, z1);
		Set<StructureStart> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
			for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
				LevelChunk here = level.getChunkSource().getChunkNow(cx, cz);
				if (here == null) {
					// (land not made: nothing stands on it yet)
					continue;
				}
				for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
					for (long ref : e.getValue()) {
						ChunkPos from = ChunkPos.unpack(ref);
						ChunkAccess origin = level.getChunkSource().getChunkNow(from.x(), from.z());
						if (origin == null) {
							// (made before, so read back as far as its structures, never generated further here)
							origin = level.getChunk(from.x(), from.z(), ChunkStatus.STRUCTURE_STARTS, true);
						}
						StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
						if (start == null || !start.isValid() || !seen.add(start)) {
							continue;
						}
						String cut = cuts(start, clearing);
						if (cut != null) {
							return cut;
						}
					}
				}
			}
		}
		return null;
	}

	/** The piece of {@code start} (or its city wall) that {@code clearing} would cut, or null. */
	private static @Nullable String cuts(StructureStart start, BoundingBox clearing) {
		if (!start.getBoundingBox().intersects(clearing)) {
			return null;
		}
		for (StructurePiece p : start.getPieces()) {
			BoundingBox b = p.getBoundingBox();
			if (!b.intersects(clearing)) {
				continue;
			}
			String name = Seats.name(p);
			if (open(name)) {
				continue;
			}
			return "it would cut " + name;
		}
		CityWalls.Wall wall = CityWalls.wallOf(start);
		if (wall != null && crosses(wall.plan, clearing)) {
			return "it would cut a city wall";
		}
		return null;
	}

	/** A piece that is only open ground: a street, a road or a path, or the earth under a building. */
	static boolean open(String name) {
		return name.contains("street") || name.contains("road") || name.contains("/path") || name.contains("terminator") || GrandSeats.terrain(name);
	}

	/** {@code plan}'s ring runs through the rectangle {@code box} (some of its edge inside the wall, some out). */
	private static boolean crosses(CityWallPlan plan, BoundingBox box) {
		boolean in = false, out = false;
		for (int x = box.minX(); x <= box.maxX(); x += 4) {
			for (int z = box.minZ(); z <= box.maxZ(); z += 4) {
				if (plan.inside(x, z)) {
					in = true;
				} else {
					out = true;
				}
				if (in && out) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Why the land over {@code half} either way of {@code center} won't do for a seat floored at {@code floor}; null if it
	 * will. Its water and hill are looked for out to {@code gap} round it too (where the cut land is banked back, {@link
	 * #GAP}).
	 */
	static @Nullable String land(ServerLevel level, BlockPos center, int half, int floor, int gap, Need need) {
		int step = half > 10 ? 2 : 1;
		int samples = 0, water = 0, built = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = -half - gap; dx <= half + gap; dx += step) {
			for (int dz = -half - gap; dz <= half + gap; dz += step) {
				boolean on = Math.abs(dx) <= half + 1 && Math.abs(dz) <= half + 1;
				if (!Loaded.made(level, center.getX() + dx, center.getZ() + dz)) {
					if (on) {
						return "its land isn't made yet";
					}
					continue;
				}
				if (on) {
					samples++;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(dx, 0, dz));
				at.set(top.getX(), top.getY() - 1, top.getZ());
				if (!level.getFluidState(at).isEmpty()) {
					if (need == Need.WHOLE && at.getY() >= floor) {
						return "water stands over its floor at " + at.toShortString();
					}
					if (on) {
						water++;
					}
					continue;
				}
				// the ground under any tree
				BlockState state = level.getBlockState(at);
				for (int d = 0; d < 32 && (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)); d++) {
					at.move(0, -1, 0);
					state = level.getBlockState(at);
				}
				if (need == Need.WHOLE && at.getY() >= floor + CUT_MAX) {
					return "a hill would be cut away at " + at.toShortString();
				}
				if (on && !Castle.natural(state) && !state.is(Blocks.FARMLAND) && level.getFluidState(at).isEmpty()) {
					built++;
				}
			}
		}
		if (need == Need.WHOLE && water > samples * WATER_SHARE) {
			return "it is " + Math.round(water * 100.0 / samples) + "% water";
		}
		if (built > samples * BUILT_SHARE) {
			return "it is " + Math.round(built * 100.0 / samples) + "% built on";
		}
		return null;
	}
}
