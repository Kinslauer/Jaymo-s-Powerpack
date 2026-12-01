package com.jaymospowers.core;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.tags.BlockTags;

/**
 * Trees are slower to catch fire than the game makes them (Andy, 2026-12-01: forest fires were "extremely common",
 * "maybe trees can be a bit more resilient to catching flame"). Fabric's flammable-block registry takes the place of
 * {@code FireBlock}'s own odds for every block in the two tags. The first number is how readily fire next door catches
 * on it, the second how fast it burns away once alight:
 * <ul>
 * <li>leaves {@value #LEAVES_CATCH}, {@value #LEAVES_BURN} (the game's 30, 60): a fire in the canopy creeps instead of
 * racing from crown to crown, so there's time to put it out;</li>
 * <li>the overworld's tree trunks ({@code overworld_natural_logs}) {@value #LOGS_CATCH}, {@value #LOGS_BURN} (the
 * game's 5, 5): trunks smoulder rather than passing the fire on.</li>
 * </ul>
 * Planks, stripped logs, fences and the rest of a wooden town burn as before. Nether stems aren't in that tag, so they
 * still never burn. A mod's own block entries for its leaves or logs win over these tags. Burning mobs light far fewer
 * fires too ({@link InfernoPreset}).
 */
public final class TreeFire {
	static final int LEAVES_CATCH = 10, LEAVES_BURN = 30;
	static final int LOGS_CATCH = 2, LOGS_BURN = 5;

	private TreeFire() {
	}

	public static void init() {
		FlammableBlockRegistry fuel = FlammableBlockRegistry.getDefaultInstance();
		fuel.add(BlockTags.LEAVES, LEAVES_CATCH, LEAVES_BURN);
		fuel.add(BlockTags.OVERWORLD_NATURAL_LOGS, LOGS_CATCH, LOGS_BURN);
	}
}
