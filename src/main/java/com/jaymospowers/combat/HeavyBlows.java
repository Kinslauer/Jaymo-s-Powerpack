package com.jaymospowers.combat;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.web.KitchenCompat;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-12): "Heavy attack knockback is still too far the ragdoll should only happen if you interrupt an enemy heavy
 * attack or hit them during their get up animation. otherwise it should be a stronger stagger if landed, that pushes them
 * back up to 3 blocks scaling on might." What a player's heavy (held) blow does to what it lands on
 * ({@code ComboClashCompat#landed}):
 * <ul>
 * <li><b>Floored</b> ({@link #floors}): a mob winding up a red blow of its own ({@link AttackTells#windingUpHeavy}, or a
 * Kingdoms fighter's red swing), or anyone getting up off the ground (Kitchen's {@code GetUp}). It's thrown back as its
 * ragdoll, as every heavy used to throw.</li>
 * <li><b>Otherwise staggered</b>: the stronger stagger ({@link Stagger#heavy}) and a push back on its feet,
 * {@link #PUSH_LEAST} blocks at no Might up to {@link #PUSH_MOST} at full Might ({@link #pushSpeed}).</li>
 * </ul>
 * Kitchen's big-hit floor (its {@code HeavyHits}) leaves a heavy blow to this ({@link KitchenCompat#heavyBlow}). Kitchen's
 * copy is {@code com.jaymoskitchen.pw.combat.HeavyBlows}: keep the two the same.
 */
public final class HeavyBlows {
	/** How far (blocks) a heavy that doesn't floor its foe pushes it back: at no Might, and at full Might. */
	public static final double PUSH_LEAST = 1.0, PUSH_MOST = 3.0;
	/**
	 * A body sliding on the ground keeps this share of its speed each tick (a plain block's friction, 0.6, times 0.91), so
	 * a push of speed v slides v / (1 - GROUND_KEEP) blocks all told.
	 */
	static final double GROUND_KEEP = 0.546;
	/** In the air a body keeps this share of its speed along each tick; its speed up loses {@link #GRAVITY} and keeps {@link #AIR_DRAG_UP}. */
	static final double AIR_KEEP = 0.91, GRAVITY = 0.08, AIR_DRAG_UP = 0.98;
	/** A flight is worked out for this many ticks at most. */
	static final int FLIGHT_MOST = 100;
	/** Without Kingdoms, each point of brawn (Strength's level, size) stands for this much Might (as Grip has Strength II for its 50). */
	static final int MIGHT_PER_BRAWN = 25;
	/** Kingdoms' Might runs to this. */
	static final int MIGHT_MOST = 100;

	private HeavyBlows() {
	}

	/**
	 * Whether a player's heavy blow landing now on {@code target} floors it as a ragdoll: it interrupts a heavy blow of its
	 * own being wound up, or catches it getting up. Asked before the blow lands, which spoils the wind-up.
	 */
	public static boolean floors(LivingEntity target) {
		if (KitchenCompat.isRising(target)) {
			return true;
		}
		return target instanceof Mob mob && (AttackTells.windingUpHeavy(mob)
			|| Boolean.TRUE.equals(KingdomsCompat.call("MobCombat", "redWindingUp", new Class<?>[] {Mob.class}, false, mob)));
	}

	/** The speed (blocks a tick along the ground) a heavy of {@code player}'s pushes its foe back at: {@link #PUSH_LEAST} to {@link #PUSH_MOST} blocks by Might. */
	public static double pushSpeed(Player player) {
		return pushSpeed(player, 0.0);
	}

	/**
	 * {@link #pushSpeed(Player)}, for a foe also lifted {@code lift} (blocks a tick up: a move set's, a held dragon fist's;
	 * Andy: "it should still do that"). In the air it keeps more of its speed ({@link #AIR_KEEP}), so the push along is cut
	 * to land it as far as it would have slid.
	 */
	public static double pushSpeed(Player player, double lift) {
		double share = Mth.clamp(might(player) / (double) MIGHT_MOST, 0.0, 1.0);
		return Mth.lerp(share, PUSH_LEAST, PUSH_MOST) / reach(lift);
	}

	/** How far (blocks) a body pushed at a speed of 1 along, and {@code lift} up, goes before it stops: its flight, then its slide. */
	static double reach(double lift) {
		double far = 0.0, along = 1.0, up = lift, height = 0.0;
		for (int tick = 0; lift > 0.0 && tick < FLIGHT_MOST; tick++) {
			height += up;
			far += along;
			along *= AIR_KEEP;
			up = (up - GRAVITY) * AIR_DRAG_UP;
			if (height <= 0.0) {
				break;
			}
		}
		return far + along / (1.0 - GROUND_KEEP);
	}

	/** {@code player}'s Might (0 to 100): Kingdoms' own, or without Kingdoms their brawn's ({@link #MIGHT_PER_BRAWN}). */
	public static int might(Player player) {
		int might = KingdomsCompat.might(player);
		return might >= 0 ? might : Math.min(MIGHT_MOST, KitchenCompat.brawn(player) * MIGHT_PER_BRAWN);
	}
}
