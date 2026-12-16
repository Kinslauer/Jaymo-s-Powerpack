package com.jaymoskingdoms.demontrials;

/**
 * What the trial spawners of each rung of the demon master's ladder call up (Andy's pick: the Nether's own and the
 * ported dead that fit, with breezes), and the names of the loot their spawners and vaults give. Each waiting room has two
 * spawners: the first for those who close in, the second for those who keep away. They get harder as the ladder climbs.
 */
final class TrialMobs {
	private TrialMobs() {
	}

	record Mob(String id, int weight) {
	}

	/** One spawner: who it calls (weighted), how many in all for one player, and how many at once. */
	record Spawner(Mob[] mobs, float total, float together) {
	}

	private static Mob m(String id, int weight) {
		return new Mob(id, weight);
	}

	private static final String WITHER_SKELETON = "minecraft:wither_skeleton", BLAZE = "minecraft:blaze", BREEZE = "minecraft:breeze",
		BRUTE = "minecraft:piglin_brute", DEMON = "jaymoskingdoms:withered_demon", REMNANT = "jaymoskingdoms:remnant",
		FORLORN = "jaymoskingdoms:forlorn", SORCERER = "jaymoskingdoms:dark_sorcerer", SOULMASS = "jaymoskingdoms:soulmass";

	/** Rung by rung: {close, far}. */
	private static final Spawner[][] LADDER = {
		// the Old Champion's Remains
		{new Spawner(new Mob[] {m(WITHER_SKELETON, 1)}, 6, 2), new Spawner(new Mob[] {m(BLAZE, 1)}, 5, 2)},
		// the Returning Knight
		{new Spawner(new Mob[] {m(REMNANT, 1)}, 6, 3), new Spawner(new Mob[] {m(BREEZE, 1)}, 5, 2)},
		// the Corrupted Champion
		{new Spawner(new Mob[] {m(DEMON, 1)}, 6, 2), new Spawner(new Mob[] {m(BLAZE, 2), m(BREEZE, 1)}, 6, 2)},
		// the Day Stalker and the Night Prowler
		{new Spawner(new Mob[] {m(REMNANT, 2), m(FORLORN, 1)}, 7, 3), new Spawner(new Mob[] {m(SORCERER, 1)}, 4, 2)},
		// the Decaying King
		{new Spawner(new Mob[] {m(BRUTE, 1)}, 5, 2), new Spawner(new Mob[] {m(BREEZE, 1), m(BLAZE, 1)}, 7, 3)},
		// the Monarch of Chaos
		{new Spawner(new Mob[] {m(FORLORN, 1)}, 7, 3), new Spawner(new Mob[] {m(SORCERER, 1), m(BREEZE, 1)}, 6, 2)},
		// the Nether Gauntlet
		{new Spawner(new Mob[] {m(DEMON, 2), m(BRUTE, 1)}, 8, 3), new Spawner(new Mob[] {m(BLAZE, 1), m(BREEZE, 1)}, 8, 3)},
		// the Fallen Icon
		{new Spawner(new Mob[] {m(FORLORN, 3), m(REMNANT, 2)}, 9, 3), new Spawner(new Mob[] {m(SORCERER, 3), m(SOULMASS, 1)}, 6, 2)},
	};

	/** Rungs on the ladder. */
	static final int RUNGS = LADDER.length;

	/** Rung {@code k}'s spawner {@code which} (0 close, 1 far). */
	static Spawner spawner(int k, int which) {
		return LADDER[Math.max(0, Math.min(RUNGS - 1, k))][which];
	}

	/** The id of one of the trials' loot tables. */
	static String loot(String name) {
		return "jaymoskingdoms:demon_trials/" + name;
	}
}
