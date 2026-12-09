package com.jaymospowers.power.nanite.form;

/**
 * What whoever runs a world (an op, with /nanoworld) has set for everyone in it: powers switched off (nobody there can
 * use them, whatever their own switches say), whether powers cost energy (see EnergyRules; on unless switched off), and
 * whether new players get a handful of nanites the first time they join. The world keeps it (attachments on the
 * overworld); each player's game is told on joining and on every change.
 */
public final class WorldPowers {
	private WorldPowers() {
	}

	/** The power bits switched off here (on the server: this world's; in a player's game: the world they're playing in). */
	public static volatile int off = 0;
	/** Costs switched off for everyone here: every power free, as in creative (/nanoworld costs off). */
	public static volatile boolean freePlay = false;
	/** No free nanites on a first join here: they have to be crafted (/nanoworld starter off). */
	public static volatile boolean noStarter = false;
	/** With Skin Deep installed too: all of its powers open to everyone, nanites or not (/nanoworld skindeep open; see compat.SkinDeep). */
	public static volatile boolean skinDeepOpen = false;

	/** Flag bits for the world's settings, as kept and sent. */
	public static final int FREE_PLAY = 1;
	public static final int NO_STARTER = 2;
	public static final int SKIN_DEEP_OPEN = 4;

	/** Does this world let anyone use this power (and powers at all)? */
	public static boolean allows(final int bit) {
		return (off & NanoFeatures.MASTER) == 0 && (off & bit) == 0;
	}

	public static int flags() {
		return (freePlay ? FREE_PLAY : 0) | (noStarter ? NO_STARTER : 0) | (skinDeepOpen ? SKIN_DEEP_OPEN : 0);
	}

	public static void setFlags(final int flags) {
		freePlay = (flags & FREE_PLAY) != 0;
		noStarter = (flags & NO_STARTER) != 0;
		skinDeepOpen = (flags & SKIN_DEEP_OPEN) != 0;
	}
}
