package com.jaymoskitchen.ragdoll.balance;

/**
 * The size and weight of a body built like a person. Everything that balances it follows from these.
 *
 * @param height standing height, blocks
 * @param width  the side of its box, blocks: how near a wall its middle comes
 * @param mass   kilograms; only how heavy its arms' loads are beside it matters, as everything falls alike
 * @param pixel  how big one pixel of its model is drawn, blocks. A player's is 0.9375 / 16 and most mobs' 1 / 16. Its
 *               legs are 12 pixels long, so this decides how far it can step
 */
public record Build(double height, double width, double mass, double pixel) {
	public static final Build PLAYER = new Build(1.8, 0.6, 70.0, 0.9375 / 16.0);

	/** As heavy as a person of that size would be, and its model drawn as a player's is for its height. */
	public static Build of(double height, double width) {
		double h = Math.max(0.3, height), w = Math.max(0.1, width);
		return new Build(h, w, Math.max(1.0, 70.0 * w * w * h / (0.6 * 0.6 * 1.8)), h * 0.9375 / 16.0 / 1.8);
	}

	/** The same body with its model's pixel given. */
	public Build pixel(double blocks) {
		return new Build(height, width, mass, blocks);
	}

	/** Hip to sole, blocks. */
	double leg() {
		return 12.0 * pixel;
	}

	/** How high the middle of its weight rides, blocks. */
	double middle() {
		return 0.56 * 30.72 * pixel;
	}

	/** Against a player's: how long its steps and how slow its falls are. */
	double size() {
		return pixel / (0.9375 / 16.0);
	}
}
