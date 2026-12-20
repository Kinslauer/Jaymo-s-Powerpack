package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * (0.6.3) No building floats: when any mod's surface structure is placed in a chunk, every column of a piece whose
 * lowest blocks hang over a small drop (up to {@link #DEPTH_MAX} of open air before natural ground) is filled down to
 * the ground with that ground (dirt under grass). Docks over water, bridges over deep gaps and sky structures are left
 * alone: a column over water, or with no ground within reach, isn't filled. Street pieces that follow the terrain are
 * skipped. Run from {@code StructureStartMixin} after the chunk's pieces are placed.
 * <p>
 * Andy (2026-12-20, a terraced mountain town at spawn): buildings "generated on floating cliffs and platforms that
 * should have collapsed as blocks dont have their own gravity, unless the aether or magical floating islands and the
 * steampunk". A big jigsaw town laid over a valley sets its rooms' floors at one height and the land falls away 15 to 30
 * blocks under them. So a piece whose bottom is a floor (most of its columns here end in a full block, {@link #FLOOR_SHARE})
 * is also filled over a deep drop, down to {@link #DEEP_MAX}: earth for {@link #EARTH} blocks under the floor where the
 * ground below is earth, stone under that, so it stands as a cliff. Left alone as before: bridges ({@link #OPEN_SPANS} in
 * the piece's name), floating islands and sky pieces (the same names, or no natural ground within reach), and the stacked
 * worlds above the Overworld's own height.
 */
public final class Foundations {
	/** The deepest gap filled under a piece; how many of a piece's lowest layers are looked in for its bottom block. */
	static final int DEPTH_MAX = 6, BOTTOM_LAYERS = 3;
	/** The deepest drop filled under a piece whose bottom is a floor; how many blocks under it are earth (over earthy ground). */
	static final int DEEP_MAX = 40, EARTH = 3;
	/** The share of a piece's columns (in this chunk) that must end in a full block for it to count as standing on a floor. */
	static final float FLOOR_SHARE = 0.6F;
	/** Pieces meant to span open air: never filled deep. Matched in the piece's template name and the structure's id. */
	static final String[] OPEN_SPANS = {"bridge", "island", "floating", "sky", "cloud", "balloon", "airship"};
	/** The Overworld's own top; the stacked worlds above it are left alone. */
	static final int OVERWORLD_TOP = 320;

	private Foundations() {
	}

	public static void fill(WorldGenLevel level, Structure structure, List<StructurePiece> pieces, BoundingBox chunk) {
		if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return;
		}
		for (StructurePiece piece : pieces) {
			BoundingBox box = piece.getBoundingBox();
			if (!box.intersects(chunk) || box.minY() - DEPTH_MAX <= level.getMinY() || (piece instanceof PoolElementStructurePiece pool
				&& pool.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING)) {
				continue;
			}
			int x0 = Math.max(box.minX(), chunk.minX()), x1 = Math.min(box.maxX(), chunk.maxX());
			int z0 = Math.max(box.minZ(), chunk.minZ()), z1 = Math.min(box.maxZ(), chunk.maxZ());
			int depth = deep(level, structure, piece, box, x0, x1, z0, z1) ? DEEP_MAX : DEPTH_MAX;
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					column(level, box, x, z, depth);
				}
			}
		}
	}

	/** Whether {@code piece} may be filled under over a deep drop: a floor of a building, not a span over open air. */
	private static boolean deep(WorldGenLevel level, Structure structure, StructurePiece piece, BoundingBox box, int x0, int x1, int z0, int z1) {
		if (box.minY() >= OVERWORLD_TOP || box.minY() - DEEP_MAX <= level.getMinY() || !(piece instanceof PoolElementStructurePiece pool)) {
			return false;
		}
		String name = (pool.getElement().toString() + " " + level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
			.getKey(structure)).toLowerCase(java.util.Locale.ROOT);
		for (String open : OPEN_SPANS) {
			if (name.contains(open)) {
				return false;
			}
		}
		int columns = 0, floored = 0;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				columns++;
				if (bottom(level, box, x, z) != null) {
					floored++;
				}
			}
		}
		return columns > 0 && floored >= columns * FLOOR_SHARE;
	}

	/** The piece's lowest full block in column x/z (in its {@link #BOTTOM_LAYERS} lowest layers), or null. */
	private static @org.jspecify.annotations.Nullable BlockPos bottom(WorldGenLevel level, BoundingBox box, int x, int z) {
		for (int y = box.minY(); y < box.minY() + BOTTOM_LAYERS && y <= box.maxY(); y++) {
			BlockPos at = new BlockPos(x, y, z);
			if (level.getBlockState(at).isCollisionShapeFullBlock(level, at)) {
				return at;
			}
		}
		return null;
	}

	/** Fills the drop under the piece's lowest full block in column x/z, if it's a drop of air (up to {@code depth}) onto natural ground. */
	private static void column(WorldGenLevel level, BoundingBox box, int x, int z, int depth) {
		BlockPos bottom = bottom(level, box, x, z);
		if (bottom == null) {
			return;
		}
		for (int d = 1; d <= depth + 1; d++) {
			BlockPos at = bottom.below(d);
			BlockState s = level.getBlockState(at);
			if (!s.getFluidState().isEmpty()) {
				return;
			}
			if (s.isAir() || s.canBeReplaced()) {
				continue;
			}
			if (d == 1 || !s.isCollisionShapeFullBlock(level, at) || !Castle.natural(s) || s.is(net.minecraft.tags.BlockTags.LEAVES)
				|| s.is(net.minecraft.tags.BlockTags.LOGS)) {
				return;
			}
			BlockState fill = filler(s);
			// a deep drop: earth just under the floor, stone under that (the ground's own stone if it's stone)
			BlockState under = d - 1 > DEPTH_MAX && fill.is(Blocks.DIRT) ? Blocks.STONE.defaultBlockState() : fill;
			for (int k = 1; k < d; k++) {
				level.setBlock(bottom.below(k), k <= EARTH ? fill : under, Block.UPDATE_CLIENTS);
			}
			return;
		}
	}

	/** What a gap over {@code ground} is filled with: dirt under grass and the like, else the ground itself. */
	private static BlockState filler(BlockState ground) {
		return ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL) || ground.is(Blocks.MYCELIUM) || ground.is(Blocks.DIRT_PATH)
			|| ground.is(Blocks.SNOW_BLOCK) ? Blocks.DIRT.defaultBlockState() : ground;
	}
}
