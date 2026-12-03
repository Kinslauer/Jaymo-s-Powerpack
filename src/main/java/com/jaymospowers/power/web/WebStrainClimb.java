package com.jaymospowers.power.web;

import net.minecraft.world.entity.player.Player;

/**
 * How each symbiote strain climbs by its tendrils (Andy's picks: "keeping the large tendril amount for venom, less for
 * anti and most for carnage"). Wall Crawl's free climb holds on while enough of the rays out from your middle find
 * something within the strain's reach ({@link #reach}); the more tendrils it walks on ({@link #walkers}), the steadier
 * it holds: the red one hangs under an overhang on a single hold ({@link #holds}), climbs a fifth faster and is last to
 * let go when tired ({@link #slipEvery}); the white one climbs a little slower.
 */
public final class WebStrainClimb {
	/** How far the tendrils look for holds (blocks, at a normal size): white, black, red. */
	private static final double[] REACH = {3.5, 4.5, 5.5};
	/** How fast it climbs, against the black one's. */
	private static final double[] PACE = {0.85, 1.0, 1.2};
	/** How many tendrils it walks and climbs on. */
	private static final int[] WALKERS = {4, 4, 6};
	/** Too tired to hold on: one walking tendril lets go every this many ticks. */
	private static final int[] SLIP_EVERY = {15, 15, 20};
	/** Holds it needs in reach to stay on a wall, and under a ceiling or an overhang. */
	public static final int WALL_HOLDS = 2, RED_OVERHANG_HOLDS = 1;

	private WebStrainClimb() {
	}

	private static int index(Player player) {
		return switch (WebSymbioteStrains.of(player)) {
			case WHITE -> 0;
			case RED -> 2;
			default -> 1;
		};
	}

	/** How far its tendrils look for holds (blocks), at the player's size. */
	public static double reach(Player player) {
		return REACH[index(player)] * player.getScale();
	}

	/** Its climbing pace against the black one's. */
	public static double pace(Player player) {
		return PACE[index(player)];
	}

	/** How many tendrils it walks and climbs on. */
	public static int walkers(Player player) {
		return WALKERS[index(player)];
	}

	/** Too tired to hold on, a tendril lets go every this many ticks. */
	public static int slipEvery(Player player) {
		return SLIP_EVERY[index(player)];
	}

	/** Holds it needs in reach to stay on: under a ceiling or an overhang, or on a wall. */
	public static int holds(Player player, boolean overhang) {
		return overhang && WebSymbioteStrains.of(player) == WebSymbioteStrain.RED ? RED_OVERHANG_HOLDS : WALL_HOLDS;
	}
}
