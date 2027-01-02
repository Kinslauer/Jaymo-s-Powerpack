package com.jaymospowers.test.flesh;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Test-only: the ground a case is played on, a checkered floor so a sliding foot shows, and its solid boxes. */
final class Stages {
	private static final int OUT = 13;
	/** How far grass goes round a set that is up in the air. */
	private static final int FIELD = 64;

	private Stages() {
	}

	static void field(final ServerLevel level, final BlockPos at) {
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FIELD, -1, -FIELD), at.offset(FIELD, -1, FIELD))) {
			if (level.getBlockState(p).isAir()) {
				level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
			}
		}
	}

	static void build(final ServerLevel level, final BlockPos at, final String kind) {
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-OUT, -1, -OUT), at.offset(OUT, 9, OUT))) {
			final int y = p.getY() - at.getY();
			level.setBlock(p, y >= 0 ? Blocks.AIR.defaultBlockState() : checker(p), 2);
		}
		switch (kind) {
			case "flat" -> { }
			// nothing underfoot from two steps ahead (+z): a long arm swung down there meets no ground
			case "brink" -> {
				for (BlockPos p : BlockPos.betweenClosed(at.offset(-5, -4, 2), at.offset(5, -1, 9))) {
					level.setBlock(p, p.getY() - at.getY() > -4 ? Blocks.AIR.defaultBlockState() : checker(p), 2);
				}
			}
			// slabs to the body's left (+x), from just beside it on
			case "slab" -> {
				for (BlockPos p : BlockPos.betweenClosed(at.offset(1, 0, -3), at.offset(5, 0, 3))) {
					level.setBlock(p, ((p.getX() + p.getZ() & 1) == 0 ? Blocks.STONE_SLAB : Blocks.POLISHED_ANDESITE_SLAB).defaultBlockState(), 2);
				}
			}
			// a wall two blocks high before the body (+z), flat on top
			case "ledge" -> {
				for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, 0, 1), at.offset(2, 1, 3))) {
					level.setBlock(p, checker(p), 2);
				}
			}
			// up towards the body's front (+z): shoved from there, it goes backwards down them
			case "stairs" -> {
				for (int z = -3; z <= 2; z++) {
					for (int x = -1; x <= 1; x++) {
						final BlockPos p = at.offset(x, z + 3, z);
						for (int y = 0; y < z + 3; y++) {
							level.setBlock(at.offset(x, y, z), checker(at.offset(x, y, z)), 2);
						}
						final BlockState stair = ((x + z & 1) == 0 ? Blocks.QUARTZ_STAIRS : Blocks.SMOOTH_QUARTZ_STAIRS).defaultBlockState();
						level.setBlock(p, stair.setValue(StairBlock.FACING, Direction.SOUTH), 2);
					}
				}
			}
			// a hillside, half a block up each step ahead (+z), flat at its foot and its top
			case "slope" -> {
				for (BlockPos p : BlockPos.betweenClosed(at.offset(-9, 0, -7), at.offset(9, 6, OUT))) {
					final int half = Math.min(13, p.getZ() - at.getZ() + 7) - 2 * (p.getY() - at.getY());
					if (half > 0) {
						level.setBlock(p, half > 1 ? checker(p) : ((p.getX() + p.getZ() & 1) == 0 ? Blocks.STONE_SLAB : Blocks.POLISHED_ANDESITE_SLAB).defaultBlockState(), 2);
					}
				}
			}
			default -> throw new IllegalStateException("No such ground: " + kind);
		}
	}

	private static BlockState checker(final BlockPos p) {
		return ((p.getX() + p.getY() + p.getZ() & 1) == 0 ? Blocks.STONE.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState());
	}

	/** How high someone standing here (a block wide hitbox's middle) has their feet. */
	static double top(final ServerLevel level, final double x, final double z, final int from) {
		double top = -1.0E9;
		final AABB column = new AABB(x - 0.3, level.getMinY(), z - 0.3, x + 0.3, from, z + 0.3);
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(x - 0.3, from - 16, z - 0.3), BlockPos.containing(x + 0.3, from, z + 0.3))) {
			for (AABB box : level.getBlockState(p).getCollisionShape(level, p).toAabbs()) {
				final AABB here = box.move(p);
				if (here.intersects(column)) {
					top = Math.max(top, here.maxY);
				}
			}
		}
		return top;
	}

	/** The solid boxes of the set, whole blocks in a row joined, as the dump's first line wants them. */
	static String boxes(final ServerLevel level, final BlockPos at) {
		final List<AABB> out = new ArrayList<>();
		for (int y = -1; y <= 9; y++) {
			for (int z = -OUT; z <= OUT; z++) {
				AABB run = null;
				for (int x = -OUT; x <= OUT; x++) {
					final BlockPos p = at.offset(x, y, z);
					for (AABB box : level.getBlockState(p).getCollisionShape(level, p).toAabbs()) {
						final AABB here = box.move(p);
						if (run != null && run.maxX == here.minX && run.minY == here.minY && run.maxY == here.maxY && run.minZ == here.minZ && run.maxZ == here.maxZ) {
							run = new AABB(run.minX, run.minY, run.minZ, here.maxX, run.maxY, run.maxZ);
							out.set(out.size() - 1, run);
						} else {
							run = here;
							out.add(run);
						}
					}
				}
			}
		}
		final StringBuilder text = new StringBuilder("[");
		for (AABB b : out) {
			text.append(text.length() == 1 ? "" : ",").append('[').append(b.minX).append(',').append(b.minY).append(',').append(b.minZ).append(',').append(b.maxX).append(',')
				.append(b.maxY).append(',').append(b.maxZ).append(']');
		}
		return text.append(']').toString();
	}
}
