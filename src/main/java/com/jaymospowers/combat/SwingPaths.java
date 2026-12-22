package com.jaymospowers.combat;

import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The path a swing takes, read from its animation's name (Andy, 2026-12-22, of KenshiCraft: "i like how the npcs clearly
 * indicate their attack directions, but i dont want the rigid attack directions"; his picks r1 and t1). A blow comes from
 * whatever angle its swing really takes, not from one of a set few, and its line, its side and every cue for it are read off
 * that path, so what a fighter's body does and what the cue says never disagree:
 * <ul>
 * <li>a thrust, stab, lunge or punch comes on the middle line, a short dart straight in;</li>
 * <li>an overhead, slam, chop or vertical cut comes on the high line, from above, or slanting down from the side its name
 * gives;</li>
 * <li>a rising cut (an uppercut, a riser, a rip) comes on the low line, from below;</li>
 * <li>a leg sweep or low cut comes on the low line, across;</li>
 * <li>a flat cut, a level rake, a spin or anything else comes on the middle line, across from the side its name gives.</li>
 * </ul>
 * Better Combat names a cut by the side it starts on: {@code slash_horizontal_right} starts on the swinger's right and goes
 * to their left. A mirrored swing (an off hand's blade) starts on the other side.
 * <p>The angles ({@link Path#from}, {@link Path#to}) are on a clock round the swinger as seen from behind them, in degrees:
 * 0 straight up, 90 their right, 180 straight down, 270 their left.
 */
public final class SwingPaths {
	/**
	 * A swing's path: the line it comes on ({@link GuardStances#HIGH}, {@link GuardStances#MID}, {@link GuardStances#LOW}), the
	 * side it starts on ({@link Sides#UP}, {@link Sides#LEFT}, {@link Sides#RIGHT}, {@link Sides#DOWN}: the swinger's own), where
	 * the blade starts and ends on the swinger's clock (degrees), and whether it's a thrust (a dart straight in).
	 */
	public record Path(int line, int side, float from, float to, boolean thrust) {
	}

	/** A path for a swing whose animation says nothing: a flat cut from the right. */
	static final Path PLAIN = new Path(GuardStances.MID, Sides.RIGHT, 90.0F, 270.0F, false);

	private SwingPaths() {
	}

	/** The path of {@code animation} (a namespaced id, or null), {@code mirrored} for an off hand's blade. */
	public static Path of(@Nullable String animation, boolean mirrored) {
		Path path = read(animation);
		return mirrored ? mirror(path) : path;
	}

	/** {@link #of}'s line: public for Kingdoms (its {@code PowersCompat}, by reflection), which picks swings by it. */
	public static int lineOf(@Nullable String animation, boolean mirrored) {
		return of(animation, mirrored).line();
	}

	/** {@link #of}'s side: public for Kingdoms (by reflection). */
	public static int sideOf(@Nullable String animation, boolean mirrored) {
		return of(animation, mirrored).side();
	}

	private static Path read(@Nullable String animation) {
		if (animation == null || animation.isEmpty()) {
			return PLAIN;
		}
		String n = animation.substring(animation.indexOf(':') + 1).toLowerCase(Locale.ROOT);
		List<String> words = List.of(n.split("[_./\\-]+"));
		boolean left = n.contains("left") && !n.contains("right");
		boolean right = n.contains("right");
		if (has(n, "stab", "thrust", "lunge", "punch", "butt_strike", "pierce") || word(words, "jab", "poke")) {
			int side = left ? Sides.LEFT : Sides.RIGHT;
			float at = side == Sides.LEFT ? 270.0F : 90.0F;
			return new Path(GuardStances.MID, side, at, at, true);
		}
		if (has(n, "uppercut", "rising", "riser", "upswing", "upward") || word(words, "rip")) {
			// (a rising cut: from low on its side up across to high on the other)
			return left ? new Path(GuardStances.LOW, Sides.DOWN, 210.0F, 30.0F, false)
				: new Path(GuardStances.LOW, Sides.DOWN, 150.0F, 330.0F, false);
		}
		if (word(words, "leg", "legs", "low", "shin") || n.contains("sweep") && !n.contains("horizontal")) {
			return left ? new Path(GuardStances.LOW, Sides.LEFT, 240.0F, 120.0F, false)
				: new Path(GuardStances.LOW, Sides.RIGHT, 120.0F, 240.0F, false);
		}
		if (has(n, "slam", "overhead", "chop", "vertical", "rake_down", "smash", "cleave", "dagger_over") || word(words, "hew")) {
			// (straight down, or slanting down from the side its name gives)
			if (right) {
				return new Path(GuardStances.HIGH, Sides.RIGHT, 30.0F, 210.0F, false);
			}
			if (left) {
				return new Path(GuardStances.HIGH, Sides.LEFT, 330.0F, 150.0F, false);
			}
			return new Path(GuardStances.HIGH, Sides.UP, 0.0F, 180.0F, false);
		}
		// (a flat cut, a level rake, a spin, or a swing whose name says nothing: across from its side)
		return left ? new Path(GuardStances.MID, Sides.LEFT, 270.0F, 90.0F, false) : PLAIN;
	}

	/** Whether one of the name's words (split at underscores and dots) is one of {@code wanted}: short words, which hide in longer ones ("blow" isn't low). */
	private static boolean word(List<String> words, String... wanted) {
		for (String w : wanted) {
			if (words.contains(w)) {
				return true;
			}
		}
		return false;
	}

	private static boolean has(String name, String... words) {
		for (String word : words) {
			if (name.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** The same swing from the other hand: left and right swap, the clock reflected about the upright. */
	static Path mirror(Path path) {
		return new Path(path.line(), Sides.mirror(path.side()), reflect(path.from()), reflect(path.to()), path.thrust());
	}

	private static float reflect(float angle) {
		float out = 360.0F - angle;
		return out >= 360.0F ? out - 360.0F : out;
	}
}
