package com.jaymospowers.combat;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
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
 * <p>Each swing's path is noted on the swinger as it starts ({@link #note}): a Kingdoms fighter's
 * ({@code AttackTells.lineForSwing}) and a player's ({@code IncomingBlows.swing}). The cue for the blow carries it to the one
 * it's aimed at ({@link #current}, {@link #pack}), who sees it drawn as an arc on the swinger (Andy's picks c1-c7), and a
 * player's blow is met on its line and side ({@code GuardStances.playerLine}, {@code Sides.toMeet}; his pick p3). A blow
 * with no swing noted (a plain monster's, a feint's turned blade, a training partner held to one line) comes on a path
 * made for its line, from the swinger's weapon side ({@link #onLine}).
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
	/** {@link #pack} for no path. */
	public static final int NONE = -1;
	/** How long (ticks) a noted swing counts as the one coming. */
	static final int FRESH = 40;

	/** A swing's path noted on its swinger, and when (game time). */
	private record Noted(Path path, long at) {
	}

	private static final Map<LivingEntity, Noted> NOTED = java.util.Collections.synchronizedMap(new WeakHashMap<>());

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

	/** {@code swinger} starts a swing on {@code path} (server side). */
	public static void note(LivingEntity swinger, Path path) {
		NOTED.put(swinger, new Noted(path, swinger.level().getGameTime()));
	}

	/** The path of the swing {@code swinger} started in the last {@link #FRESH} ticks, or null. */
	public static @Nullable Path recent(@Nullable LivingEntity swinger) {
		Noted noted = swinger == null || NOTED.isEmpty() ? null : NOTED.get(swinger);
		if (noted == null) {
			return null;
		}
		long since = swinger.level().getGameTime() - noted.at();
		return since >= 0 && since <= FRESH ? noted.path() : null;
	}

	/**
	 * The path of {@code swinger}'s blow coming on {@code line} ({@code IncomingBlows.NO_LINE}: any): its noted swing's if
	 * that's on the line, else one made for the line from the same side (a feint's turned blade, a training partner held to
	 * a line), else from its weapon side.
	 */
	public static Path current(LivingEntity swinger, int line) {
		Path noted = recent(swinger);
		boolean any = line < GuardStances.LOW || line > GuardStances.HIGH;
		if (noted != null && (any || noted.line() == line)) {
			return noted;
		}
		int side = noted != null ? noted.side() : swinger.getMainArm() == HumanoidArm.LEFT ? Sides.LEFT : Sides.RIGHT;
		return onLine(any ? GuardStances.MID : line, side);
	}

	/**
	 * A path on {@code line} from {@code side} (the swinger's own; up or down: their weapon's usual right): a slant down for
	 * the high line, a flat cut for the middle, a rising cut for the low.
	 */
	public static Path onLine(int line, int side) {
		boolean left = side == Sides.LEFT;
		if (line >= GuardStances.HIGH) {
			return side == Sides.UP ? new Path(GuardStances.HIGH, Sides.UP, 0.0F, 180.0F, false)
				: left ? new Path(GuardStances.HIGH, Sides.LEFT, 330.0F, 150.0F, false) : new Path(GuardStances.HIGH, Sides.RIGHT, 30.0F, 210.0F, false);
		}
		if (line <= GuardStances.LOW) {
			return left ? new Path(GuardStances.LOW, Sides.DOWN, 210.0F, 30.0F, false) : new Path(GuardStances.LOW, Sides.DOWN, 150.0F, 330.0F, false);
		}
		return left ? new Path(GuardStances.MID, Sides.LEFT, 270.0F, 90.0F, false) : PLAIN;
	}

	/** {@code path} in one int for a packet: its angles (whole degrees), whether it's a thrust, and its line. */
	public static int pack(Path path) {
		int from = Math.floorMod(Math.round(path.from()), 360), to = Math.floorMod(Math.round(path.to()), 360);
		return from | to << 9 | (path.thrust() ? 1 : 0) << 18 | (path.line() - GuardStances.LOW) << 19;
	}

	/** {@link #pack}'s path back ({@link #NONE}: null); its side isn't carried ({@link Sides#NONE}). */
	public static @Nullable Path unpack(int packed) {
		if (packed < 0) {
			return null;
		}
		int line = (packed >> 19 & 3) + GuardStances.LOW;
		return new Path(line, Sides.NONE, packed & 511, packed >> 9 & 511, (packed >> 18 & 1) == 1);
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
