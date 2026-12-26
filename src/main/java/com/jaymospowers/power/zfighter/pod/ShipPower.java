package com.jaymospowers.power.zfighter.pod;

/**
 * A ship's power (Andy's pick, 2026-12-26: points moved between engines, guns and shields): six points, two to each when it
 * lifts off, and no system ever holds more than four. Each press sends a point's worth to one system, half from each of the
 * others, or all of it from the one that still has some. Counted in halves. Plain numbers, no Minecraft.
 */
final class ShipPower {
	static final int ENGINES = 0, GUNS = 1, SHIELDS = 2;
	/** Two points in halves, and the most a system holds. */
	static final int EVEN = 4, MOST = 8;
	/** How much of what it does a system still does with no power, and how much more at the most. */
	private static final double NONE = 0.55, FULL = 1.45;

	private final int[] halves = {EVEN, EVEN, EVEN};

	/** Sends a point to {@code system}. */
	void to(int system) {
		int a = (system + 1) % 3, b = (system + 2) % 3;
		for (int i = 0; i < 2 && this.halves[system] < MOST; i++) {
			int from = this.halves[a] > this.halves[b] || this.halves[a] == this.halves[b] && i == 0 ? a : b;
			if (this.halves[from] <= 0) {
				return;
			}
			this.halves[from]--;
			this.halves[system]++;
		}
	}

	void even() {
		java.util.Arrays.fill(this.halves, EVEN);
	}

	/** How well {@code system} works: 1 with its two points, less with fewer. */
	double share(int system) {
		int n = this.halves[system];
		return n < EVEN ? NONE + (1.0 - NONE) * n / EVEN : 1.0 + (FULL - 1.0) * (n - EVEN) / (MOST - EVEN);
	}

	/** All three, as the client is told: four bits each. */
	int packed() {
		return this.halves[ENGINES] | this.halves[GUNS] << 4 | this.halves[SHIELDS] << 8;
	}
}
