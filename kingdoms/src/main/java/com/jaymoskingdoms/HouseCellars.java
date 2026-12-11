package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import org.jspecify.annotations.Nullable;

/**
 * The cellar under a player's own planned house ({@link HousePlanner.Spec#cellar}), dug by the builders once the
 * groundwork is done, before the house is handed over ({@link HouseOrders}). It lies under the whole house: down from the
 * hatch the planner put in the hall's floor against an outer wall ({@link HousePlanner}), a ladder on the wall, a room
 * three high under the floor, stone walls round it under the house's own walls and a plank floor. They dig it a column a
 * step, walls first (so no water comes in), then fit it: ageing casks ({@code jaymoskitchen:cask}) along its walls and
 * lanterns hung from the floor above. If the house asked for the miners' mine, its shaft's top is marked in the cellar's
 * floor in a corner away from the ladder ({@link HouseMines} takes it from there).
 * <p>Where something is in the way under the house (a chest, a furnace, bedrock, the world's floor), there's no cellar:
 * the digging comes off the bill and the owner is told.
 */
final class HouseCellars {
	/** Its depth under the house's floor: three of room and the floor. */
	static final int DEEP = 4;
	/** Casks along its walls (at most); a lantern every this many blocks each way. */
	static final int CASKS = 6, LANTERN_EVERY = 6;

	/** Where it is: the hatch (in the house's floor), the way its ladder faces, every column under the house (walls first, then outward from the hatch) and which are walls. */
	record Plan(BlockPos hatch, Direction facing, List<BlockPos> columns, Set<BlockPos> walls, Set<BlockPos> room) {
		int floor() {
			return this.hatch.getY();
		}
	}

	private static final Map<String, Plan> PLANS = new HashMap<>();

	private HouseCellars() {
	}

	static void clear() {
		PLANS.clear();
	}

	/** One step of the cellar's digging; true once it's dug and fitted, or when the house has none. */
	static boolean dig(ServerLevel level, Faction f, HouseOrders.Order o) {
		HousePlanner.Spec spec = HousePlanner.isPlanned(o.entry) ? HousePlanner.Spec.parse(o.entry) : null;
		if (spec == null || !spec.cellar() || o.kind != HouseOrders.NEW || o.mineStage != 0) {
			return true;
		}
		Plan plan = PLANS.get(o.id);
		if (plan == null) {
			plan = plan(level, f, o);
			if (plan == null || o.cellarStep == 0 && !fits(level, plan)) {
				refuse(level, f, o);
				return true;
			}
			PLANS.put(o.id, plan);
		}
		if (o.cellarStep < plan.columns.size()) {
			column(level, plan, plan.columns.get(o.cellarStep++));
			return false;
		}
		fit(level, o, spec, plan);
		PLANS.remove(o.id);
		return true;
	}

	/**
	 * No cellar after all: its digging (and the mine's) comes off the bill, and the owner hears why. Where the first half
	 * (half the dearer fee) is now more than the whole fee, what's over goes back to them ({@link HouseOrders#refund}).
	 */
	private static void refuse(ServerLevel level, Faction f, HouseOrders.Order o) {
		o.fee = Math.max(0L, o.fee - o.labour);
		o.labour = 0L;
		if (o.paid > o.fee) {
			HouseOrders.refund(level.getServer(), f, o, o.paid - o.fee);
			o.paid = o.fee;
		}
		o.news |= HouseOrders.NO_CELLAR;
		// (the mine was to start from it: there's none either)
		o.mineStage = HouseMines.DONE;
		JaymosKingdoms.LOGGER.info("{}'s builders found no room for {}'s cellar at {}", f.name(), o.ownerName, o.origin);
	}

	/** The cellar's plan from the house as the builders laid it, or null when the house has no hatch. */
	private static @Nullable Plan plan(ServerLevel level, Faction f, HouseOrders.Order o) {
		Planner.Layout l = HouseOrders.layout(level, f, o);
		return l == null ? null : plan(l.ops());
	}

	/** The cellar's plan under the house these blocks make (as laid), or null when it has no hatch. */
	static @Nullable Plan plan(List<Planner.Op> ops) {
		BlockPos hatch = null;
		Direction facing = Direction.NORTH;
		for (Planner.Op op : ops) {
			BlockState st = op.state();
			if (st.getBlock() instanceof TrapDoorBlock && st.getValue(TrapDoorBlock.HALF) == Half.TOP && (hatch == null || op.pos().getY() < hatch.getY())) {
				hatch = op.pos();
				facing = st.getValue(TrapDoorBlock.FACING);
			}
		}
		if (hatch == null) {
			return null;
		}
		int fy = hatch.getY();
		// the house's columns: a block in its floor and one high over it (a wall or the roof), not the garden's
		Set<BlockPos> floor = new HashSet<>(), high = new HashSet<>();
		for (Planner.Op op : ops) {
			BlockPos p = op.pos();
			BlockPos column = new BlockPos(p.getX(), fy, p.getZ());
			if (p.getY() == fy && !op.state().isAir()) {
				floor.add(column);
			} else if (p.getY() >= fy + 3 && !op.state().isAir()) {
				high.add(column);
			}
		}
		floor.retainAll(high);
		// those joined to the hatch's (a court house's far wing isn't reached from it)
		Set<BlockPos> region = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		if (!floor.contains(hatch)) {
			return null;
		}
		region.add(hatch);
		queue.add(hatch);
		while (!queue.isEmpty()) {
			BlockPos p = queue.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = p.relative(d);
				if (floor.contains(n) && region.add(n)) {
					queue.add(n);
				}
			}
		}
		Set<BlockPos> walls = new HashSet<>(), room = new HashSet<>();
		for (BlockPos p : region) {
			boolean edge = false;
			for (int dx = -1; dx <= 1 && !edge; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (!region.contains(p.offset(dx, 0, dz))) {
						edge = true;
						break;
					}
				}
			}
			(edge ? walls : room).add(p);
		}
		if (!room.contains(hatch)) {
			return null;
		}
		List<BlockPos> columns = new ArrayList<>(walls);
		List<BlockPos> inside = new ArrayList<>(room);
		BlockPos from = hatch;
		Comparator<BlockPos> fromHatch = Comparator.comparingDouble(p -> p.distSqr(from));
		columns.sort(fromHatch);
		inside.sort(fromHatch);
		columns.addAll(inside);
		return new Plan(from, facing, columns, walls, room);
	}

	/** Nothing under the house that's someone's (a block entity), nor bedrock, nor the world's floor. */
	private static boolean fits(ServerLevel level, Plan plan) {
		int fy = plan.floor();
		if (fy - DEEP <= level.getMinY() + 2) {
			return false;
		}
		for (BlockPos c : plan.columns) {
			for (int y = fy - DEEP; y < fy; y++) {
				BlockPos p = new BlockPos(c.getX(), y, c.getZ());
				BlockState st = level.getBlockState(p);
				if (level.getBlockEntity(p) != null || st.getDestroySpeed(level, p) < 0.0F) {
					return false;
				}
			}
		}
		return true;
	}

	/** Digs one column: stone down a wall's, or the room cleared down to a plank floor. */
	private static void column(ServerLevel level, Plan plan, BlockPos c) {
		RandomSource random = level.getRandom();
		int fy = plan.floor();
		boolean wall = plan.walls.contains(c);
		for (int y = fy - 1; y >= fy - DEEP; y--) {
			BlockPos p = new BlockPos(c.getX(), y, c.getZ());
			BlockState was = level.getBlockState(p);
			BlockState now = wall ? stone(random) : y == fy - DEEP ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState();
			if (y == fy - 1 && !was.isAir() && !wall) {
				// (crumbs and the sound of a spade, once a column)
				level.levelEvent(2001, p, Block.getId(was));
			}
			level.setBlock(p, now, Block.UPDATE_CLIENTS);
		}
	}

	/** Fits it out: the ladder under the hatch, casks along the walls, lanterns; and marks the mine's shaft. */
	private static void fit(ServerLevel level, HouseOrders.Order o, HousePlanner.Spec spec, Plan plan) {
		int fy = plan.floor(), low = fy - DEEP + 1;
		BlockPos hatch = plan.hatch;
		for (int y = low; y < fy; y++) {
			level.setBlock(new BlockPos(hatch.getX(), y, hatch.getZ()), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, plan.facing),
				Block.UPDATE_CLIENTS);
		}
		Set<BlockPos> kept = new HashSet<>();
		kept.add(hatch);
		kept.add(hatch.relative(plan.facing));
		// along the walls: room columns beside one, and the way out from it
		List<BlockPos> byWall = new ArrayList<>();
		Map<BlockPos, Direction> out = new HashMap<>();
		for (BlockPos p : plan.room) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (plan.walls.contains(p.relative(d))) {
					byWall.add(p);
					out.put(p, d.getOpposite());
					break;
				}
			}
		}
		byWall.sort(Comparator.comparingDouble((BlockPos p) -> p.distSqr(hatch)).thenComparingLong(BlockPos::asLong));
		if (spec.mine() && !byWall.isEmpty()) {
			// the mine's shaft: in the corner furthest from the ladder
			BlockPos top = byWall.getLast();
			if (!kept.contains(top)) {
				o.mineTop = new BlockPos(top.getX(), fy - DEEP, top.getZ());
				o.mineFacing = out.get(top).get2DDataValue();
				o.mineY = low;
				o.mineStage = HouseMines.SHAFT;
				kept.add(top);
				kept.add(top.relative(out.get(top)));
			}
		}
		BlockState cask = block("jaymoskitchen:cask", Blocks.BARREL);
		int casks = 0;
		for (int i = 2; i < byWall.size() && casks < CASKS; i += 2) {
			BlockPos p = byWall.get(i);
			if (kept.contains(p)) {
				continue;
			}
			BlockState st = cask;
			if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
				st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, out.get(p));
			} else if (st.hasProperty(BlockStateProperties.FACING)) {
				st = st.setValue(BlockStateProperties.FACING, out.get(p));
			}
			level.setBlock(new BlockPos(p.getX(), low, p.getZ()), st, Block.UPDATE_CLIENTS);
			kept.add(p);
			casks++;
		}
		// lanterns hung from the floor above, on a grid; at least one
		BlockState lantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		int lanterns = 0;
		double cx = plan.room.stream().mapToInt(BlockPos::getX).average().orElse(hatch.getX());
		double cz = plan.room.stream().mapToInt(BlockPos::getZ).average().orElse(hatch.getZ());
		BlockPos middle = plan.room.stream().filter(p -> !kept.contains(p))
			.min(Comparator.comparingDouble(p -> (p.getX() - cx) * (p.getX() - cx) + (p.getZ() - cz) * (p.getZ() - cz))).orElse(null);
		for (BlockPos p : plan.room) {
			if (Math.floorMod(p.getX() - hatch.getX(), LANTERN_EVERY) == 3 && Math.floorMod(p.getZ() - hatch.getZ(), LANTERN_EVERY) == 3 && !kept.contains(p)) {
				level.setBlock(new BlockPos(p.getX(), fy - 1, p.getZ()), lantern, Block.UPDATE_CLIENTS);
				lanterns++;
			}
		}
		if (lanterns == 0 && middle != null) {
			level.setBlock(new BlockPos(middle.getX(), fy - 1, middle.getZ()), lantern, Block.UPDATE_CLIENTS);
		}
		JaymosKingdoms.LOGGER.info("dug {}'s cellar under {} ({} columns{})", o.ownerName, hatch, plan.columns.size(), o.mineStage == HouseMines.SHAFT ? ", the mine marked" : "");
	}

	static BlockState stone(RandomSource random) {
		float r = random.nextFloat();
		return r < 0.15F ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : r < 0.3F ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
			: Blocks.STONE_BRICKS.defaultBlockState();
	}

	static BlockState block(String name, Block fallback) {
		Identifier id = Identifier.tryParse(name);
		Block b = id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id);
		return (b == Blocks.AIR ? fallback : b).defaultBlockState();
	}
}
