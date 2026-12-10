package com.jaymoskitchen;

/**
 * Mth.clamp's old behaviour, which 26.4 removed: a value below min gives min, else at most max. Unlike Java's
 * Math.clamp it never throws when min is above max (min wins), which some of our callers rely on.
 */
public final class KMth {
	private KMth() {}

	public static int clamp(int value, int min, int max) { return value < min ? min : Math.min(value, max); }

	public static long clamp(long value, long min, long max) { return value < min ? min : Math.min(value, max); }

	public static float clamp(float value, float min, float max) { return value < min ? min : Math.min(value, max); }

	public static double clamp(double value, double min, double max) { return value < min ? min : Math.min(value, max); }
}
