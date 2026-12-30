package com.jaymospowers.power.zfighter.dimmet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

/**
 * The one village on Dimmet: eight houses round a green, with wool nailed over the windows, wool tied round the lamps and packed round the
 * bell, and a fire laid that nobody has lit. Every piece knows what it is once there's nothing left to hide from ({@link #light}).
 */
final class DimmetVillage {
	// ---- tuning ----
	static final int HOUSES = 8;
	private static final double RING = 23.0, POSTS = 12.0;
	/** It all lies this near the middle (blocks). */
	static final int REACH = 30;
	/** The floor you walk on. */
	static final int FLOOR = DimmetLand.GREEN_Y + 1;
	static final BlockPos BELL = new BlockPos(0, FLOOR, 0), FIRE = new BlockPos(0, FLOOR, 7);

	private DimmetVillage() {
	}

	/** Where each block goes: what it is in the dark, and what it is once the lamps are lit (null: the same). */
	private interface Pen {
		void set(int x, int y, int z, BlockState dark, @Nullable BlockState lit);
	}

	/** Its share of the chunk at {@code chunk}, as the land is made. */
	static void lay(WorldGenLevel level, ChunkPos chunk) {
		if (chunk.getMinBlockX() > REACH || chunk.getMaxBlockX() < -REACH || chunk.getMinBlockZ() > REACH || chunk.getMaxBlockZ() < -REACH) {
			return;
		}
		draw((x, y, z, dark, lit) -> {
			if (x >> 4 == chunk.getMinBlockX() >> 4 && z >> 4 == chunk.getMinBlockZ() >> 4) {
				level.setBlock(new BlockPos(x, y, z), dark, Block.UPDATE_CLIENTS);
			}
		});
	}

	/** The wool comes down and the lamps are lit, wherever they're still as they were. */
	static void light(ServerLevel level) {
		draw((x, y, z, dark, lit) -> {
			BlockPos at = new BlockPos(x, y, z);
			if (lit != null && level.getBlockState(at) == dark) {
				level.setBlock(at, lit, Block.UPDATE_ALL);
			}
		});
	}

	/** The middle of house {@code i}'s floor, to stand in. */
	static BlockPos house(int i) {
		double turn = Math.PI * 2.0 * (i + 0.5) / HOUSES;
		return new BlockPos((int) Math.round(Math.cos(turn) * RING), FLOOR, (int) Math.round(Math.sin(turn) * RING));
	}

	/** Which way house {@code i}'s door looks: onto the green. */
	private static Direction front(int i) {
		BlockPos at = house(i);
		return Math.abs(at.getX()) >= Math.abs(at.getZ()) ? at.getX() > 0 ? Direction.WEST : Direction.EAST : at.getZ() > 0 ? Direction.NORTH : Direction.SOUTH;
	}

	private static void draw(Pen pen) {
		BlockState wool = Blocks.WOOL.pick(DyeColor.BLACK).defaultBlockState(), air = Blocks.AIR.defaultBlockState(), lamp = Blocks.LANTERN.defaultBlockState(),
			fence = Blocks.DARK_OAK_FENCE.defaultBlockState(), stone = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		for (int i = 0; i < HOUSES; i++) {
			house(pen, house(i), front(i));
			double turn = Math.PI * 2.0 * i / HOUSES;
			int x = (int) Math.round(Math.cos(turn) * POSTS), z = (int) Math.round(Math.sin(turn) * POSTS);
			pen.set(x, FLOOR, z, fence, null);
			pen.set(x, FLOOR + 1, z, fence, null);
			pen.set(x, FLOOR + 2, z, wool, lamp);
		}
		// the bell, packed in wool so it can't be heard
		int bx = BELL.getX(), bz = BELL.getZ();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				pen.set(bx + dx, FLOOR - 1, bz + dz, stone, null);
				if (Math.abs(dx) + Math.abs(dz) == 1) {
					pen.set(bx + dx, FLOOR, bz + dz, wool, air);
				}
			}
		}
		pen.set(bx, FLOOR, bz, Blocks.BELL.defaultBlockState(), null);
		pen.set(bx, FLOOR + 1, bz, wool, air);
		// the fire, laid and never lit, and two logs to sit on
		pen.set(FIRE.getX(), FLOOR - 1, FIRE.getZ(), stone, null);
		pen.set(FIRE.getX(), FLOOR, FIRE.getZ(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
		BlockState seat = Blocks.STRIPPED_PALE_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
		for (int dz = -1; dz <= 1; dz++) {
			pen.set(FIRE.getX() - 3, FLOOR, FIRE.getZ() + dz, seat, null);
			pen.set(FIRE.getX() + 3, FLOOR, FIRE.getZ() + dz, seat, null);
		}
		// what they live on: two beds of mushrooms
		for (int side = -1; side <= 1; side += 2) {
			for (int dx = 0; dx < 4; dx++) {
				for (int dz = -4; dz <= -1; dz++) {
					int x = side * (5 + dx);
					pen.set(x, FLOOR - 1, dz, Blocks.MYCELIUM.defaultBlockState(), null);
					if ((dx + dz & 1) == 0) {
						pen.set(x, FLOOR, dz, (side < 0 ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM).defaultBlockState(), null);
					}
				}
			}
		}
	}

	/** One house, seven blocks square, its door on its {@code front}. */
	private static void house(Pen pen, BlockPos middle, Direction front) {
		BlockState log = Blocks.DARK_OAK_LOG.defaultBlockState(), planks = Blocks.DARK_OAK_PLANKS.defaultBlockState(), slab = Blocks.DARK_OAK_SLAB.defaultBlockState(),
			wool = Blocks.WOOL.pick(DyeColor.BLACK).defaultBlockState(), glass = Blocks.GLASS.defaultBlockState(), stone = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		Direction side = front.getClockWise();
		for (int u = -4; u <= 4; u++) {
			for (int v = -4; v <= 4; v++) {
				int au = Math.abs(u), av = Math.abs(v), x = middle.getX() + side.getStepX() * u + front.getStepX() * v, z = middle.getZ() + side.getStepZ() * u + front.getStepZ() * v;
				int out = Math.max(au, av);
				// the roof, in steps
				pen.set(x, FLOOR + 3, z, out == 4 ? slab : planks, null);
				if (out <= 3) {
					pen.set(x, FLOOR + 4, z, out == 3 ? slab : planks, null);
				}
				if (out <= 2) {
					pen.set(x, FLOOR + 5, z, slab, null);
				}
				if (out > 3) {
					continue;
				}
				pen.set(x, FLOOR - 1, z, out == 3 ? stone : planks, null);
				if (out < 3) {
					continue;
				}
				for (int y = 0; y < 3; y++) {
					if (v == 3 && u == 0 && y < 2) {
						pen.set(x, FLOOR + y, z, Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, front)
							.setValue(DoorBlock.HALF, y == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER), null);
						continue;
					}
					boolean window = y == 1 && (av == 3 && au == 2 && v > 0 || av == 3 && u == 0 || au == 3 && v == 0);
					pen.set(x, FLOOR + y, z, au == 3 && av == 3 ? log : window ? wool : planks, window ? glass : null);
				}
			}
		}
		// inside: a bed, a barrel with a candle on it, and the lamp, tied up
		BlockState bed = Blocks.BED.pick(DyeColor.BLACK).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, front.getOpposite());
		inside(pen, middle, front, side, -2, 0, -1, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT), null);
		inside(pen, middle, front, side, -2, 0, -2, bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), null);
		inside(pen, middle, front, side, 2, 0, -2, Blocks.BARREL.defaultBlockState(), null);
		inside(pen, middle, front, side, 2, 1, -2, Blocks.CANDLE.defaultBlockState(), Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true));
		inside(pen, middle, front, side, 0, 2, 0, wool, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	private static void inside(Pen pen, BlockPos middle, Direction front, Direction side, int u, int y, int v, BlockState dark, @Nullable BlockState lit) {
		pen.set(middle.getX() + side.getStepX() * u + front.getStepX() * v, FLOOR + y, middle.getZ() + side.getStepZ() * u + front.getStepZ() * v, dark, lit);
	}
}
