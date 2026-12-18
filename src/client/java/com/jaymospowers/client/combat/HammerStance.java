package com.jaymospowers.client.combat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How a hammer in both hands is carried and guarded in combat mode (Andy's Spirit of Fight picks, 2026-12-18): a9, their
 * hammer idle, walk, walk back, sprint, jump and fall; a10, their hammer block as the middle guard line, raised and
 * lowered for the high and low. The clips are in Jaymo's Kingdoms ({@code tools/sof_clips.py}); combat.HammerSet only
 * holds a hammer to them when Kingdoms is there. Walking, sprinting and a guard on the move leave the legs to the vanilla
 * walk.
 */
final class HammerStance {
	private static final String NS = "jaymoskingdoms:sof_hammer_";
	static final String RUN = NS + "sprint";

	private HammerStance() {
	}

	/** The carry or guard clip for {@code entity} just now; {@code line} the guard line's suffix (FieryCombatClient#line). */
	static String clip(LivingEntity entity, boolean guard, boolean moving, String line) {
		if (guard) {
			String tilt = line.equals("_high") || line.equals("_low") ? line : "";
			return NS + (moving ? "move_guard" : "guard") + tilt;
		}
		if (!entity.onGround() && !entity.isInWater() && !entity.isPassenger()) {
			return NS + (entity.getDeltaMovement().y > 0.0 ? "jump" : "fall");
		}
		if (!moving) {
			return NS + "idle";
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, entity.getYRot());
		Vec3 going = entity.getDeltaMovement();
		return NS + (going.x * facing.x + going.z * facing.z < 0.0 ? "walk_back" : "walk");
	}
}
