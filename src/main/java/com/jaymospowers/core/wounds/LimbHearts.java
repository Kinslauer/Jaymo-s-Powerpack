package com.jaymospowers.core.wounds;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Stat-driven heart scaling for limb pools: reads Jaymo's Kingdoms' Grit and Endurance by reflection so Powers never
 * compiles against Kingdoms. Grit adds half-hearts to every body part; Endurance adds half-hearts to legs and feet.
 * Without Kingdoms, every bonus is zero and pools still scale from base shares and max health (Heart Crystals, meals).
 */
public final class LimbHearts {
	private static final Method LIMB_POINTS;
	private static final Method LEG_POINTS;

	static {
		Method limb = null, leg = null;
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> stats = Class.forName("com.jaymoskingdoms.Stats");
				limb = stats.getMethod("limbHeartPoints", Player.class);
				leg = stats.getMethod("legHeartPoints", Player.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				limb = null;
				leg = null;
			}
		}
		LIMB_POINTS = limb;
		LEG_POINTS = leg;
	}

	private LimbHearts() {
	}

	/** Whether {@code part} is a leg or foot (receives Endurance's extra hearts in addition to Grit's). */
	public static boolean isLegOrFoot(BodyPart part) {
		return switch (part) {
			case LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT, FRONT_LEGS, HIND_LEGS, LEGS -> true;
			default -> false;
		};
	}

	/** Extra health points (half-hearts) {@code entity}'s stats add to {@code part}'s pool. */
	public static float bonusPoints(LivingEntity entity, BodyPart part) {
		if (!(entity instanceof Player player)) {
			return 0.0F;
		}
		float bonus = invoke(LIMB_POINTS, player);
		if (isLegOrFoot(part)) {
			bonus += invoke(LEG_POINTS, player);
		}
		return Math.max(0.0F, bonus);
	}

	private static float invoke(Method method, Player player) {
		if (method == null) {
			return 0.0F;
		}
		try {
			return (float) method.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0.0F;
		}
	}
}
