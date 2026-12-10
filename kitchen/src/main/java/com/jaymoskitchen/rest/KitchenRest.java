package com.jaymoskitchen.rest;

import com.jaymoskitchen.freerun.KitchenFreerun;

/**
 * The ] wheel's gestures (sitting, the emotes, expressions), lying down on the floor ({@link LieDown}) and two players in one
 * bed ({@link SharedBeds}): Kitchen's take on Jaymo's Powers' and Jaymo's Kingdoms' for Vanilla+ (Andy's picks u1 to u4).
 * Started only without Jaymo's Powers (whose pack has its own), as Kitchen's freerunning and combat are.
 */
public final class KitchenRest {
	private KitchenRest() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		// Kitchen's own drawn bars, with no Powers to draw them
		com.jaymoskitchen.pw.core.HudBar.init();
		com.jaymoskitchen.pw.core.Meditate.init();
		com.jaymoskitchen.pw.core.Sitting.init();
		com.jaymoskitchen.pw.core.Emotes.init();
		com.jaymoskitchen.pw.core.Expressions.init();
		LieDown.init();
		SharedBeds.init();
	}
}
