package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.RagdollWorld;

/**
 * The ragdolls' world as a balancing body's ground: the same solid boxes, less those that are really points of other
 * bodies, which nobody stands on. Keeps one list, so asking allocates nothing once it has grown; one for each body.
 * While that body stays over the same blocks they are read again only every {@value #KEEPS}th time it asks.
 */
public final class RagdollGround implements Ground {
	private final RagdollWorld world;
	private final RagdollWorld.Boxes boxes = new RagdollWorld.Boxes();
	/** A block broken or placed beside a body is noticed this much later at most: three ticks. */
	private static final int KEEPS = 4;
	/** More blocks than this aren't all read: which are left out goes by more than the blocks the bounds are in. */
	private static final long MOST = 4096;
	private int x0, y0, z0, x1, y1, z1, age = KEEPS;
	private long reading;

	public RagdollGround(RagdollWorld world) {
		this.world = world;
	}

	/** What it has read counts no more: for a body at rest, which doesn't ask, so that it starts out on the blocks there are then. */
	public void forget() {
		age = KEEPS;
	}

	@Override
	public long reading() {
		return reading;
	}

	@Override
	public boolean keeps(long reading, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		boolean same = reading == this.reading && age + 1 < KEEPS && Math.floor(minX) == x0 && Math.floor(minY) == y0 && Math.floor(minZ) == z0 && Math.floor(maxX) == x1
			&& Math.floor(maxY) == y1 && Math.floor(maxZ) == z1 && (x1 - x0 + 1L) * (y1 - y0 + 1L) * (z1 - z0 + 1L) <= MOST;
		if (same) {
			age++;
		}
		return same;
	}

	@Override
	public void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Solids out) {
		int ax = (int) Math.floor(minX), ay = (int) Math.floor(minY), az = (int) Math.floor(minZ);
		int bx = (int) Math.floor(maxX), by = (int) Math.floor(maxY), bz = (int) Math.floor(maxZ);
		if (++age >= KEEPS || ax != x0 || ay != y0 || az != z0 || bx != x1 || by != y1 || bz != z1
			|| (bx - ax + 1L) * (by - ay + 1L) * (bz - az + 1L) > MOST) {
			boxes.clear();
			world.solids(minX, minY, minZ, maxX, maxY, maxZ, boxes);
			x0 = ax;
			y0 = ay;
			z0 = az;
			x1 = bx;
			y1 = by;
			z1 = bz;
			age = 0;
			reading++;
		}
		for (int b = 0; b < boxes.size(); b++) {
			if (!boxes.body(b)) {
				out.add(boxes.get(b, 0), boxes.get(b, 1), boxes.get(b, 2), boxes.get(b, 3), boxes.get(b, 4), boxes.get(b, 5));
			}
		}
	}
}
