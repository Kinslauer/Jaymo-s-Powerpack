package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * The riverside watermill (Andy, 2026-12-10: "add another structure to villages near a flowing river, converting that energy
 * into grinding wheat or stone"; his picks w1 to w6, all on the suggestion). A town with running water within
 * {@link #RIVER_REACH} of its middle ({@link #river}) has a watermill as its main mill ({@link TownNeeds}): staked as a project
 * its builders work on, the way the windmill and the horse mill go up, on a bank ({@link Planner#setShore}) where the wheel's
 * row lies over running water ({@link #siteOk}).
 * <p>
 * (w2) A timber mill house on the bank, its door toward the town; behind it a plank landing, and out in the current Kitchen's
 * waterwheel between two posts under a beam, its shaft through the back wall into the grindstone inside; a barrel and sacks
 * of grain by the stone. The wheel's hub sits a block over the water, so its lower half dips in the current (Kitchen's wheel
 * turns from moving water there). Once it's built, {@link #built} sets the wheel to the water as it is: a block lower (shaft,
 * stone and all) where the river runs a block under the bank, the river bed under the wheel dug out to water, the posts run
 * down to the bed, and the landing laid over any water.
 * <p>
 * (w5) The miller lets the wheel turn at dawn and puts the brake on at dusk, and holds it in a flood or while the river is
 * frozen round it ({@link Millers}, Kitchen's {@code RotorEntity.furl}). (w6) It's built with or without Flowing Fluids: the
 * rivers run either way (Dynamic Waters' currents, or Flowing Fluids'). Without Kitchen there's no wheel, and towns don't build
 * one.
 */
final class Watermills {
	/** The watermill's catalogue entry. */
	static final String ENTRY = "watermill";
	/** (w1) Running water this near the town's middle (blocks) makes it a watermill town. */
	static final int RIVER_REACH = 48;
	/** How far apart the river is looked for, and how many spots of running water make a river. */
	static final int RIVER_STEP = 6, RIVER_LEAST = 4;
	/** Where it goes: this far from the seat (blocks), out to the river. */
	static final int RING_MIN = 10, RING_MAX = RIVER_REACH + 8;
	/** The blueprint: its size, the house's rows, the landing's row, the wheel's row and its middle column. */
	static final int W = 9, D = 9, HEIGHT = 10, HOUSE_BACK = 4, BANK_ROW = 5, WHEEL_ROW = 7, MID = 4;
	/** The wheel's reach from its hub (Kitchen's waterwheel: five across), and its posts' columns. */
	static final int WHEEL_RADIUS = 2, POST_WEST = 1, POST_EAST = 7;
	/** At least this many of the shore rows' columns stand over water. */
	static final int LEAST_WET = 20;
	/** The posts reach at most this far down to the river bed. */
	static final int POST_DEPTH = 8;

	private Watermills() {
	}

	static void register() {
		Planner.setRings(ENTRY, RING_MIN, RING_MAX);
		Planner.setShore(ENTRY, BANK_ROW, LEAST_WET);
		Planner.setSiteTest(ENTRY, Watermills::siteOk);
	}

	/** The watermill in every settlement's catalogue, built only when a river town lacks a mill ({@link TownNeeds}). */
	static void registerCatalogue() {
		for (FactionType type : new FactionType[] {FactionType.KINGDOM, FactionType.FIEFDOM, FactionType.VILLAGE}) {
			Blueprint.register(type, new Blueprint.Entry(ENTRY, (level, faction, variant) -> mill(Buildings.Kit.of(level, faction, variant, variant)),
				1, Integer.MAX_VALUE));
		}
	}

	// ---- the river -----------------------------------------------------------------------------------------------------------

	/** Moving water at {@code pos}: water that isn't still (a flowing level, or a current through it). */
	static boolean running(ServerLevel level, BlockPos pos) {
		FluidState fluid = level.getFluidState(pos);
		return fluid.is(FluidTags.WATER) && (!fluid.isSource() || fluid.getFlow(level, pos).lengthSqr() >= 1.0E-4);
	}

	/** (w1) Running water at the surface in at least {@link #RIVER_LEAST} spots within {@link #RIVER_REACH} of {@code seat} (loaded land only). */
	static boolean river(ServerLevel level, BlockPos seat) {
		int found = 0;
		for (int dx = -RIVER_REACH; dx <= RIVER_REACH; dx += RIVER_STEP) {
			for (int dz = -RIVER_REACH; dz <= RIVER_REACH; dz += RIVER_STEP) {
				if (dx * dx + dz * dz > RIVER_REACH * RIVER_REACH) {
					continue;
				}
				BlockPos column = seat.offset(dx, 0, dz);
				// (with the land round it: a current is read from the water beside it)
				if (!Loaded.made(level, column.getX() - 1, column.getZ() - 1, column.getX() + 1, column.getZ() + 1)) {
					continue;
				}
				BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
				if (running(level, surface) && ++found >= RIVER_LEAST) {
					return true;
				}
			}
		}
		return false;
	}

	/** Where the blueprint's {@code (x, y, z)} lands, its origin at {@code origin} (floor height), turned. */
	private static BlockPos at(Blueprint bp, BlockPos origin, Rotation rotation, int x, int y, int z) {
		return origin.offset(Planner.turn(bp, new BlockPos(x, y, z), rotation));
	}

	/**
	 * (w1) A site the usual shore tests passed is the watermill's when its wheel's row lies over water level with the bank or a
	 * block under it (the hub a block over the water), and water runs in at least two of the spots Kitchen's wheel feels the
	 * current in: the bottom of its sweep (a block under the water's top) and the two lowest of each side (the top).
	 */
	static boolean siteOk(ServerLevel level, Blueprint bp, BlockPos origin, Rotation rotation) {
		int floor = origin.getY(), runs = 0;
		for (int a = -WHEEL_RADIUS; a <= WHEEL_RADIUS; a++) {
			BlockPos column = at(bp, origin, rotation, MID + a, 0, WHEEL_ROW);
			BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			if (!level.getFluidState(surface).is(FluidTags.WATER) || surface.getY() > floor || surface.getY() < floor - 1) {
				return false;
			}
			if (Math.abs(a) == WHEEL_RADIUS && running(level, surface)) {
				runs++;
			}
			if (running(level, surface.below())) {
				runs++;
			}
		}
		return runs >= 2;
	}

	// ---- the mill ------------------------------------------------------------------------------------------------------------

	/**
	 * (w2) The watermill (9 x 9, its door north toward the town): a timber mill house (7 x 5) under a gabled roof, the grindstone
	 * inside on the shaft that runs out through the back wall, over the plank landing on the bank, to the waterwheel's hub out in
	 * the current between two posts under a beam. A barrel, sacks of grain (hay) and a lantern inside. Without Kitchen the hub is
	 * a bare log and the stone a plain grindstone.
	 */
	static Blueprint mill(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(ENTRY, W, D, HEIGHT);
		Palette p = k.p;
		int x0 = 1, x1 = 7, z0 = 0, z1 = HOUSE_BACK;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				s.set(x, 0, z, p.floor());
				boolean side = x == x0 || x == x1, end = z == z0 || z == z1;
				if (!side && !end) {
					continue;
				}
				for (int y = 1; y <= 4; y++) {
					s.set(x, y, z, side && end ? p.log() : y <= 2 ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks());
				}
			}
		}
		s.gableX(x0, x1, z0, z1, 5, k.roofStairs, k.roofSlab, p.planks());
		s.door(MID, 1, z0, Direction.NORTH, k.door);
		s.set(x0, 2, 2, k.pane);
		s.set(x1, 2, 2, k.pane);
		s.set(2, 2, z0, k.pane);
		s.set(6, 2, z0, k.pane);
		// inside: the sacks of grain and a barrel by the stone, a lantern over it
		s.set(2, 1, 3, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		s.set(6, 1, 3, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(6, 2, 3, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(2, 1, 1, Blocks.HAY_BLOCK.defaultBlockState());
		s.set(MID, 4, 2, Buildings.Sketch.hanging(Blocks.LANTERN));
		// the landing on the bank, a rail at its ends
		for (int x = 0; x < W; x++) {
			s.set(x, 0, BANK_ROW, p.planks());
		}
		s.set(0, 1, BANK_ROW, p.fence());
		s.set(W - 1, 1, BANK_ROW, p.fence());
		// the wheel's posts and the beam over it (clear of its sweep: two blocks round the hub)
		for (int x : new int[] {POST_WEST, POST_EAST}) {
			for (int y = 0; y <= 4; y++) {
				s.set(x, y, WHEEL_ROW, p.log());
			}
		}
		for (int x = POST_WEST + 1; x < POST_EAST; x++) {
			s.set(x, 4, WHEEL_ROW, Buildings.Sketch.lying(p.log(), Direction.Axis.X));
		}
		// the mill: the stone inside, the shaft out through the back wall and over the landing, the wheel's hub
		s.set(MID, 1, 3, grindstone());
		for (int z = HOUSE_BACK; z < WHEEL_ROW; z++) {
			s.set(MID, 1, z, SteamGoods.shaft(Direction.Axis.Z));
		}
		BlockState wheel = SteamGoods.waterwheel(Direction.NORTH);
		s.set(MID, 1, WHEEL_ROW, wheel != null ? wheel : SteamGoods.axis(p.log(), Direction.Axis.Z));
		return s.done();
	}

	/** Kitchen's grindstone, facing north; vanilla's grindstone without Kitchen. */
	private static BlockState grindstone() {
		Block block = SteamGoods.block(SteamGoods.KITCHEN, "grindstone");
		if (block == null) {
			return Blocks.GRINDSTONE.defaultBlockState();
		}
		BlockState state = block.defaultBlockState();
		return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) : state;
	}

	// ---- set to the water once built ------------------------------------------------------------------------------------------

	/**
	 * A finished watermill set to the river as it is now ({@link Construction}'s builders lay nothing into water): the wheel
	 * a block over the water (a block lower, shaft and stone with it, where the river runs a block under the bank), its sweep
	 * under the water dug out to water and over it cleared, its posts run down to the bed, the landing laid over the water.
	 */
	static void built(ServerLevel level, Faction f, String entry, Planner.Layout l, Rotation rotation) {
		if (!entry.equals(ENTRY)) {
			return;
		}
		Blueprint bp = l.blueprint();
		BlockPos origin = l.min();
		int floor = origin.getY();
		Integer water = surface(level, at(bp, origin, rotation, MID, 0, WHEEL_ROW), floor);
		if (water != null) {
			int drop = water + 1 - (floor + 1);
			if (drop < 0) {
				lower(level, bp, origin, rotation, drop);
			}
			dig(level, bp, origin, rotation, water, water + 1 - floor);
		}
		// the landing over any water (in the planks its dry end was laid in), and the posts down to the bed
		Palette palette = Palette.at(level, f.seat());
		BlockState planks = palette.planks();
		for (int x = 0; x < W; x++) {
			BlockState laid = level.getBlockState(at(bp, origin, rotation, x, 0, BANK_ROW));
			if (laid.is(BlockTags.PLANKS)) {
				planks = laid;
				break;
			}
		}
		for (int x = 0; x < W; x++) {
			BlockPos plank = at(bp, origin, rotation, x, 0, BANK_ROW);
			if (!level.getFluidState(plank).isEmpty() && level.getBlockState(plank).canBeReplaced()) {
				level.setBlock(plank, planks, Block.UPDATE_ALL);
			}
		}
		BlockState post = level.getBlockState(at(bp, origin, rotation, POST_WEST, 1, WHEEL_ROW));
		if (!post.is(BlockTags.LOGS)) {
			post = palette.log();
		}
		for (int x : new int[] {POST_WEST, POST_EAST}) {
			BlockPos column = at(bp, origin, rotation, x, 0, WHEEL_ROW);
			for (int y = 0; y >= -POST_DEPTH; y--) {
				BlockPos pos = column.above(y);
				BlockState there = level.getBlockState(pos);
				if (!(there.isAir() || there.canBeReplaced())) {
					break;
				}
				level.setBlock(pos, post, Block.UPDATE_ALL);
			}
		}
		Mills.forget(f.id());
	}

	/** The top of the water in {@code column} from a block over the floor down, or null if there's none near. */
	private static @Nullable Integer surface(ServerLevel level, BlockPos column, int floor) {
		for (int y = floor + 1; y >= floor - 3; y--) {
			if (level.getFluidState(column.atY(y)).is(FluidTags.WATER)) {
				return y;
			}
		}
		return null;
	}

	/** The wheel, shaft and stone moved {@code -drop} blocks down; the house's back wall and the landing patched round them. */
	private static void lower(ServerLevel level, Blueprint bp, BlockPos origin, Rotation rotation, int drop) {
		for (int z = 3; z <= WHEEL_ROW; z++) {
			BlockPos from = at(bp, origin, rotation, MID, 1, z), to = from.above(drop);
			BlockState piece = level.getBlockState(from);
			level.setBlock(to, piece, Block.UPDATE_ALL);
			// (the back wall closed over the shaft; elsewhere open: the stone sunk in the floor, the landing over the shaft)
			level.setBlock(from, z == HOUSE_BACK ? level.getBlockState(at(bp, origin, rotation, MID - 1, 1, HOUSE_BACK)) : Blocks.AIR.defaultBlockState(),
				Block.UPDATE_ALL);
		}
	}

	/**
	 * The wheel's sweep round its hub ({@code hubUp} over the floor): under the water's top dug out to water (the river bed and
	 * weed out), over it cleared of anything natural.
	 */
	private static void dig(ServerLevel level, Blueprint bp, BlockPos origin, Rotation rotation, int water, int hubUp) {
		// (the river's own water, so a river with a current of its own runs through the dug spots too)
		BlockState river = level.getBlockState(at(bp, origin, rotation, MID, 0, WHEEL_ROW).atY(water));
		BlockState fill = river.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && river.getFluidState().isSource()
			&& river.getFluidState().is(FluidTags.WATER) ? river : Blocks.WATER.defaultBlockState();
		for (int a = -WHEEL_RADIUS; a <= WHEEL_RADIUS; a++) {
			BlockPos column = at(bp, origin, rotation, MID + a, 0, WHEEL_ROW);
			for (int b = -WHEEL_RADIUS; b <= WHEEL_RADIUS; b++) {
				if (a == 0 && b == 0) {
					continue;
				}
				BlockPos pos = column.above(hubUp + b);
				BlockState there = level.getBlockState(pos);
				if (pos.getY() <= water) {
					if (!(there.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) && there.getDestroySpeed(level, pos) >= 0.0F
						&& !there.is(BlockTags.LOGS)) {
						level.setBlock(pos, fill, Block.UPDATE_ALL);
					}
				} else if (!there.isAir() && Construction.clearable(there)) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
	}

	// ---- the miller's checks --------------------------------------------------------------------------------------------------

	/** (w5) The river's up round the wheel at {@code hub}: water at the hub's height beside it, or over it. */
	static boolean flooded(ServerLevel level, BlockPos hub) {
		Direction across = across(level, hub);
		return level.getFluidState(hub.above()).is(FluidTags.WATER) || level.getFluidState(hub.relative(across)).is(FluidTags.WATER)
			|| level.getFluidState(hub.relative(across.getOpposite())).is(FluidTags.WATER);
	}

	/** (w5) The river's frozen round the wheel at {@code hub}: ice in the row under the hub. */
	static boolean frozen(ServerLevel level, BlockPos hub) {
		Direction across = across(level, hub);
		for (int a = -WHEEL_RADIUS; a <= WHEEL_RADIUS; a++) {
			if (level.getBlockState(hub.below().relative(across, a)).is(BlockTags.ICE)) {
				return true;
			}
		}
		return false;
	}

	/** Across the wheel at {@code hub}: its shaft's way turned a quarter (Kitchen's {@code Rotor.across}). */
	private static Direction across(ServerLevel level, BlockPos hub) {
		BlockState state = level.getBlockState(hub);
		Direction shaft = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
		return shaft.getClockWise();
	}
}
