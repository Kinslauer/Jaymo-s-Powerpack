package com.jaymospowers.core.wounds;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * Andy (2026-12-17): "bushes shouldnt be able to prick you to death like they do". A berry bush's thorns sting anyone
 * pushing through, but never take a body below {@link #FLOOR} (one heart), so they can't down it, and they don't touch
 * anyone already downed (otherwise a body that went down in the bush was pricked on and on as it crawled out, and in the
 * end finished there). Players, people and animals alike.
 */
public final class BushPricks {
	/** The least health a prick leaves a body with (health points: one heart). */
	static final float FLOOR = 2.0F;

	private BushPricks() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !prick(source) || lands(entity, amount));
	}

	/** Whether {@code source} is a bush's thorns. */
	static boolean prick(DamageSource source) {
		return source.is(DamageTypes.SWEET_BERRY_BUSH);
	}

	/** Whether a prick of {@code amount} may land on {@code body}: not on the downed, and never below {@link #FLOOR}. */
	static boolean lands(LivingEntity body, float amount) {
		return !Downed.isDowned(body) && body.getHealth() - amount >= FLOOR;
	}
}
