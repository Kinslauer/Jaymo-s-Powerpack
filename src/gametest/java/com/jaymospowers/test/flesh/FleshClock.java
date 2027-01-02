package com.jaymospowers.test.flesh;

import net.minecraft.util.Util;

/**
 * Test-only: the drawing thread's clock while filming, 50 ms a frame, so poses that ease over real time run at the speed
 * they'd have in play. Every other thread (the server, which the test framework keeps in step) keeps the real time. The rig's
 * build points the mods' own System.nanoTime and currentTimeMillis in client code at this clock too.
 */
public final class FleshClock {
	private static volatile long nanos = -1, within;
	private static volatile Thread drawing;

	private FleshClock() {
	}

	/** On the drawing thread. */
	static void start() {
		nanos = Util.getNanos();
		// (not Util.timeSource(): that asks whichever source is set, so this one)
		final long ahead = nanos - System.nanoTime();
		drawing = Thread.currentThread();
		Util.setTimeSource(() -> Thread.currentThread() == drawing ? nanos + within : System.nanoTime() + ahead);
	}

	/** Whether it's filming. */
	public static boolean runs() {
		return nanos >= 0;
	}

	public static void step() {
		if (nanos >= 0) {
			nanos += 50_000_000L;
			within = 0;
		}
	}

	/** So far into the tick (0 to 1), for pictures between two ticks. Only ever forward until the next {@link #step}. */
	static void part(final double share) {
		within = (long) (50_000_000L * share);
	}
}
