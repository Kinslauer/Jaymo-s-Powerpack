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
		HORSES = {11, 32, 48, 55, 58, 62, 71, 102},
		TURTLE = {17, 102, 127, 127, 127, 127, 127, 127},
		AXOLOTL = {1, 15, 24, 53, 83, 126, 130, 132},
		CAMELS = {0, 13, 15, 18, 27, 106, 116, 124},
		SLOW_BEASTS = {5, 16, 29, 39, 46, 58, 82, 132},
		QUICK_BEASTS = {10, 12, 13, 15, 17, 22, 40, 126},
		FOX = {11, 12, 14, 15, 18, 27, 77, 97},
		SMALL_BEASTS = {11, 13, 17, 22, 28, 42, 76, 132},
		BEASTS = {5, 21, 37, 47, 55, 78, 126, 134},
		LIGHT_PEOPLE = {0, 12, 15, 17, 20, 38, 93, 128},
		PEOPLE = {5, 12, 15, 18, 23, 46, 71, 119},
		HEAVY_PEOPLE = {0, 13, 15, 18, 23, 48, 66, 116},
		LOW_BEASTS = {20, 60, 80, 92, 104, 118, 126, 131},
		BOXES = {10, 11, 13, 18, 21, 25, 27, 29};

	/** Likewise for a person's shape guessed from its size alone: it lies flat sooner than a measured one, and was up again sooner. */
	private static final int[] GUESSED_PEOPLE = {10, 12, 15, 17, 20, 25, 38, 60};

	/**
	 * A beast whose shape is guessed is narrow if it's this much taller than wide (it falls over at once and was soon up again, as a
	 * measured one is), and low if it's less tall than this (it rocked on its stiff legs for long).
	 */
	private static final float TALL = 2.0F, LOW = 0.8F;

	/** The class of each measured body ({@link RagdollRig#measure}), a baby by its own; any other goes by its shape. */
	private static final Map<String, int[]> CLASSES = new HashMap<>();

	static {
		put(HORSES, "horse", "donkey", "mule", "skeleton_horse", "zombie_horse");
		put(TURTLE, "turtle");
		put(AXOLOTL, "axolotl");
		put(CAMELS, "camel", "camel_husk");
		put(SLOW_BEASTS, "pig", "sheep", "sheep#baby", "wolf", "wolf#baby", "cow#baby", "mooshroom#baby", "camel#baby", "hoglin#baby",
			"zoglin#baby");
		put(QUICK_BEASTS, "cow", "mooshroom", "hoglin", "zoglin", "goat", "goat#baby", "armadillo", "cat", "ocelot", "panda", "polar_bear", "llama", "trader_llama", "ravager",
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

	/**
	 * How long (ticks) it has been at rest, {@code still} up to now and now {@code moving} or not. One whose shape is only guessed from its
	 * size can rock on the spot on its stiff legs for seconds: that doesn't begin its rest over again, as it does for a measured one.
	 */
	public static int still(RagdollRig rig, int still, boolean moving) {
		return moving ? rig.measure == null ? still : 0 : still + 1;
	}

	/** How long (ticks) a body of {@code rig} lies on at rest, for a {@code chance} from 0 to 1. */
	public static int wait(RagdollRig rig, float chance) {
		int[] times = rig.measure == null ? null : CLASSES.get(rig.measure);
		if (times == null) {
			times = switch (rig.shape) {
				case HUMANOID -> GUESSED_PEOPLE;
				case QUADRUPED -> rig.measure != null || rig.height > TALL * rig.width ? QUICK_BEASTS
					: rig.height < LOW * rig.width ? LOW_BEASTS : BEASTS;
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
