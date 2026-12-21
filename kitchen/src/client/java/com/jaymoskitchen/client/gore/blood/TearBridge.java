package com.jaymoskitchen.client.gore.blood;

import java.util.function.BiPredicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * For Jaymo's Powers, which reaches the Kitchen by name (it builds against an older Kitchen): whether a stump still bleeds,
 * by its own bleeding, and the arms bleeding on a body it draws. Plain types only, so its method handles can call straight in.
 * Our own code.
 */
public final class TearBridge {
	private TearBridge() {
	}

	/**
	 * Powers' word on whether a stump still bleeds: {@code (body, part) -> bleeding}, {@code part} one of
	 * {@code Tear}'s part bits. A stump that has stopped stops dripping at once, and its run fades.
	 */
	public static void bleeding(BiPredicate<Entity, Integer> bleeding) {
		Heartbeat.bleeding = bleeding;
	}

	/**
	 * The arms of {@code body}, drawn with {@code state}, whose stumps bleed now ({@code arms}: {@code Tear.RIGHT_ARM},
	 * {@code Tear.LEFT_ARM}): blood runs down its side under each.
	 */
	public static void run(Object body, Object state, int arms) {
		if (body instanceof LivingEntity living) {
			BloodRun.extract(living, state, arms);
		}
	}
}
