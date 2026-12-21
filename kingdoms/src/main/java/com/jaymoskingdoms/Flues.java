package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.jspecify.annotations.Nullable;

/**
 * A chimney over every cooking fire under a roof. Andy (2026-12-20), after hurting in a tavern: "the 1health damage was from
 * actual smoke spilling into the establishment from the stoves, every generated and built cooking instrument built indoors
 * needs to have a chimney above for thisreason". Advanced Chimneys (shipped unchanged; none of it is used here but its block
 * ids and tags) gives smoke off every lit furnace, smoker, blast furnace, campfire and oven, and the smoke poisons whoever
 * breathes it, unless one of its chimneys stands straight on top (no gap) to carry it up and out.
 * <p>
 * So whatever smokes ({@link #smokes}) with a roof over it gets a brick chimney ({@link #CHIMNEY}) from the block on top of it
 * up through the roof and one block out over it:
 * <ul>
 * <li>in every building drawn as a {@link Blueprint} (a town's houses, taverns, halls and workshops, whether they're placed
 * when the town is made or put up block by block by its builders): {@link #fit}, run as the blueprint is made;</li>
 * <li>in every structure generated on the surface (vanilla's and other mods' villages, and the rest): {@link #build}, after
 * its pieces are placed in a chunk, as {@link Hearths} does for a village's fires.</li>
 * </ul>
 * A furnace, smoker or blast furnace on top of another passes the smoke on (Advanced Chimneys counts them as chimneys), so a
 * stack of them gets one chimney over the top one. A fire already under a clear flue (open air straight up to the sky, as
 * {@link Hearths} cuts) needs none. Whatever stood in the way is replaced; a door, bed or tall plant loses both halves.
 */
public final class Flues {
	/** Advanced Chimneys' brick chimney. */
	static final Identifier CHIMNEY = Identifier.fromNamespaceAndPath("adchimneys", "small_brick_chimney");
	/** Advanced Chimneys' tags: what carries smoke (its chimneys, and furnaces); smokers from any mod. */
	static final TagKey<Block> CHIMNEYS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "chimneys"));
	static final TagKey<Block> SMOKERS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "smokers"));
	/** How far up a structure's roof is looked for over a fire. */
	static final int ROOF_REACH = 24;

	private Flues() {
	}

	/** Whether {@code state} gives off smoke: a campfire, any furnace or smoker, an oven (Cooking for Blockheads) or our stove. */
	public static boolean smokes(BlockState state) {
		if (state.is(BlockTags.CAMPFIRES) || state.getBlock() instanceof AbstractFurnaceBlock || state.is(SMOKERS)) {
			return true;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath();
		return id.getNamespace().equals("cookingforblockheads") && path.endsWith("oven")
			|| id.getNamespace().equals("jaymoskitchen") && (path.equals("stove") || path.equals("endstone_stove"));
	}

	/** Advanced Chimneys' chimney, its four sides walled; null without the mod. */
	static @Nullable BlockState chimney() {
		Block block = BuiltInRegistries.BLOCK.getValue(CHIMNEY);
		if (block == Blocks.AIR) {
			return null;
		}
		BlockState state = block.defaultBlockState();
		for (Property<?> property : state.getProperties()) {
			String name = property.getName();
			if (name.equals("north") || name.equals("south") || name.equals("east") || name.equals("west")) {
				state = walled(state, property);
			}
		}
		return state;
	}

	/** {@code state} with {@code side} set to its "normal" value (a walled side), if it has one. */
	private static <T extends Comparable<T>> BlockState walled(BlockState state, Property<T> side) {
		for (T value : side.getPossibleValues()) {
			String name = value instanceof StringRepresentable named ? named.getSerializedName() : value.toString();
			if (name.equalsIgnoreCase("normal")) {
				return state.setValue(side, value);
			}
		}
		return state;
	}

	/** Whether smoke goes on up through {@code state}: a chimney, or a furnace on a furnace. */
	private static boolean carries(BlockState state) {
		return state.is(CHIMNEYS);
	}

	/** Whether {@code state} is no roof: air, or what's replaced by anything (grass, snow), or leaves. */
	private static boolean open(BlockState state) {
		return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES);
	}

	/** A blueprint's blocks and height after {@link #fit}. */
	public record Fitted(List<Blueprint.Placement> blocks, int height) {
	}

	/** {@code blocks} (a blueprint {@code height} high) with a chimney over each fire under its roof; the same list if none needs one. */
	public static Fitted fit(List<Blueprint.Placement> blocks, int height) {
		boolean any = false;
		for (Blueprint.Placement p : blocks) {
			if (smokes(p.state())) {
				any = true;
				break;
			}
		}
		BlockState chimney = any ? chimney() : null;
		if (chimney == null) {
			return new Fitted(blocks, height);
		}
		Map<BlockPos, BlockState> at = new HashMap<>();
		Map<Long, Integer> tops = new HashMap<>();
		for (Blueprint.Placement p : blocks) {
			at.put(p.offset(), p.state());
			if (!open(p.state())) {
				tops.merge(column(p.offset()), p.offset().getY(), Math::max);
			}
		}
		Map<BlockPos, BlockState> changed = new HashMap<>();
		for (Blueprint.Placement p : blocks) {
			if (!smokes(p.state())) {
				continue;
			}
			BlockPos fire = p.offset();
			Integer roof = tops.get(column(fire));
			if (roof == null || roof <= fire.getY()) {
				continue;
			}
			// up past what carries the smoke on (a furnace on top of this one, a chimney already there)
			int y = fire.getY() + 1;
			while (y <= roof && carries(state(at, changed, fire.getX(), y, fire.getZ()))) {
				y++;
			}
			if (y > roof) {
				// (carried all the way to the top already: a chimney there, or a furnace on top of this one with its own)
				continue;
			}
			for (; y <= roof + 1; y++) {
				BlockPos cell = new BlockPos(fire.getX(), y, fire.getZ());
				BlockState was = state(at, changed, cell.getX(), y, cell.getZ());
				clearPartner(cell, was, changed);
				changed.put(cell, chimney);
			}
			height = Math.max(height, roof + 2);
		}
		if (changed.isEmpty()) {
			return new Fitted(blocks, height);
		}
		List<Blueprint.Placement> out = new ArrayList<>(blocks.size() + changed.size());
		for (Blueprint.Placement p : blocks) {
			BlockState now = changed.remove(p.offset());
			out.add(now == null ? p : new Blueprint.Placement(p.offset(), now));
		}
		// (cells that were air in the blueprint: the chimney through the room, and out over the roof)
		changed.forEach((offset, state) -> out.add(new Blueprint.Placement(offset, state)));
		return new Fitted(List.copyOf(out), height);
	}

	private static long column(BlockPos offset) {
		return ((long)offset.getX() << 32) ^ (offset.getZ() & 0xFFFFFFFFL);
	}

	private static BlockState state(Map<BlockPos, BlockState> at, Map<BlockPos, BlockState> changed, int x, int y, int z) {
		BlockPos pos = new BlockPos(x, y, z);
		BlockState now = changed.get(pos);
		if (now == null) {
			now = at.get(pos);
		}
		return now == null ? Blocks.AIR.defaultBlockState() : now;
	}

	/** If {@code was} is half of a door, bed or tall plant, its other half goes too (set to air in {@code changed}). */
	private static void clearPartner(BlockPos cell, BlockState was, Map<BlockPos, BlockState> changed) {
		BlockPos other = partner(cell, was);
		if (other != null) {
			changed.putIfAbsent(other, Blocks.AIR.defaultBlockState());
		}
	}

	private static @Nullable BlockPos partner(BlockPos cell, BlockState was) {
		if (was.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
			return was.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? cell.above() : cell.below();
		}
		if (was.getBlock() instanceof BedBlock && was.hasProperty(BlockStateProperties.BED_PART)
			&& was.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			Direction facing = was.getValue(BlockStateProperties.HORIZONTAL_FACING);
			return was.getValue(BlockStateProperties.BED_PART) == net.minecraft.world.level.block.state.properties.BedPart.FOOT
				? cell.relative(facing) : cell.relative(facing.getOpposite());
		}
		return null;
	}

	/**
	 * After a surface structure's pieces are placed in a chunk ({@code StructureStartMixin}): a chimney over each fire in
	 * them with a roof over it, from the block on top of it up through the roof and one block out.
	 */
	public static void build(WorldGenLevel level, Structure structure, List<StructurePiece> pieces, BoundingBox chunk) {
		if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return;
		}
		BlockState chimney = null;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (StructurePiece piece : pieces) {
			BoundingBox box = piece.getBoundingBox();
			if (!box.intersects(chunk)) {
				continue;
			}
			for (int x = Math.max(box.minX(), chunk.minX()); x <= Math.min(box.maxX(), chunk.maxX()); x++) {
				for (int z = Math.max(box.minZ(), chunk.minZ()); z <= Math.min(box.maxZ(), chunk.maxZ()); z++) {
					for (int y = box.minY(); y <= box.maxY(); y++) {
						p.set(x, y, z);
						if (!smokes(level.getBlockState(p))) {
							continue;
						}
						if (chimney == null) {
							chimney = chimney();
							if (chimney == null) {
								return;
							}
						}
						flue(level, p.immutable(), chimney);
					}
				}
			}
		}
	}

	/** The chimney over {@code fire} in the world, if it has a roof over it (within {@link #ROOF_REACH}) and no clear way up. */
	private static void flue(WorldGenLevel level, BlockPos fire, BlockState chimney) {
		int y = fire.getY() + 1;
		BlockPos.MutableBlockPos p = fire.mutable();
		while (y <= fire.getY() + ROOF_REACH && carries(level.getBlockState(p.setY(y)))) {
			y++;
		}
		// the top of the roof: the highest block that isn't open in the column, within reach
		int roof = Integer.MIN_VALUE;
		for (int up = y; up <= fire.getY() + ROOF_REACH; up++) {
			if (!open(level.getBlockState(p.setY(up)))) {
				roof = up;
			}
		}
		if (roof == Integer.MIN_VALUE || !open(level.getBlockState(p.setY(roof + 1)))) {
			// open sky over it (or a chimney all the way out), or so deep under something there's no reaching out
			return;
		}
		for (int up = y; up <= roof + 1; up++) {
			BlockPos cell = new BlockPos(fire.getX(), up, fire.getZ());
			BlockState was = level.getBlockState(cell);
			BlockPos other = partner(cell, was);
			if (other != null && level.getBlockState(other).is(was.getBlock())) {
				level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			level.setBlock(cell, chimney, Block.UPDATE_CLIENTS);
		}
	}
}
