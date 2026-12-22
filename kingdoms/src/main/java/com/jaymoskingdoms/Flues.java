package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A chimney over every cooking fire under a roof. Andy (2026-12-20), after hurting in a tavern: "the 1health damage was from
 * actual smoke spilling into the establishment from the stoves, every generated and built cooking instrument built indoors
 * needs to have a chimney above for thisreason". Advanced Chimneys (shipped unchanged; none of it is used here but its block
 * ids and tags) gives smoke off every lit furnace, smoker, blast furnace and oven, and the smoke poisons whoever breathes
 * it, unless one of its chimneys stands straight on top (no gap) to carry it up and out.
 * <p>
 * So whatever smokes ({@link #smokes}) with a roof over it gets a brick chimney from the block on top of it up and one block
 * out over the roof:
 * <ul>
 * <li>in every building drawn as a {@link Blueprint} (a town's houses, taverns, halls and workshops, whether they're placed
 * when the town is made or put up block by block by its builders): {@link #fit}, run as the blueprint is made;</li>
 * <li>in every structure generated on the surface (vanilla's and other mods' villages, and the rest): {@link #build}, after
 * its pieces are placed in a chunk, as {@link Hearths} does for a village's fires.</li>
 * </ul>
 * (2026-12-22, Andy's picks after a castle kitchen's stove chimneys came up through the bedroom and the throne hall over it:
 * "it's the emplacements like furnaces and smokers")
 * <ul>
 * <li>A chimney goes straight up only through a ceiling, an attic and the roof. If it would come up through a room someone
 * uses (a floor to stand on with a bed, a door, a carpet, a chest or the like in it: {@link #livedAbove}), it runs up to
 * the fire room's ceiling, turns along under it to the nearest outside wall, goes through the wall and rises up the
 * outside of it to above the roof ({@link #around}). That chimney is Advanced Chimneys' large brick one, whose sides open
 * onto each other ({@code portal}) so the smoke follows it round. With no way out within {@link #RUN_REACH} it goes straight
 * up as before.</li>
 * <li>A campfire in a big room (a hall: {@link #bigRoom}) gets no chimney; it's open enough, and campfires don't have
 * them. A campfire in a small room still does. ({@link AdChimneysPreset} stops campfires filling a room with Advanced
 * Chimneys' smoke at all; their own smoke still rises.)</li>
 * </ul>
 * A furnace, smoker or blast furnace on top of another passes the smoke on (Advanced Chimneys counts them as chimneys), so a
 * stack of them gets one chimney over the top one. A fire already under a clear flue (open air straight up to the sky, as
 * {@link Hearths} cuts) needs none. Whatever stood in the way is replaced; a door, bed or tall plant loses both halves. A
 * chimney is never led sideways through a door, a chest or anything else with a block entity.
 */
public final class Flues {
	/** Advanced Chimneys' brick chimneys: the narrow one that goes straight up, the full-sized one led round a room. */
	static final Identifier CHIMNEY = Identifier.fromNamespaceAndPath("adchimneys", "small_brick_chimney");
	static final Identifier LARGE_CHIMNEY = Identifier.fromNamespaceAndPath("adchimneys", "large_brick_chimney");
	/** Advanced Chimneys' tags: what carries smoke (its chimneys, and furnaces); smokers from any mod. */
	static final TagKey<Block> CHIMNEYS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "chimneys"));
	static final TagKey<Block> SMOKERS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "smokers"));
	/** How far up a structure's roof is looked for over a fire. */
	static final int ROOF_REACH = 24;
	/**
	 * How far a chimney is led along under a ceiling to an outside wall; the thickest wall it goes through; how many blocks
	 * further out it may go to come clear of the eaves.
	 */
	static final int RUN_REACH = 12, WALL_MOST = 3, EAVES_MOST = 2;
	/** Blocks to stand on that make a room above a fire (with something in it); a room this big or more is a hall. */
	static final int ROOM_LEAST = 6, BIG_ROOM = 36;
	/** A ceiling this high over a campfire makes a hall too. */
	static final int BIG_CEILING = 6;
	/** The most blocks of floor counted in one room, and how far from where the count starts. */
	private static final int FLOOD_MOST = 256, FLOOD_REACH = 16;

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

	/** Advanced Chimneys' narrow chimney, its four sides walled; null without the mod. */
	static @Nullable BlockState chimney() {
		return chimney(CHIMNEY);
	}

	/** One of Advanced Chimneys' chimneys, its four sides walled and no top; null without it. */
	private static @Nullable BlockState chimney(Identifier id) {
		Block block = BuiltInRegistries.BLOCK.getValue(id);
		if (block == Blocks.AIR) {
			return null;
		}
		BlockState state = block.defaultBlockState();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			state = side(state, side, "normal");
		}
		return top(state, false);
	}

	/** {@code state} with its {@code side} set to the value named {@code value} ("normal": walled, "portal": open onto the next). */
	private static BlockState side(BlockState state, Direction side, String value) {
		for (Property<?> property : state.getProperties()) {
			if (property.getName().equals(side.getSerializedName())) {
				return named(state, property, value);
			}
		}
		return state;
	}

	/** {@code state} with its {@code top} (smoke comes out of it) set, if it has one. */
	private static BlockState top(BlockState state, boolean top) {
		for (Property<?> property : state.getProperties()) {
			if (property.getName().equals("top")) {
				return named(state, property, Boolean.toString(top));
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState named(BlockState state, Property<T> property, String value) {
		for (T possible : property.getPossibleValues()) {
			String name = possible instanceof StringRepresentable named ? named.getSerializedName() : possible.toString();
			if (name.equalsIgnoreCase(value)) {
				return state.setValue(property, possible);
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

	/** Whether {@code state} is wall, floor or ceiling: solid, or a window pane or bars. */
	private static boolean wall(BlockState state) {
		return !open(state) && (state.isSolid() || state.getBlock() instanceof IronBarsBlock);
	}

	/** Whether someone can stand in {@code state}'s block: open, or nothing to bump into but a carpet, a plate or a torch. */
	private static boolean passable(BlockState state) {
		if (open(state)) {
			return true;
		}
		VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.1875;
	}

	/** A block with no block entity and no second half (not a bed, door, chest or tall plant). */
	private static boolean plain(BlockState state) {
		return !state.hasBlockEntity() && !state.hasProperty(BlockStateProperties.BED_PART)
			&& !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
	}

	/** Whether {@code state} shows a room is used: a bed, door, carpet, banner, shelf, table, lectern, chest or barrel... */
	private static boolean furnishing(BlockState state) {
		return state.is(BlockTags.BEDS) || state.is(BlockTags.DOORS) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.BANNERS)
			|| state.is(Blocks.BOOKSHELF) || state.is(Blocks.CHISELED_BOOKSHELF) || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.LECTERN)
			|| state.hasBlockEntity() && !smokes(state) && !carries(state);
	}

	/** The blocks a chimney is fitted among: a blueprint's, or the world's as a chunk is made. */
	interface Cells {
		/** The block at {@code x, y, z}; air where nothing is known. */
		BlockState at(int x, int y, int z);

		/** Whether a chimney may be built in the column {@code x, z} (in the blueprint's plot; in the chunk being made). */
		boolean ours(int x, int z);
	}

	/** Whether there's floor to stand on at {@code x, y, z}: two blocks to stand in, and something solid under them. */
	private static boolean standable(Cells cells, int x, int y, int z) {
		return passable(cells.at(x, y, z)) && passable(cells.at(x, y + 1, z)) && !passable(cells.at(x, y - 1, z));
	}

	/** Floor counted in the room at {@code y} from {@code x, z}: how much, and whether anything shows it's used. */
	private record Room(int floor, boolean furnished) {
	}

	/** The room on the floor at height {@code y} round {@code x, z} (spreading over floor to stand on, through no wall). */
	private static Room room(Cells cells, int x, int y, int z, Set<Long> seen) {
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		queue.add(new int[] {x, z});
		seen.add(column(x, z));
		int floor = 0;
		boolean furnished = false;
		while (!queue.isEmpty() && floor < FLOOD_MOST) {
			int[] at = queue.poll();
			floor++;
			furnished |= furnishing(cells.at(at[0], y, at[1])) || furnishing(cells.at(at[0], y + 1, at[1]));
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int nx = at[0] + d.getStepX(), nz = at[1] + d.getStepZ();
				if (Math.abs(nx - x) > FLOOD_REACH || Math.abs(nz - z) > FLOOD_REACH) {
					continue;
				}
				if (standable(cells, nx, y, nz)) {
					if (seen.add(column(nx, nz))) {
						queue.add(new int[] {nx, nz});
					}
				} else if (!furnished) {
					// (what stands round the floor: a bed, a chest, a door in the wall)
					furnished = furnishing(cells.at(nx, y, nz)) || furnishing(cells.at(nx, y + 1, nz));
				}
			}
		}
		return new Room(floor, furnished);
	}

	/**
	 * Whether a used room stands over the fire's column {@code x, z} between its ceiling ({@code ceiling}) and its roof: a
	 * floor at least {@link #ROOM_LEAST} blocks with a bed, door, carpet, chest or the like in it. An attic, a loft or the
	 * space under a roof with nothing in it isn't one, and a chimney may go straight up through it.
	 */
	static boolean livedAbove(Cells cells, int x, int ceiling, int roof, int z) {
		for (int y = ceiling + 1; y < roof; y++) {
			Set<Long> seen = new HashSet<>();
			for (int i = 0; i < 5; i++) {
				// (the column, or beside it where it'd come up through a bed or a table)
				int sx = i == 0 ? x : x + Direction.from2DDataValue(i - 1).getStepX();
				int sz = i == 0 ? z : z + Direction.from2DDataValue(i - 1).getStepZ();
				if (seen.contains(column(sx, sz)) || !standable(cells, sx, y, sz)) {
					continue;
				}
				Room room = room(cells, sx, y, sz, seen);
				if (room.floor() >= ROOM_LEAST && room.furnished()) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the campfire at {@code fire} burns in a big room (a hall): {@link #BIG_ROOM} blocks of floor or more round
	 * it, or a ceiling {@link #BIG_CEILING} or more over it. It needs no chimney there (Andy, 2026-12-21: "the compfire in
	 * the hall doesnt need a chimney, it is in the open enough").
	 */
	static boolean bigRoom(Cells cells, BlockPos fire) {
		int x = fire.getX(), y = fire.getY(), z = fire.getZ();
		int ceiling = y + 1;
		while (ceiling <= y + BIG_CEILING && !wall(cells.at(x, ceiling, z))) {
			ceiling++;
		}
		if (ceiling - y >= BIG_CEILING) {
			return true;
		}
		Set<Long> seen = new HashSet<>();
		seen.add(column(x, z));
		int floor = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int sx = x + d.getStepX(), sz = z + d.getStepZ();
			if (!seen.contains(column(sx, sz)) && standable(cells, sx, y, sz)) {
				floor += room(cells, sx, y, sz, seen).floor();
			}
		}
		return floor >= BIG_ROOM;
	}

	/**
	 * Where the chimney over {@code fire} goes, block by block (each with its chimney state); empty if it needs none. A
	 * {@code tight} fire (in the world) is left without one when it's so deep under something there's no reaching out over
	 * the top within {@link #ROOF_REACH}.
	 */
	static Map<BlockPos, BlockState> plan(Cells cells, BlockPos fire, boolean tight) {
		int x = fire.getX(), z = fire.getZ();
		int limit = fire.getY() + ROOF_REACH;
		// up past what carries the smoke on (a furnace on top of this one, a chimney already there)
		int y = fire.getY() + 1;
		while (y <= limit && carries(cells.at(x, y, z))) {
			y++;
		}
		// the top of the roof: the highest block that isn't open in the column, within reach
		int roof = Integer.MIN_VALUE;
		for (int up = y; up <= limit; up++) {
			if (!open(cells.at(x, up, z))) {
				roof = up;
			}
		}
		if (roof == Integer.MIN_VALUE || tight && !open(cells.at(x, roof + 1, z))) {
			// open sky over it (or a chimney all the way out), or no reaching out over the top
			return Map.of();
		}
		if (cells.at(x, fire.getY(), z).is(BlockTags.CAMPFIRES) && bigRoom(cells, fire)) {
			return Map.of();
		}
		// the ceiling over the fire: the first wall up the column
		int ceiling = y;
		while (ceiling < roof && !wall(cells.at(x, ceiling, z))) {
			ceiling++;
		}
		if (livedAbove(cells, x, ceiling, roof, z)) {
			Map<BlockPos, BlockState> round = around(cells, fire, y, ceiling, roof);
			if (!round.isEmpty()) {
				return round;
			}
		}
		BlockState chimney = chimney(CHIMNEY);
		if (chimney == null) {
			return Map.of();
		}
		Map<BlockPos, BlockState> straight = new LinkedHashMap<>();
		for (int up = y; up <= roof + 1; up++) {
			straight.put(new BlockPos(x, up, z), top(chimney, up == roof + 1));
		}
		return straight;
	}

	/**
	 * The chimney led round a used room over {@code fire}: up from {@code y} to under the fire room's {@code ceiling}, along
	 * under it the shortest way to an outside wall, through the wall, and up the outside to one over the {@code roof}. Empty
	 * if there's no way out within {@link #RUN_REACH} (or the fire's right under its ceiling).
	 */
	private static Map<BlockPos, BlockState> around(Cells cells, BlockPos fire, int y, int ceiling, int roof) {
		BlockState large = chimney(LARGE_CHIMNEY);
		int h = ceiling - 1;
		if (large == null || h < y) {
			return Map.of();
		}
		int x = fire.getX(), z = fire.getZ();
		Direction best = null;
		int bestOut = Integer.MAX_VALUE;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int out = way(cells, x, h, z, d, roof);
			if (out > 0 && out < bestOut) {
				best = d;
				bestOut = out;
			}
		}
		if (best == null) {
			return Map.of();
		}
		List<BlockPos> path = new ArrayList<>();
		for (int up = y; up <= h; up++) {
			path.add(new BlockPos(x, up, z));
		}
		for (int i = 1; i <= bestOut; i++) {
			path.add(new BlockPos(x + best.getStepX() * i, h, z + best.getStepZ() * i));
		}
		BlockPos out = path.getLast();
		for (int up = h + 1; up <= roof + 1; up++) {
			path.add(out.atY(up));
		}
		Set<BlockPos> on = new HashSet<>(path);
		Map<BlockPos, BlockState> route = new LinkedHashMap<>();
		for (BlockPos cell : path) {
			BlockState state = large;
			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (on.contains(cell.relative(side))) {
					// (open onto the next block of the chimney, so the smoke goes along)
					state = side(state, side, "portal");
				}
			}
			route.put(cell, top(state, cell.equals(path.getLast())));
		}
		return route;
	}

	/**
	 * How many blocks along {@code d} from {@code x, z} (at the height {@code h}, under the ceiling) the chimney comes out
	 * past an outside wall, with clear air over it to above the {@code roof}; 0 if it can't: no wall within
	 * {@link #RUN_REACH}, one thicker than {@link #WALL_MOST}, a door, chest or bed in the way, another room behind the wall,
	 * or out of the plot.
	 */
	private static int way(Cells cells, int x, int h, int z, Direction d, int roof) {
		int walls = 0, eaves = 0;
		for (int i = 1; i <= RUN_REACH + WALL_MOST + EAVES_MOST; i++) {
			int cx = x + d.getStepX() * i, cz = z + d.getStepZ() * i;
			if (!cells.ours(cx, cz)) {
				return 0;
			}
			BlockState state = cells.at(cx, h, cz);
			if (!plain(state)) {
				return 0;
			}
			if (wall(state)) {
				if (eaves > 0 || ++walls > WALL_MOST) {
					return 0;
				}
				continue;
			}
			if (walls == 0) {
				// (still in the room, along under its ceiling)
				if (i > RUN_REACH) {
					return 0;
				}
				continue;
			}
			// past the wall: out in the open?
			if (!open(state)) {
				return 0;
			}
			if (clear(cells, cx, h, cz, roof)) {
				return i;
			}
			if (++eaves > EAVES_MOST) {
				// (another room behind the wall, or under a roof that reaches further)
				return 0;
			}
		}
		return 0;
	}

	/** Whether nothing stands over {@code x, h, z} to one over the {@code roof}. */
	private static boolean clear(Cells cells, int x, int h, int z, int roof) {
		for (int up = h + 1; up <= roof + 1; up++) {
			if (!open(cells.at(x, up, z))) {
				return false;
			}
		}
		return true;
	}

	/** A blueprint's blocks and height after {@link #fit}. */
	public record Fitted(List<Blueprint.Placement> blocks, int height) {
	}

	/**
	 * {@code blocks} (a blueprint {@code width} by {@code depth}, {@code height} high) with a chimney over each fire under its
	 * roof; the same list if none needs one.
	 */
	public static Fitted fit(List<Blueprint.Placement> blocks, int width, int depth, int height) {
		boolean any = false;
		for (Blueprint.Placement p : blocks) {
			if (smokes(p.state())) {
				any = true;
				break;
			}
		}
		if (!any || chimney() == null) {
			return new Fitted(blocks, height);
		}
		Map<BlockPos, BlockState> at = new HashMap<>();
		for (Blueprint.Placement p : blocks) {
			at.put(p.offset(), p.state());
		}
		Map<BlockPos, BlockState> changed = new HashMap<>();
		Cells cells = new Cells() {
			@Override
			public BlockState at(int x, int y, int z) {
				return state(at, changed, x, y, z);
			}

			@Override
			public boolean ours(int x, int z) {
				return x >= 0 && x < width && z >= 0 && z < depth;
			}
		};
		for (Blueprint.Placement p : blocks) {
			if (!smokes(p.state())) {
				continue;
			}
			Map<BlockPos, BlockState> flue = plan(cells, p.offset(), false);
			for (Map.Entry<BlockPos, BlockState> e : flue.entrySet()) {
				BlockPos cell = e.getKey();
				clearPartner(cell, cells.at(cell.getX(), cell.getY(), cell.getZ()), changed);
				changed.put(cell, e.getValue());
				height = Math.max(height, cell.getY() + 1);
			}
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
		return column(offset.getX(), offset.getZ());
	}

	private static long column(int x, int z) {
		return ((long)x << 32) ^ (z & 0xFFFFFFFFL);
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
	 * The world as a chunk ({@code chunk}) is made: blocks read within a chunk round it (what world generation lets us
	 * read; air beyond), chimneys built only in it, since its neighbours' buildings may not be placed yet.
	 */
	static Cells world(WorldGenLevel level, BoundingBox chunk) {
		BoundingBox readable = chunk.inflatedBy(16);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		return new Cells() {
			@Override
			public BlockState at(int x, int y, int z) {
				if (x < readable.minX() || x > readable.maxX() || z < readable.minZ() || z > readable.maxZ()
					|| level.isOutsideBuildHeight(y) || !Loaded.made(level, p.set(x, y, z))) {
					return Blocks.AIR.defaultBlockState();
				}
				return level.getBlockState(p);
			}

			@Override
			public boolean ours(int x, int z) {
				return x >= chunk.minX() && x <= chunk.maxX() && z >= chunk.minZ() && z <= chunk.maxZ();
			}
		};
	}

	/**
	 * After a surface structure's pieces are placed in a chunk ({@code StructureStartMixin}): a chimney over each fire in
	 * them with a roof over it ({@link #plan}).
	 */
	public static void build(WorldGenLevel level, Structure structure, List<StructurePiece> pieces, BoundingBox chunk) {
		if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES || chimney() == null) {
			return;
		}
		Cells cells = null;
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
						if (cells == null) {
							cells = world(level, chunk);
						}
						flue(level, cells, p.immutable());
					}
				}
			}
		}
	}

	/** The chimney over {@code fire} in the world ({@link #plan}), what stood in its way taken out. */
	private static void flue(WorldGenLevel level, Cells cells, BlockPos fire) {
		for (Map.Entry<BlockPos, BlockState> e : plan(cells, fire, true).entrySet()) {
			BlockPos cell = e.getKey();
			BlockState was = level.getBlockState(cell);
			BlockPos other = partner(cell, was);
			if (other != null && cells.ours(other.getX(), other.getZ()) && level.getBlockState(other).is(was.getBlock())) {
				level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			level.setBlock(cell, e.getValue(), Block.UPDATE_CLIENTS);
		}
	}
}
