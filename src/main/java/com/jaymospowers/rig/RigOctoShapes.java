package com.jaymospowers.rig;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/**
 * The shapes the Octo Core's arms build (Andy's pick A3 from Adventurer's Harness, our own geometry), worked out the same
 * way on both sides: the client draws them as you aim, the server builds them. Every shape is set by two points: two
 * corners for a plane, the middle and a point on the rim for a circle, the foot and the head for stairs.
 */
public final class RigOctoShapes {
	/** The shapes, by the Rig menu's order. */
	public static final int PLANE = 1, HOLLOW_PLANE = 2, CIRCLE = 3, RING = 4, STAIRS = 5;
	public static final int FIRST = PLANE, LAST = STAIRS;
	/** The biggest a shape gets: blocks a side for a plane or stairs, a circle's radius, blocks in all. */
	public static final int MAX_SIDE = 9, MAX_RADIUS = 5, MAX_BLOCKS = 96;

	private RigOctoShapes() {
	}

	/** Whether {@code shape} is one of these. */
	public static boolean is(int shape) {
		return shape >= FIRST && shape <= LAST;
	}

	/** The blocks of {@code shape} set by {@code a} and {@code b}, at most {@link #MAX_BLOCKS}, in building order (bottom up). */
	public static List<BlockPos> blocks(int shape, BlockPos a, BlockPos b) {
		List<BlockPos> out = switch (shape) {
			case PLANE, HOLLOW_PLANE -> plane(a, clampTo(a, b, MAX_SIDE - 1), shape == HOLLOW_PLANE);
			case CIRCLE, RING -> circle(a, b, shape == RING);
			case STAIRS -> stairs(a, clampTo(a, b, MAX_SIDE - 1));
			default -> List.of();
		};
		List<BlockPos> sorted = new ArrayList<>(out);
		sorted.sort((p, q) -> p.getY() != q.getY() ? Integer.compare(p.getY(), q.getY()) : Double.compare(p.distSqr(a), q.distSqr(a)));
		return sorted.size() > MAX_BLOCKS ? sorted.subList(0, MAX_BLOCKS) : sorted;
	}

	/** {@code b}, pulled in so no side from {@code a} is longer than {@code max} blocks past it. */
	static BlockPos clampTo(BlockPos a, BlockPos b, int max) {
		return new BlockPos(a.getX() + Mth.clamp(b.getX() - a.getX(), -max, max), a.getY() + Mth.clamp(b.getY() - a.getY(), -max, max),
			a.getZ() + Mth.clamp(b.getZ() - a.getZ(), -max, max));
	}

	/**
	 * A flat rectangle with corners {@code a} and {@code b}, flattened through {@code a} along whichever axis the two are
	 * closest on (a floor, or a wall either way); hollow keeps only its rim.
	 */
	private static List<BlockPos> plane(BlockPos a, BlockPos b, boolean hollow) {
		int dx = Math.abs(b.getX() - a.getX()), dy = Math.abs(b.getY() - a.getY()), dz = Math.abs(b.getZ() - a.getZ());
		Direction.Axis flat = dy <= dx && dy <= dz ? Direction.Axis.Y : dx <= dz ? Direction.Axis.X : Direction.Axis.Z;
		BlockPos c = switch (flat) {
			case X -> new BlockPos(a.getX(), b.getY(), b.getZ());
			case Y -> new BlockPos(b.getX(), a.getY(), b.getZ());
			case Z -> new BlockPos(b.getX(), b.getY(), a.getZ());
		};
		int minX = Math.min(a.getX(), c.getX()), maxX = Math.max(a.getX(), c.getX()), minY = Math.min(a.getY(), c.getY()), maxY = Math.max(a.getY(), c.getY()),
			minZ = Math.min(a.getZ(), c.getZ()), maxZ = Math.max(a.getZ(), c.getZ());
		List<BlockPos> out = new ArrayList<>();
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					// on the rim: at an end of either of the plane's two spans
					int edges = (x == minX || x == maxX ? 1 : 0) + (y == minY || y == maxY ? 1 : 0) + (z == minZ || z == maxZ ? 1 : 0);
					if (!hollow || edges >= 2) {
						out.add(new BlockPos(x, y, z));
					}
				}
			}
		}
		return out;
	}

	/** A flat circle round {@code middle}, through {@code rim}'s distance (a ring keeps only its edge). */
	private static List<BlockPos> circle(BlockPos middle, BlockPos rim, boolean ring) {
		double dx = rim.getX() - middle.getX(), dz = rim.getZ() - middle.getZ();
		int r = Mth.clamp((int)Math.round(Math.sqrt(dx * dx + dz * dz)), 1, MAX_RADIUS);
		double outer = (r + 0.5) * (r + 0.5), inner = (r - 0.5) * (r - 0.5);
		List<BlockPos> out = new ArrayList<>();
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				double d = x * x + z * z;
				if (d <= outer && (!ring || d >= inner)) {
					out.add(middle.offset(x, 0, z));
				}
			}
		}
		return out;
	}

	/**
	 * Stairs from {@code foot} toward {@code head}: one block up (or down) for each block along the longer level way, as
	 * wide as the other level way reaches, levelling out once they reach {@code head}'s height.
	 */
	private static List<BlockPos> stairs(BlockPos foot, BlockPos head) {
		int dx = head.getX() - foot.getX(), dz = head.getZ() - foot.getZ(), dy = head.getY() - foot.getY();
		boolean alongX = Math.abs(dx) >= Math.abs(dz);
		int length = Math.max(Math.abs(alongX ? dx : dz), Math.abs(dy));
		int step = Integer.signum(alongX ? dx : dz), rise = Integer.signum(dy), across = alongX ? dz : dx;
		if (step == 0) {
			step = 1;
		}
		List<BlockPos> out = new ArrayList<>();
		for (int i = 0; i <= length; i++) {
			int y = foot.getY() + rise * Math.min(i, Math.abs(dy));
			for (int w = Math.min(0, across); w <= Math.max(0, across); w++) {
				out.add(alongX ? new BlockPos(foot.getX() + step * i, y, foot.getZ() + w) : new BlockPos(foot.getX() + w, y, foot.getZ() + step * i));
			}
		}
		return out;
	}

	/** Which way stairs from {@code foot} to {@code head} climb (for a stair block's facing): the way up the flight. */
	public static Direction climb(BlockPos foot, BlockPos head) {
		int dx = head.getX() - foot.getX(), dz = head.getZ() - foot.getZ();
		Direction along = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : dz >= 0 ? Direction.SOUTH : Direction.NORTH;
		return head.getY() >= foot.getY() ? along : along.getOpposite();
	}
}
