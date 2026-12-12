package com.jaymospowers.core;

import com.jaymospowers.power.web.KitchenCompat;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * The grapple's strength and the takedown's stun. The grab itself (sneak + use, its wind-up, the hold, the jab, punch, slam
 * and throw) is {@link com.jaymospowers.combat.Seize}'s; its slam leaves a mob lying stunned here ({@link #stun}).
 * <p>
 * Brawn is Kitchen's hauling count ({@code KitchenCompat#brawn}: Might, Packhorse, Strength, size, a Z Fighter's): a man-
 * sized mob wants {@link #BASE_BRAWN}, a bulkier one one more for each time its bulk is a man's ({@link #need}). Someone a
 * power grants it ({@link #granted}: Kingdoms' Brute, from the start) counts as having {@link #GRANTED_BRAWN}.
 */
public final class Wrestle {
	/** How long a mob brought down lies stunned (ticks). */
	public static final int STUN_TICKS = 70;
	/** Brawn a man-sized mob wants; each further man's bulk wants one more. */
	public static final int BASE_BRAWN = 1;
	/** Brawn a granted wrestler counts as. */
	public static final int GRANTED_BRAWN = 8;
	/** Who counts as strong enough from the start (Jaymo's Kingdoms sets this: a Brute). */
	public static Predicate<Player> granted = player -> false;

	/** Each mob brought down: the game time its stun ends. */
	private static final Map<Mob, Long> STUNNED = new WeakHashMap<>();

	private Wrestle() {
	}

	public static void init() {
		// the grab moved to combat.Seize; nothing to listen for here
	}

	/** Leaves {@code mob} lying stunned for {@code ticks} (its AI stands still: {@code WrestleMobMixin}). */
	public static void stun(Mob mob, int ticks) {
		mob.getNavigation().stop();
		mob.setTarget(null);
		STUNNED.put(mob, mob.level().getGameTime() + ticks);
	}

	/** Whether {@code mob} is stunned from a takedown just now (its AI stands still: {@code WrestleMobMixin}). */
	public static boolean stunned(Mob mob) {
		Long until = STUNNED.get(mob);
		if (until == null) {
			return false;
		}
		if (mob.level().getGameTime() >= until || !mob.isAlive()) {
			STUNNED.remove(mob);
			return false;
		}
		return true;
	}

	/** How much brawn {@code player} has to wrestle with. */
	public static int brawn(Player player) {
		return granted.test(player) ? GRANTED_BRAWN : KitchenCompat.brawn(player);
	}

	/**
	 * How much over a man's bulk still counts as a man's (a share): a zombie, a villager or a pillager stands 1.95 to a
	 * man's 1.8, so without this every grab of one by someone with no brawn ended in "too strong" (Andy, 2026-12-12: "it
	 * seems reason's grabs dont work", as Vanilla+ was before Kitchen's own copy took this slack).
	 */
	static final double MAN_SLACK = 0.25;

	/**
	 * The brawn a takedown of {@code mob} wants: {@link #BASE_BRAWN}, and one more for each time its bulk is a man's
	 * (anything up to {@link #MAN_SLACK} over a man's counts as a man's).
	 */
	public static int need(Mob mob) {
		double ratio = BlastGore.bulk(mob) / BlastGore.MAN_BULK;
		return BASE_BRAWN + Math.max(0, (int) Math.ceil(ratio - MAN_SLACK) - 1);
	}
}
