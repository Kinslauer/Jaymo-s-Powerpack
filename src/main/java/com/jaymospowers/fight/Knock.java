package com.jaymospowers.fight;

import java.util.function.UnaryOperator;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Changes how something struck is moving, and tells everyone (a blow's knock, a pull, a lift). */
public final class Knock {
	private Knock() {
	}

	/** {@code target}'s movement becomes {@code change} of what it was. */
	public static void change(LivingEntity target, UnaryOperator<Vec3> change) {
		target.setDeltaMovement(change.apply(target.getDeltaMovement()));
		target.syncVelocity = true;
	}
}
