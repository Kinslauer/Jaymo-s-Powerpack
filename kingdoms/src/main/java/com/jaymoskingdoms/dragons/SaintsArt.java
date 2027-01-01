package com.jaymoskingdoms.dragons;

import com.geckolib.animation.RawAnimation;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The lesser dragons drawn with Saint's Dragons' own art: Leon Saint's models, animations and textures, used with his
 * permission on condition of credit (credits in {@code textures/entity/saints/CREDITS.txt}, the pack page and the mod's
 * metadata; files copied unchanged by {@code kingdoms/tools/import_saints_art.py}). Each species names the bones our code
 * moves on top of the animations, its hides and glowing sheets by {@link DragonLook#hide}, and how long Saint's animation
 * for each of our moves runs, so the renderer can play it at the pace our move takes.
 */
public final class SaintsArt {
	/** The slowest and quickest a move's animation is played to fit our move's length. */
	static final float SLOWEST = 0.75F, QUICKEST = 2.5F;

	private SaintsArt() {
	}

	/**
	 * One species. {@code neck}: its neck's controller bones, root to head; {@code hides} and {@code glows}: the texture
	 * (in {@code textures/entity/saints/<id>/}) for each of the four {@link DragonLook} hides, a glow null for none;
	 * {@code moveSeconds}: Saint's animation length for each of our moves, by move number (0 for none); {@code moveSounds}:
	 * Saint's sound for each move as it starts, null where the move's animation keys its own ({@link SaintsSounds});
	 * {@code tints}: a shade (RGB) laid over each hide as it's drawn, null for none; {@code young}: Saint's own hatchling,
	 * null where a small grown one is drawn.
	 */
	public record Species(String id, String[] neck, String head, String jaw, String[] saddleBones, String[] chestBones,
		boolean saddleSheet, String[] hides, String[] glows, float[] moveSeconds, String[] moveSounds, int @Nullable [] tints, @Nullable Young young) {

		Species(String id, String[] neck, String head, String jaw, String[] saddleBones, String[] chestBones, boolean saddleSheet,
			String[] hides, String[] glows, float[] moveSeconds, String[] moveSounds) {
			this(id, neck, head, jaw, saddleBones, chestBones, saddleSheet, hides, glows, moveSeconds, moveSounds, null, null);
		}

		/** The shade over this hide, as an opaque colour (white leaves it as Saint painted it). */
		public int tint(int look) {
			return 0xFF000000 | (this.tints == null ? 0xFFFFFF : this.tints[Math.floorMod(look, this.tints.length)]);
		}

		public String hide(int look) {
			return this.hides[Math.floorMod(look, this.hides.length)];
		}

		/** Saint's sound for {@code move} as it starts, or null. */
		public String moveSound(int move) {
			return move > 0 && move < this.moveSounds.length ? this.moveSounds[move] : null;
		}

		public String glow(int look) {
			return this.glows[Math.floorMod(look, this.glows.length)];
		}

		/** How fast to play the animation of {@code move}, which lasts {@code ticks} here. */
		public float pace(int move, int ticks) {
			if (move <= 0 || move >= this.moveSeconds.length || ticks <= 0 || this.moveSeconds[move] <= 0.0F) {
				return 1.0F;
			}
			return Mth.clamp(this.moveSeconds[move] * 20.0F / ticks, SLOWEST, QUICKEST);
		}
	}

	/** Saint's hatchling of a species: its model and animations' file, and its texture for each of the four hides. */
	public record Young(String id, String[] hides) {
		public String hide(int look) {
			return this.hides[Math.floorMod(look, this.hides.length)];
		}
	}

	public static final Species STEGONAUT = new Species("stegonaut", new String[] {"neck1Controller", "neck2Controller"}, "headController",
		"lowerjawController", new String[0], new String[] {"chestsLayer", "chestsLayer2"}, true,
		new String[] {"stegonaut", "stegonaut_female", "stegonaut", "stegonaut_female"}, new String[] {null},
		// none, chin slam, ground slam, chew (the spit), roar (the flex), bite, graze (eat)
		new float[] {0.0F, 0.83F, 0.88F, 1.25F, 5.0F, 1.04F, 1.04F},
		new String[] {null, "stegonaut_chin_slam", null, "stegonaut_ground_eating_shoot", "stegonaut_flex", "stegonaut_bite", "stegonaut_eat"});

	public static final Species ATROXIIA = new Species("atroxiia", new String[] {"neck1Controller", "neck2Controller"}, "headController",
		"lowerJawController", new String[] {"saddle", "saddle2"}, new String[] {"chests"}, true,
		new String[] {"atroxiia", "atroxiia_female", "atroxiia", "atroxiia_female"}, new String[] {"atroxiia_emissive"},
		// none, slam, swipe, precise strike, Gungnir, devastating sweep, Helheim quake, bite, lash
		new float[] {0.0F, 1.25F, 0.96F, 4.67F, 2.0F, 1.33F, 1.71F, 1.12F, 1.25F},
		new String[] {null, "atroxiia_slam", "atroxiia_swipe", "atroxiia_precise_strike", "atroxiia_gungnir_stab", "atroxiia_devastating_sweep",
			"atroxiia_helheim_quake1", "atroxiia_underwater_bite", "atroxiia_slam"});

	public static final Species VARASUCHUS = new Species("varasuchus",
		new String[] {"neck1Controller", "neck2Controller", "neck3Controller"}, "headController", "jawController", new String[0], new String[0],
		false, new String[] {"varasuchus", "varasuchus_female", "varasuchus", "varasuchus_void_kissed"},
		new String[] {"varasuchus_emissive", "varasuchus_emissive", "varasuchus_emissive", "varasuchus_void_kissed_emissive"},
		// none, claw, horn, dash, barrage, shift, guard, parry, rage, bite, sweep
		new float[] {0.0F, 0.54F, 0.83F, 1.33F, 4.62F, 1.33F, 0.84F, 0.83F, 3.42F, 0.83F, 2.33F},
		new String[] {null, null, null, "varasuchus_phase2_dash", "varasuchus_slash_barrage", "varasuchus_phase2_dash", "varasuchus_guarding",
			"varasuchus_parry", "varasuchus_roar", null, null});

	public static final Species IGNIVORUS = new Species("ignivorus",
		new String[] {"neck1Controller", "neck2Controller", "neck3Controller", "neck4Controller"}, "headController", "lowerJawController",
		new String[0], new String[0], false, new String[] {"ignivorus", "ignivorus_female", "ignivorus", "crimson_ignivorus"},
		new String[] {"ignivorus_emissive", "ignivorus_emissive", "ignivorus_emissive", "crimson_ignivorus_emissive"},
		// none, fireball volley (charged, then loosed), stamp, bite, wing sweep
		new float[] {0.0F, 3.27F, 1.67F, 1.42F, 1.67F},
		new String[] {null, null, "ignivorus_stomp", "ignivorus_bite", "ignivorus_wing_swipe"}, null,
		new Young("baby_ignivorus", new String[] {"baby_ignivorus", "baby_ignivorus_female"}));

	public static final Species RAEVYX = new Species("raevyx", new String[] {"neck1Controller", "neck2Controller", "neck3Controller"},
		"headController", "lowerjawController", new String[0], new String[0], false,
		new String[] {"raevyx", "raevyx_female", "raevyx", "raevyx_night_gold"},
		new String[] {"raevyx_emissive", "raevyx_emissive", "raevyx_emissive", "raevyx_night_gold_emissive"},
		// none, horn gore, ground rend, roar, storm call (on the ground, aloft), lightning bite
		new float[] {0.0F, 0.625F, 3.83F, 2.0F, 6.25F, 5.42F, 0.7F},
		new String[] {null, "raevyx_horngore", "raevyx_ground_rend", "raevyx_roar", "raevyx_summon_storm", null, "raevyx_bite"});

	/** Zephyrus: Saint's Sylvestria. Saint painted two hides for it, so the other two are those in a russet and a teal shade. */
	public static final Species SYLVESTRIA = new Species("sylvestria", new String[] {"neck1Controller"}, "headController", "jawController",
		new String[0], new String[0], true, new String[] {"sylvestria", "sylvestria_female"}, new String[] {null},
		new float[0], new String[0], new int[] {0xFFFFFF, 0xFFFFFF, 0xFFD69A, 0xA8D8F0},
		new Young("baby_sylvestria", new String[] {"baby_sylvestria", "baby_sylvestria_female"}));

	/** Saint's animation {@code name} of {@code species}, as its file keys it. */
	public static String name(Species species, String name) {
		return "animation." + species.id() + "." + name;
	}

	public static RawAnimation loop(Species species, String name) {
		return RawAnimation.begin().thenLoop(name(species, name));
	}

	public static RawAnimation play(Species species, String name) {
		return RawAnimation.begin().thenPlay(name(species, name));
	}

	public static RawAnimation playAndHold(Species species, String name) {
		return RawAnimation.begin().thenPlayAndHold(name(species, name));
	}

	/** {@code first} once, then {@code then} looping (settling down and sitting, a grumble then the idle). */
	public static RawAnimation playThenLoop(Species species, String first, String then) {
		return RawAnimation.begin().thenPlay(name(species, first)).thenLoop(name(species, then));
	}
}
