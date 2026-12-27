package com.jaymospowers.power.zfighter.pangaea;

/**
 * How far up a piece's own heights were moved while its plants and stones are laid. A world's features say where they go in
 * that world's heights ("between 0 and 128"), and the Nether's ground lies higher here than it did there; so while its features
 * run, the heights they name are read as moved ({@code mixin/PangaeaAnchorMixin}). One per thread, 0 the rest of the time.
 */
public final class PangaeaHeights {
	private static final ThreadLocal<int[]> MOVED = ThreadLocal.withInitial(() -> new int[2]);

	private PangaeaHeights() {
	}

	public static int moved() {
		return MOVED.get()[0];
	}

	/** Whether this thread is laying what grows and lies on the joined land. */
	public static boolean dressing() {
		return MOVED.get()[1] > 0;
	}

	static void during(int up, Runnable work) {
		int[] moved = MOVED.get();
		int was = moved[0];
		moved[0] = up;
		moved[1]++;
		try {
			work.run();
		} finally {
			moved[0] = was;
			moved[1]--;
		}
	}
}
