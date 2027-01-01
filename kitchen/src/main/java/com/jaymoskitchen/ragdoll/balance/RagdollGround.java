package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.RagdollWorld;

/**
 * The ragdolls' world as a balancing body's ground: the same solid boxes, less those that are really points of other
 * bodies, which nobody stands on. Keeps one list, so asking allocates nothing once it has grown; one for each body.
 */
public final class RagdollGround implements Ground {
	private final RagdollWorld world;
	private final RagdollWorld.Boxes boxes = new RagdollWorld.Boxes();

	public RagdollGround(RagdollWorld world) {
		this.world = world;
	}

	@Override
	public void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Solids out) {
		boxes.clear();
		world.solids(minX, minY, minZ, maxX, maxY, maxZ, boxes);
		for (int b = 0; b < boxes.size(); b++) {
			if (!boxes.body(b)) {
				out.add(boxes.get(b, 0), boxes.get(b, 1), boxes.get(b, 2), boxes.get(b, 3), boxes.get(b, 4), boxes.get(b, 5));
			}
		}
	}
}
