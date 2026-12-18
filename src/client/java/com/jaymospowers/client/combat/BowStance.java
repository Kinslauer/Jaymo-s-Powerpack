package com.jaymospowers.client.combat;

import com.jaymospowers.combat.BowSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How a bow is carried in combat mode (Andy's bow picks m1, 2026-12-18): their bow idle, walk, walk back, sprint and jump,
 * low in the off-stance or raised in the aimed stance the grip key swaps to (BowSet.AIMED). The clips are in Jaymo's Kingdoms
 * ({@code tools/sof_clips.py}); BowSet only holds a bow to them when Kingdoms is there. The walk, sprint and jump clips have
 * no legs, which stay on the vanilla walk.
 */
final class BowStance {
	private static final String NS = "jaymoskingdoms:sof_bow_";

	private BowStance() {
	}

	/** The carry clip for {@code entity} just now; {@code running} when it sprints. */
	static String clip(LivingEntity entity, boolean moving, boolean running) {
		String base = NS + (BowSet.aimed(entity) ? "aimed_" : "");
		if (!entity.onGround() && !entity.isInWater() && !entity.isPassenger()) {
			return base + "jump";
		}
		if (running) {
			return base + "sprint";
		}
		if (!moving) {
			return base + "idle";
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, entity.getYRot());
		Vec3 going = entity.getDeltaMovement();
		return base + (going.x * facing.x + going.z * facing.z < 0.0 ? "walk_back" : "walk");
	}
}
