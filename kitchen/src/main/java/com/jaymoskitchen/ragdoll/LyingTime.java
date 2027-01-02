package com.jaymoskitchen.ragdoll;

import java.util.HashMap;
import java.util.Map;

/**
 * How long a mob knocked limp lies on once its body has come to rest, before it gets up ({@link MobRagdolls}). That's part of the
 * fight, so it goes by what kind of body it is and by chance, not by how soon the last of its limbs stops stirring: a change to
 * the physics doesn't change how long anything is down.
 */
public final class LyingTime {
	/** A body whose middle goes slower than this (blocks a tick) has come to rest. */
	public static final double REST = 0.05;
	/** However its class has it, it lies at rest for this long (ticks): one at the top of its flight hasn't come to rest. */
	public static final int LEAST = 10;

	/** While any point of it goes faster than this (blocks a tick) it doesn't get up: a limb would be seen to stop short. */
	public static final double STIRS = 0.1;

	/** The shares of falls that {@link #wait} is given for. */
	private static final float[] SHARES = {0.0F, 0.1F, 0.3F, 0.5F, 0.7F, 0.9F, 0.97F, 1.0F};

	/** Ticks at rest, for each of {@link #SHARES}: as measured over thousands of falls on flat ground, snow and stairs. */
	private static final int[]
		HORSES = {10, 48, 119, 119, 119, 119, 119, 119},
		TURTLE = {17, 102, 127, 127, 127, 127, 127, 127},
		AXOLOTL = {1, 15, 24, 53, 83, 126, 130, 132},
		CAMELS = {0, 13, 15, 18, 27, 106, 116, 124},
		SLOW_BEASTS = {5, 16, 29, 39, 46, 58, 82, 132},
		QUICK_BEASTS = {10, 12, 13, 15, 17, 22, 40, 126},
		FOX = {11, 13, 17, 22, 36, 117, 124, 129},
		SMALL_BEASTS = {11, 13, 17, 22, 28, 42, 76, 132},
		BEASTS = {5, 21, 37, 47, 55, 78, 126, 134},
		LIGHT_PEOPLE = {0, 14, 18, 21, 27, 48, 103, 132},
		PEOPLE = {0, 16, 21, 30, 43, 96, 121, 131},
		HEAVY_PEOPLE = {1, 16, 25, 38, 62, 117, 127, 130},
		BOXES = {10, 11, 13, 18, 21, 25, 27, 131};

	/** The class of each measured body ({@link RagdollRig#measure}), a baby by its own; any other goes by its shape. */
	private static final Map<String, int[]> CLASSES = new HashMap<>();

	static {
		put(HORSES, "horse", "donkey", "mule", "skeleton_horse", "zombie_horse");
		put(TURTLE, "turtle");
		put(AXOLOTL, "axolotl");
		put(CAMELS, "camel", "camel_husk", "llama", "trader_llama");
		put(SLOW_BEASTS, "pig", "sheep", "sheep#baby", "wolf", "wolf#baby", "cow#baby", "mooshroom#baby", "camel#baby", "hoglin#baby",
			"zoglin#baby", "ravager");
		put(QUICK_BEASTS, "cow", "mooshroom", "hoglin", "zoglin", "goat", "goat#baby", "armadillo", "cat", "ocelot", "panda", "polar_bear",
			"llama#baby", "trader_llama#baby", "horse#baby", "donkey#baby", "mule#baby", "skeleton_horse#baby", "zombie_horse#baby",
			"zombie_villager#baby");
		put(FOX, "fox");
		put(SMALL_BEASTS, "frog", "panda#baby", "polar_bear#baby");
		put(LIGHT_PEOPLE, "evoker", "illusioner", "vindicator", "pillager", "creeper", "zombie_villager", "villager#baby", "zombie#baby",
			"husk#baby", "drowned#baby", "piglin#baby", "zombified_piglin#baby");
		put(PEOPLE, "zombie", "husk", "drowned", "enderman", "mannequin", "villager", "wandering_trader", "witch", "bogged", "skeleton",
			"stray", "copper_golem", "warden");
		put(HEAVY_PEOPLE, "piglin", "piglin_brute", "zombified_piglin", "parched", "wither_skeleton", "iron_golem");
	}

	private LyingTime() {
	}

	private static void put(int[] times, String... ids) {
		for (String id : ids) {
			CLASSES.put("minecraft:" + id, times);
		}
	}

	/** How long (ticks) a body of {@code rig} lies on at rest, for a {@code chance} from 0 to 1. */
	public static int wait(RagdollRig rig, float chance) {
		int[] times = rig.measure == null ? null : CLASSES.get(rig.measure);
		if (times == null) {
			times = switch (rig.shape) {
				case HUMANOID -> LIGHT_PEOPLE;
				case QUADRUPED -> BEASTS;
				case BOX, CHAIN -> BOXES;
			};
		}
		int i = 0;
		while (i < SHARES.length - 2 && chance > SHARES[i + 1]) {
			i++;
		}
		float part = Math.max(0.0F, Math.min(1.0F, (chance - SHARES[i]) / (SHARES[i + 1] - SHARES[i])));
		return Math.max(LEAST, Math.round(times[i] + (times[i + 1] - times[i]) * part));
	}
}
