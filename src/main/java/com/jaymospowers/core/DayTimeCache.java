package com.jaymospowers.core;

/**
 * Unloaded Activity's day time, kept per server level for the rest of the tick or until a server clock moves
 * (mixin/freeze UnloadedActivityDayTimeMixin). Its {@code GameUtils.getDayTime} looks the level's clock up through the registries for
 * every ticking chunk, every tick (about 2% of the Deck's tick in the 2026-12 spark profile), yet the answer only changes
 * when a clock does. Clocks move in the server's clock tick, before any level ticks, and through the clock manager's
 * setters (/time, sleeping, our own day skips), which all go through its {@code modifyClock}; both bump {@link #moved}
 * (ClockMovedMixin), and a level's kept time counts only for the count and the server tick it was read at.
 */
public final class DayTimeCache {
	/**
	 * How many times a server clock has moved; a kept day time is good while this hasn't changed. Volatile in case a mod
	 * sets a clock off the server thread; the kept times themselves are only read and written on it.
	 */
	private static volatile long moved;

	private DayTimeCache() {
	}

	/** A server clock moved (ticked, or was set, added to, paused or re-rated). */
	public static void clocksMoved() {
		moved++;
	}

	/** The current count of clock moves. */
	public static long moved() {
		return moved;
	}

	/** 1 when a level's day time may be kept, -1 when not, 0 before the first ask ({@link #usable}). */
	private static int usable;

	/**
	 * Whether a level's day time may be kept at all. Not when CustomChunks lets some mods see a band of the stacked
	 * Overworld as its own dimension (its {@code band_identity_mods}, or its dimension-check logging): then the level's
	 * dimension type, and so which clock Unloaded Activity reads, can depend on the band being ticked (the Beneath's
	 * clock is the End's), and one time kept for the whole level would be wrong for some of them. CustomChunks settles
	 * that once, when the mod starts, so it is read once here, on the first ask (always after every mod has started).
	 */
	public static boolean usable() {
		int known = usable;
		if (known == 0) {
			known = 1;
			try {
				if (Class.forName("codx.customchunks.BandIdentity").getField("active").getBoolean(null)) {
					known = -1;
				}
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				// no CustomChunks (or not this one): no band sees its own dimension, so keeping is safe
			}
			usable = known;
		}
		return known > 0;
	}

	/**
	 * A server level's kept day time (ServerLevelDayTimeMixin). It is also keyed to the server tick it was read in, so
	 * that even if the clock hooks didn't apply, a kept time is never more than a tick old.
	 */
	public interface Kept {
		/** The clock-move count the kept day time was read at, or -1 when none is kept. */
		long jaymospowers$dayTimeMoved();

		/** The server tick the kept day time was read in. */
		int jaymospowers$dayTimeTick();

		/** The kept day time. */
		long jaymospowers$dayTime();

		/** Keeps this day time, read at that clock-move count in that server tick. */
		void jaymospowers$keepDayTime(long moved, int tick, long dayTime);
	}
}
