package com.jaymospowers.fight;

import com.jaymospowers.stamina.Feathers;
import net.minecraft.server.level.ServerPlayer;

/**
 * F + left click with a weapon in each hand (Andy, 2026-12-31: "f + left click shouldnt grab with two weapons, as both hands are
 * occupied, it should do some kind of special attack"): the passing cut. You go right past the foe ahead with both blades crossing on
 * them, and come out behind. With nobody ahead it's a short step in with the same cut.
 *
 * <p>It's on no string and costs {@link #FEATHERS}; the stroke's own wind-up and recovery are the wait before another. It can be guarded and
 * parried like any blow: the kick (F + right click) is still what knocks a guard aside. Nothing runs between uses.
 */
public final class PairBlow {
	/** What it costs, what each blade does against its usual stroke, and how far behind the foe it comes out (blocks). */
	static final int FEATHERS = 2;
	static final float SHARE = 1.4F;
	static final double PAST = 1.6;

	private PairBlow() {
	}

	/** How long it's watched from outside (ticks, {@link com.jaymospowers.combat.MoveView}). */
	private static final int SEEN = 26;

	/** {@code player} throws it, if they can now. */
	static boolean press(ServerPlayer player) {
		if (!Wield.pair(player) || !Swing.ready(player) || Ripostes.locked(player) || Hampered.dazed(player) || Seize.grappling(player)
			|| Swing.busy(player) && !Swing.of(player).freeRecovery() || !Feathers.spend(player, FEATHERS)) {
			return false;
		}
		Guard.drop(player);
		if (!Swing.cross(player, SHARE, PAST)) {
			return false;
		}
		com.jaymospowers.combat.MoveView.show(player, SEEN);
		return true;
	}
}
