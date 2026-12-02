package com.jaymoskingdoms;

/**
 * Andy (2026-12-02), after feeding on Grigory: "there was also an unnatural amount of hearts increased from the interaction
 * which should have netted none, I did NOT revive him." MCA takes hearts off for a blow by how hard it was
 * ({@code VillagerEntityMCA#hurtServer}: about 3 + 2 x the damage), and a death let come to someone downed (Powers' Downed
 * finish) or an instant kill is a blow of {@code Float.MAX_VALUE}: MCA asked for some two billion hearts off, the int wrapped
 * round, and the person ended up two billion hearts fonder of the one who struck them. Every change to MCA's hearts
 * ({@code McaWarmthMixin}, at the head of {@code Memories.modHearts}) goes through {@link #sane} first.
 */
public final class HeartsGuard {
	/** The most one change may move them, either way: MCA's own biggest (a divorce, -200). */
	public static final int MOST = 200;
	/** Hearts are kept within this, either way, whatever is added up. */
	public static final int BOUND = 1_000_000;

	private HeartsGuard() {
	}

	/** {@code by}, held to {@link #MOST} either way, and to what keeps {@code current + by} within {@link #BOUND}. */
	public static int sane(int current, int by) {
		long step = Math.max(-MOST, Math.min(MOST, by));
		long after = Math.max(-BOUND, Math.min(BOUND, (long)current + step));
		return (int)(after - current);
	}
}
