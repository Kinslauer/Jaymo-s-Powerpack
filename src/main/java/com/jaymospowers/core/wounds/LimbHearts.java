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
				Class<?> stats = Class.forName("com.jaymoskingdoms.player.skills.Stats");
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

	/** What a creature's stats add to its parts' pools, in health points (half-hearts): Grit's to every part, Endurance's to legs and feet too. */
	public record Bonus(float limb, float leg) {
		public static final Bonus NONE = new Bonus(0.0F, 0.0F);

		/** The extra health points on {@code part}'s pool. */
		public float points(BodyPart part) {
			return Math.max(0.0F, isLegOrFoot(part) ? this.limb + this.leg : this.limb);
		}
	}

	/**
	 * {@code entity}'s stat bonus, looked up once (two calls into Jaymo's Kingdoms): take it before a loop over the parts.
	 * Kingdoms syncs a player's stats to that player only, as the parts are, so on a client another player's is {@link Bonus#NONE}.
	 */
	public static Bonus of(LivingEntity entity) {
		if (!(entity instanceof Player player) || LIMB_POINTS == null) {
			return Bonus.NONE;
		}
		return new Bonus(invoke(LIMB_POINTS, player), invoke(LEG_POINTS, player));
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
