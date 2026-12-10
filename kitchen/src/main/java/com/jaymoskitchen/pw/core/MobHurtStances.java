package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.core.wounds.BodyPart;
import net.minecraft.world.entity.LivingEntity;

/**
 * Stand-in for Powers' hurt stances in Kitchen's port: they come from Powers' wounds, which Vanilla+ leaves out (Andy's
 * pick, 2026-12-10), so no body is ever drawn hunched or limping from a hurt part. The hit flinches still play.
 */
public final class MobHurtStances {
	private MobHurtStances() {
	}

	public static int hurt(LivingEntity entity) {
		return 0;
	}

	public static int bit(BodyPart part) {
		return 1 << part.ordinal();
	}
}
