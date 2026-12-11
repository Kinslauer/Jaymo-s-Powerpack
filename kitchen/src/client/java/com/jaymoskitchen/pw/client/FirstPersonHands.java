package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.client.power.web.FirstPersonCompat;
import com.jaymoskitchen.pw.combat.CombatStance;
import net.minecraft.world.entity.player.Player;

/**
 * Whose arms you see in first person with First-person Model: in combat mode, the first-person hands, so Kitchen's swings,
 * heavy wind-ups, punches and guard show ({@code FirstPersonCombatStance} draws them on the hands, and First-person Model
 * switches the hands off for the body's arms, which sit low and out of view); the body still shows below them. Out of
 * combat mode the body's own arms, as First-person Model has them. Andy (Vanilla+, 2026-12-11): "the first person
 * animations were not working ... i didnt see the animation in FPV".
 */
public final class FirstPersonHands {
	private FirstPersonHands() {
	}

	/** First-person Model shows the first-person hands (and hides the body's arms) for {@code player} just now. */
	public static boolean vanilla(Player player) {
		return CombatStance.on(player);
	}

	/** Your arms are the body's (First-person Model drawing them), so no first-person hands are drawn. */
	public static boolean onBody(Player player) {
		return FirstPersonCompat.bodyShown() && !vanilla(player);
	}
}
