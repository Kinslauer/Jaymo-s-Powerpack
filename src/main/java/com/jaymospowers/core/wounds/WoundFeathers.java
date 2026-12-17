package com.jaymospowers.core.wounds;

import com.jaymospowers.stamina.Feathers;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy's Kingdom Come pick m6 (2026-12-17): "Hunger, heat and drowning already hold part of your feathers back." His answer:
 * "wounds and bleeding hold some back too, shown on the bar like the others" ({@link Feathers#WOUNDS}).
 * <ul>
 * <li>Deep wounds: each part's damage past the bruise line ({@link Wounds#PATCH_FROM}), averaged over the body, holds back
 * up to {@link #DEEP_MOST} of the row.</li>
 * <li>Each broken limb holds back {@link #BROKEN_EACH}, and each bleeding part {@link #BLEED_EACH} (half-feathers).</li>
 * <li>All together never more than {@link #MOST} of the row. Bruises hold nothing back: they mend by themselves.</li>
 * </ul>
 */
public final class WoundFeathers {
	/** The most of the row deep wounds hold back (a body wounded through), and the most all of it together does. */
	static final float DEEP_MOST = 0.5F, MOST = 0.5F;
	/** Half-feathers each broken limb and each bleeding part holds back. */
	static final int BROKEN_EACH = 2 * Feathers.SCALE, BLEED_EACH = 2 * Feathers.SCALE;

	private WoundFeathers() {
	}

	public static void init() {
		Feathers.addPenalty(Feathers.WOUNDS, WoundFeathers::held);
	}

	/** What {@code player}'s wounds hold back of their row (half-feathers). */
	static int held(ServerPlayer player) {
		int max = Feathers.view(player).max();
		float deep = 0.0F;
		BodyPlan plan = BodyPlan.of(player);
		if (plan != null && plan != BodyPlan.SIMPLE && plan.size() > 0) {
			for (int i = 0; i < plan.size(); i++) {
				float missing = 1.0F - Wounds.fraction(player, plan.part(i));
				deep += Math.max(0.0F, missing - Wounds.PATCH_FROM) / (1.0F - Wounds.PATCH_FROM);
			}
			deep /= plan.size();
		}
		int held = Math.round(max * DEEP_MOST * deep) + BROKEN_EACH * Wounds.brokenLimbs(player)
			+ BLEED_EACH * Integer.bitCount(Bleeding.bleeding(player));
		return Math.min(held, Math.round(max * MOST));
	}
}
