package com.jaymospowers.combat;

import com.jaymospowers.combat.strings.Steer;
import com.jaymospowers.stamina.Feathers;
import net.minecraft.server.level.ServerPlayer;

/**
 * Every blow costs feathers (Andy's KingdomCome: Combat - Continue pick a2, 2026-12-18: "about 1 feather a blow, 1.4 for
 * overheads and thrusts, on top of armour's cost"; that mod charges 5 to 7% of its bar a blow). A string blow pays as it
 * starts: {@link #BLOW} for a cut, {@link #HEAVY_BLOW} for one from above or a thrust (the W and S places), on top of what
 * armour's weight wears off a swing ({@code Exertion}). Spending pauses the row's regrowth at least
 * {@link Feathers#SPENT_REGEN_DELAY}. Run dry, the blow still goes and costs nothing more: being exhausted is its own
 * trouble (no dodges, the weapon knocked away by the next hit).
 */
public final class BlowCosts {
	/** A blow's cost (feathers' units: {@link Feathers#SCALE} a feather): one feather, and 1.4 rounded to the unit for an overhead or thrust. */
	public static final int BLOW = Feathers.SCALE, HEAVY_BLOW = Math.round(1.4F * Feathers.SCALE);

	private BlowCosts() {
	}

	/** {@code player}'s string blow from {@code steer}'s place ({@link Steer}) has just started: it pays. */
	public static void pay(ServerPlayer player, int steer) {
		Feathers.spend(player, steer == Steer.W || steer == Steer.S ? HEAVY_BLOW : BLOW);
	}
}
