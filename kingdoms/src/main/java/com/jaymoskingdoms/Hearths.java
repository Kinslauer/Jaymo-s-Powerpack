package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/**
 * (0.7.54) Village fires get a stone hearth and a chimney when the village generates. Villages (vanilla's and the
 * ones Epic Structures swaps in) put campfires and netherrack fires inside wooden houses, which burned down under our
 * fire rules (a burning corpse lights what it lies by, like lava). Every campfire, fire or lava pool inside a village
 * piece gets:
 * <ul>
 * <li>a hearth: whatever catches (planks, logs, wool, hay, leaves...) within {@link #HEARTH} blocks of it, and in the
 * floor within {@link #APRON}, becomes stone brick of the same shape (stairs stay stairs, slabs stay slabs); carpets
 * near it are taken up;</li>
 * <li>if there's a roof over it, a chimney (not for a campfire in a big room, a hall: {@link Flues#bigRoom}; its
 * hearth only): a stone brick hood from two blocks above the fire up through the roof,
 * standing {@link #STACK} blocks proud of the roof, open at the top.</li>
 * <li>(0.7.90) a clear flue: everything straight over the fire (a ceiling, floors, the roof) is cut away, so its smoke
 * (Advanced Chimneys' poisons whoever breathes it) rises out instead of filling the house. A fire too deep under a
 * building for a chimney still gets {@link #FLUE_LEAST} blocks cut clear over it.</li>
 * </ul>
 * Fires side by side (a raft's row of cooking fires, Tidal Towns') share one chimney: a fire touching one that already has
 * its chimney gets only its hearth, and a fire whose "roof" is a neighbour's hood (stone brick from two blocks over it)
 * gets none. Before that each fire in a row took the last one's chimney for its roof and stood its own two blocks higher,
 * so a raft town grew walls of stone brick twenty blocks tall (Andy's clip, 2026-12-17).
 * <p>
 * Beds, doors, chests and anything else with a block entity or two halves are left alone. Run from
 * {@code StructureStartMixin} after a chunk's pieces are placed; since a fire near a chunk edge needs blocks in the
 * next chunk, each chunk looks for fires a hearth's width round it and builds into its neighbours too, so whichever of
 * them is placed last leaves it whole.
 */
public final class Hearths {
	/** Blocks round a fire that are made safe; the floor apron's reach; how far up a roof is looked for. */
	static final int HEARTH = 1, APRON = 2, ROOF_REACH = 20;
	/** How many blocks a chimney stands above the roof. */
	static final int STACK = 2;
	/** (0.7.90) With no chimney, at least this much is cut clear straight over the fire. */
	static final int FLUE_LEAST = 2;
	/** What {@link #roofTop} gives for a fire under another fire's chimney hood. */
	private static final int HOODED = -2;

	private Hearths() {
	}

	public static void build(WorldGenLevel level, Structure structure, List<StructurePiece> pieces, BoundingBox chunk) {
		if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return;
		}
		Holder<Structure> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(structure);
		if (!isVillage(holder)) {
			return;
		}
		int reach = Math.max(HEARTH, APRON) + 1;
		BoundingBox around = chunk.inflatedBy(reach);
		List<BlockPos> fires = new ArrayList<>();
		for (StructurePiece piece : pieces) {
			BoundingBox box = piece.getBoundingBox();
			if (!box.intersects(around)) {
				continue;
			}
			for (int x = Math.max(box.minX(), around.minX()); x <= Math.min(box.maxX(), around.maxX()); x++) {
				for (int z = Math.max(box.minZ(), around.minZ()); z <= Math.min(box.maxZ(), around.maxZ()); z++) {
					for (int y = box.minY(); y <= box.maxY(); y++) {
						BlockPos at = new BlockPos(x, y, z);
						if (com.jaymoskingdoms.Loaded.made(level, at) && isFire(level.getBlockState(at))) {
							fires.add(at);
						}
					}
				}
			}
		}
		// one chimney to a group of touching fires: the first of them (in BlockPos order) that touches none already given one
		fires.sort(null);
		List<BlockPos> chimneyed = new ArrayList<>();
		for (BlockPos fire : fires) {
			boolean shared = false;
			for (BlockPos other : chimneyed) {
				if (touching(fire, other)) {
					shared = true;
					break;
				}
			}
			if (!shared) {
				chimneyed.add(fire);
			}
			// a campfire in a hall is open enough: its hearth, but no hood or flue (Andy, 2026-12-21: "the compfire in the hall
			// doesnt need a chimney ... campfires dont generally have those")
			boolean hall = level.getBlockState(fire).is(BlockTags.CAMPFIRES) && Flues.bigRoom(Flues.world(level, chunk), fire);
			hearth(level, fire, !shared && !hall);
		}
	}

	/** Whether two fires stand within a block of each other (side, corner or one step up or down). */
	static boolean touching(BlockPos a, BlockPos b) {
		return !a.equals(b) && Math.abs(a.getX() - b.getX()) <= 1 && Math.abs(a.getZ() - b.getZ()) <= 1 && Math.abs(a.getY() - b.getY()) <= 1;
	}

	/** A village structure: {@link Seats#village}, or any mod's structure with "village" in its id. */
	private static boolean isVillage(Holder<Structure> holder) {
		return Seats.village(holder) || holder.unwrapKey().map(k -> k.identifier().getPath().contains("village")).orElse(false);
	}

	/** A campfire (lit or not), fire, or a lava source. */
	static boolean isFire(BlockState state) {
		return state.is(BlockTags.CAMPFIRES) || state.is(BlockTags.FIRE) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) && state.getFluidState().isSource();
	}

	/**
	 * Builds the hearth round {@code fire}, and (if {@code chimney}: it doesn't share a neighbour's) its flue and a chimney
	 * over it if it's under a roof.
	 */
	static void hearth(WorldGenLevel level, BlockPos fire, boolean chimney) {
		// the hearth: what catches beside it becomes stone; the floor round it too
		for (int dx = -APRON; dx <= APRON; dx++) {
			for (int dz = -APRON; dz <= APRON; dz++) {
				boolean close = Math.abs(dx) <= HEARTH && Math.abs(dz) <= HEARTH;
				for (int dy = -1; dy <= 1; dy++) {
					if (dx == 0 && dz == 0 && dy >= 0) {
						// (the fire, and the flue over it: see below)
						continue;
					}
					BlockPos at = fire.offset(dx, dy, dz);
					if (!com.jaymoskingdoms.Loaded.made(level, at)) {
						continue;
					}
					BlockState state = level.getBlockState(at);
					if (close || dy == -1) {
						BlockState safe = fireproof(state);
						if (safe != null) {
							level.setBlock(at, safe, Block.UPDATE_CLIENTS);
						}
					} else if (dy == 0 && state.is(BlockTags.WOOL_CARPETS)) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		// a fire beside one with a chimney, or already under a neighbour's hood, has the hearth only: a flue of its own would
		// cut into that hood, a chimney of its own would stand on it
		if (!chimney) {
			return;
		}
		int top = roofTop(level, fire);
		if (top == HOODED) {
			return;
		}
		// (0.7.90) the flue: straight up from the fire through the roof (or FLUE_LEAST blocks, with no chimney), cut clear
		int flueTop = top < 0 ? fire.getY() + FLUE_LEAST : top + STACK;
		for (int y = fire.getY() + 1; y <= flueTop; y++) {
			BlockPos at = new BlockPos(fire.getX(), y, fire.getZ());
			if (!com.jaymoskingdoms.Loaded.made(level, at)) {
				continue;
			}
			BlockState state = level.getBlockState(at);
			if (!state.isAir() && plain(state) && !isFire(state) && state.getFluidState().isEmpty()) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// the chimney: only for a fire with a roof over it (a chimney-top campfire has open sky)
		if (top < 0) {
			return;
		}
		BlockState brick = Blocks.STONE_BRICKS.defaultBlockState();
		for (int y = fire.getY() + 2; y <= top + STACK; y++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos at = new BlockPos(fire.getX() + dx, y, fire.getZ() + dz);
					if (!com.jaymoskingdoms.Loaded.made(level, at)) {
						continue;
					}
					BlockState state = level.getBlockState(at);
					boolean open = state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
					if (dx == 0 && dz == 0) {
						// (the flue, cut clear above)
						continue;
					} else if (open || y <= top && state.ignitedByLava() && plain(state)) {
						// the hood up to the roof (in the air of the room, and through the wood), then the stack
						level.setBlock(at, brick, Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}

	/**
	 * The top of the roof over {@code fire} (the highest block in its column within {@link #ROOF_REACH}), -1 for open sky,
	 * or {@link #HOODED} when what stands over it is another fire's chimney: stone brick at the top and two blocks over the
	 * fire, where a neighbour's hood starts.
	 */
	private static int roofTop(WorldGenLevel level, BlockPos fire) {
		for (int y = fire.getY() + ROOF_REACH; y > fire.getY() + 1; y--) {
			BlockPos at = new BlockPos(fire.getX(), y, fire.getZ());
			BlockState state = level.getBlockState(at);
			if (!state.isAir() && !state.canBeReplaced() && !state.is(BlockTags.LEAVES)) {
				if (state.is(Blocks.STONE_BRICKS) && level.getBlockState(fire.above(2)).is(Blocks.STONE_BRICKS)) {
					return HOODED;
				}
				// a fire too deep under a tall building (a tower) is left without one
				BlockState above = level.getBlockState(at.above());
				return above.isAir() || above.canBeReplaced() ? y : -1;
			}
		}
		return -1;
	}

	/** A block with no block entity and no second half (not a bed, door, chest or tall plant). */
	private static boolean plain(BlockState state) {
		return !state.hasBlockEntity() && !state.hasProperty(BlockStateProperties.BED_PART)
			&& !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
	}

	/** What a block that catches becomes beside a fire (stone brick of its shape), null to leave it as it is. */
	private static BlockState fireproof(BlockState state) {
		if (!state.ignitedByLava() || !plain(state) || isFire(state)) {
			return null;
		}
		if (state.getBlock() instanceof StairBlock) {
			return Blocks.STONE_BRICK_STAIRS.withPropertiesOf(state);
		}
		if (state.getBlock() instanceof SlabBlock) {
			return Blocks.STONE_BRICK_SLAB.withPropertiesOf(state);
		}
		if (state.is(BlockTags.WOOL_CARPETS) || state.canBeReplaced()) {
			return Blocks.AIR.defaultBlockState();
		}
		if (state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)) {
			return Blocks.STONE_BRICK_WALL.defaultBlockState();
		}
		if (state.is(BlockTags.WOODEN_PRESSURE_PLATES)) {
			return Blocks.STONE_PRESSURE_PLATE.defaultBlockState();
		}
		if (state.is(BlockTags.WOODEN_BUTTONS)) {
			return Blocks.STONE_BUTTON.withPropertiesOf(state);
		}
		if (state.isSolid() && state.getBlock().defaultBlockState().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
			return state.is(BlockTags.LOGS) ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
		}
		return null;
	}
}
