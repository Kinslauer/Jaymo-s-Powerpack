package com.jaymospowers.power.nanite.form;

/**
 * What whoever runs a world (an op, with /nanoworld) has set for everyone in it: powers switched off (nobody there can
 * use them, whatever their own switches say) and whether powers cost energy (see EnergyRules; on unless switched off).
 * The world keeps it (attachments on the
 * overworld); each player's game is told on joining and on every change.
 */
public final class WorldPowers {
	private WorldPowers() {
	}

	/** The power bits switched off here (on the server: this world's; in a player's game: the world they're playing in). */
	public static volatile long off = 0L;
	/** Costs switched off for everyone here: every power free, as in creative (/nanoworld costs off). */
	public static volatile boolean freePlay = false;

	/** Flag bits for the world's settings, as kept and sent. */
	public static final int FREE_PLAY = 1;

	/** Does this world let anyone use this power (and powers at all)? */
	public static boolean allows(final long bit) {
		return (off & NanoFeatures.MASTER) == 0 && (off & bit) == 0;
	}

	public static int flags() {
		return freePlay ? FREE_PLAY : 0;
	}

	public static void setFlags(final int flags) {
		freePlay = (flags & FREE_PLAY) != 0;
	}
}
