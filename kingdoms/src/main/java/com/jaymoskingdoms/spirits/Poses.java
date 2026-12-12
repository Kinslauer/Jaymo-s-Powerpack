package com.jaymoskingdoms.spirits;

/**
 * (0.7.245) The poses a spirit's arms hold, as small ints stamped into {@link SpiritState#show()} so viewers can draw them
 * ({@code SpiritArms} on the client keeps a table of arm angles for each). A move names its pose; the arms hold it for a
 * moment and ease back to {@link #IDLE}. Ids are stable: the client and the moves are written against these numbers.
 */
public final class Poses {
	public static final int IDLE = 0, REACH = 1, GRAB = 2, THROW = 3, CATCH = 4, SHOVE = 5, PIN = 6, HOLD = 7, SWORD = 8,
		GREATSWORD = 9, SPEAR = 10, AXE = 11, HAMMER = 12, FLURRY = 13, PARRY = 14, SLAM = 15, JAVELIN = 16, VOLLEY = 17,
		BOMBARD = 18, WALL = 19, MARK = 20, WARD = 21, FINISH = 22;
	/** The second patch's: Ambrose's, the shared armour and ride, Thessaly's, the Quiet One's, the clash. */
	public static final int AEGIS = 23, BLESS = 24, CATCH_ME = 25, MEND = 26, ARMOUR = 27, RIDE = 28, PULL = 29, STEAL = 30,
		TRAP = 31, UNLOCK = 32, JUGGLE = 33, ECHO = 34, MIRROR = 35, STILL = 36, SILENT = 37, SENSE = 38, CLASH = 39;
	/** (0.7.258) The spirit speaking: the arm shows itself as it is, by its keeper, while it talks. */
	public static final int SPEAK = 40;
	/** (0.7.467) The strong strike: the fist whipped straight out along the aim; the barrage clash's pounding fists. */
	public static final int PUNCH = 41, BARRAGE = 42;
	/** How many poses there are (every id is below this, and below 64, which {@code show} packs it into). */
	public static final int COUNT = 43;

	/**
	 * A blow's tell (Andy, 2026-12-11: "all attacks need more exaggeration and telegraphing", and his pick "Every spirit, mine
	 * too"): a move that lands a blow ({@link #tells}) is shown at once and wound up for {@code TELL_WIND} ticks, then snaps out
	 * over {@code TELL_SNAP}, and only then is it cast, so the hurt lands as the hand does ({@code TELL_HIT} after it was shown).
	 * A blow that isn't told (the jab, the stances' and the spirits' own blows) keeps the quick wind-up and lands at once.
	 */
	public static final int TELL_WIND = 8, TELL_SNAP = 2, TELL_HIT = TELL_WIND + TELL_SNAP;

	/** Whether {@code pose} lands a blow: a strike or a swing, drawn with a wind-up, a snap and a burst where it lands. */
	public static boolean lands(int pose) {
		return switch (pose) {
			case THROW, SHOVE, SWORD, GREATSWORD, SPEAR, AXE, HAMMER, FLURRY, SLAM, JAVELIN, VOLLEY, BOMBARD, FINISH, ECHO, SILENT,
				PUNCH -> true;
			default -> false;
		};
	}

	/** Whether a move cast with {@code pose} waits for its wind-up before it lands ({@link #TELL_HIT}): every blow but the echo's switch. */
	public static boolean tells(int pose) {
		return lands(pose) && pose != ECHO;
	}

	private Poses() {
	}
}
