package com.jaymoskitchen.fishing;

import com.jaymoskitchen.freerun.KitchenFreerun;

/**
 * Jaymo's Powers' fishing, carried into Kitchen for players without Powers (Andy's Vanilla+ fishing picks, 2026-12-10):
 * the fight (fish that swim to the hook, the strike, drag, runs and leaps, the rod's bend and the line's tension), baiting
 * by hand, all the tackle and the tackle bench, the angler's blocks, the fish themselves and their seasons, schools, runs
 * and spawning, ice and lava fishing, flotsam (on tides read from the moon, {@link com.jaymoskitchen.pw.core.Solar}),
 * crates and torn notes, and a vanilla fisherman who buys your catch by weight for emeralds. Left in Powers and Kingdoms:
 * legendary fish, the Fisher's Journal and personal bests, catch and release's record, culture coin, contests and MCA
 * talk. The code lives in {@code com.jaymoskitchen.pw.fishing}, laid out as Powers' own. With Powers installed all of it
 * stays off and Powers' own runs ({@link KitchenFreerun#enabled}; the mixins too).
 */
public final class KitchenFishing {
	/** Classes whose static attachment types must exist before the first world loads (so saved ones are read back). */
	private static final String[] HOLDERS = {"fishing.FishingReal", "fishing.LureDepth", "fishing.SalmonRun", "fishing.life.FedSpots"};

	private KitchenFishing() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		com.jaymoskitchen.pw.fishing.FishingReal.init();
		com.jaymoskitchen.pw.fishing.FishRun.init();
		// live fish held by the tail (the one thing Kitchen's players carry)
		com.jaymoskitchen.pw.core.Carry.init();
		// (Andy, 2026-12-13) small wild animals hung by the tail too; with either hung, a click shakes it, a hold kills it
		com.jaymoskitchen.pw.core.TailHold.init();
		for (String holder : HOLDERS) {
			try {
				Class.forName("com.jaymoskitchen.pw." + holder, true, KitchenFishing.class.getClassLoader());
			} catch (ClassNotFoundException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
