package com.jaymoskitchen.pw.fishing;

/**
 * Kitchen's stand-in for Powers' legendary fish (Andy's Vanilla+ pick c8: legends, the Fisher's Journal, personal bests and
 * catch and release's records stay in Powers). No legend ever rises in Kitchen's waters; {@link WildFish} keeps its
 * legend fields only so the fish are the same class as Powers'.
 */
public final class FishLegends {
	/** How keen a legend is on bait, against an ordinary fish of its kind (unused here: there are none). */
	static final float WARY = 0.15F;
	/** With nobody this near a legend goes back down (unused here). */
	public static final double STAY_RANGE = 96.0;

	private FishLegends() {
	}
}
