package com.jaymospowers.combat.strings;

import com.jaymospowers.combat.RegionSwings;
import com.jaymospowers.combat.StringPicks;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Steering the string with the movement keys (Andy, 2026-12-17: "Similar to sword hero, the direction you input should
 * directly influence your attack, so forward starts the first blow, but a and d will do either side and s will be the
 * bottom blow and footing. so you can reliably get a move, and influence attacks intuitively").
 *
 * <p>Andy's picks for it, 2026-12-17:
 * <ul>
 * <li>The string's places are the keys: the first is W (the opener, the straight blow in), the second A (a blow swung in
 * from your left), the third D (from your right), the fourth S ("just another attack you can pick, activated with S,
 * better kept to thrusts and longer range attacks"; it also switches your lead foot). A click throws the place of the
 * key held as you clicked ({@link #of}: a side wins over W, S over everything), kept even if the blow waits its turn.
 * With no key held the string goes through W, A and D in order, as it always did.</li>
 * <li>The finisher is a place of its own ({@link StringPicks#FINISHER}): "it always plays as the 4th hit, regardless of
 * where you start", and it knocks back, or throws limp anyone significantly weaker ({@code StringEngine}).</li>
 * <li>A place left on default throws by its shape ({@link #weapon}, {@link #punch}): W a thrust or an overhead (a jab or
 * straight), A a cut from the left (the lead hook), D one from the right (the rear hook), S a thrust (the stepping
 * straight). A weapon with no cut from one side throws the other side's turned round, or failing that a stock cut its
 * kind can make, as lock-on already adds them.</li>
 * <li>W, A and D carry you a short step their way as the blow starts; S doesn't, and you walk on through it at your own
 * pace.</li>
 * </ul>
 */
public final class Steer {
	/** No key held: the string goes on in order. */
	public static final int NONE = -1;
	/** The keys, as places of the string ({@link StringPicks}): W the opener, A the left side, D the right, S the fourth. */
	public static final int W = 0, A = 1, D = 2, S = 3;
	/** How far W, A and D carry you as the blow starts (blocks a tick, along the ground). */
	public static final double STEP = 0.28;

	private Steer() {
	}

	/** The key a click goes by, from the movement keys held: S over everything, then a side, then W; {@link #NONE} for none. */
	public static int of(boolean forward, boolean back, boolean left, boolean right) {
		if (back) {
			return S;
		}
		if (left != right) {
			return left ? A : D;
		}
		return forward ? W : NONE;
	}

	/** Whether {@code steer} is one of the keys (not {@link #NONE}, nor anything a client made up). */
	public static boolean key(int steer) {
		return steer >= W && steer <= S;
	}

	// ---- what a place left on default throws, by its shape -----------------------------------------------------------

	/**
	 * What a weapon's place left on default throws: one of its own attacks ({@code index} into the list it was picked
	 * from), or a stock swing it has none of ({@code index} -1, {@code animation} the stock clip, to be drawn from its first
	 * attack).
	 */
	public record Shaped(int index, String animation) {
	}

	/**
	 * What {@code place} ({@link #W} to {@link #S}) of a weapon's string throws left on default, from {@code mine} (its
	 * light attacks, Better Combat's animations) and its Better Combat {@code category}. Null for any other place, or a
	 * weapon with no attacks.
	 */
	public static @Nullable Shaped weapon(List<String> mine, @Nullable String category, int place) {
		if (mine.isEmpty()) {
			return null;
		}
		RegionSwings.Family family = RegionSwings.Family.of(category);
		boolean twoHanded = false;
		for (String animation : mine) {
			twoHanded |= animation.contains("two_handed");
		}
		return switch (place) {
			case W -> opener(mine, family, twoHanded);
			case A -> side(mine, family, twoHanded, true);
			case D -> side(mine, family, twoHanded, false);
			case S -> thrust(mine, family, twoHanded);
			default -> null;
		};
	}

	/**
	 * W, the straight blow in: an overhead coming down; else a stock one where the weapon can chop; else a thrust; else
	 * its first attack.
	 */
	private static Shaped opener(List<String> mine, RegionSwings.@Nullable Family family, boolean twoHanded) {
		for (int i = 0; i < mine.size(); i++) {
			if (downward(mine.get(i))) {
				return new Shaped(i, mine.get(i));
			}
		}
		if (family != null && family.can(RegionSwings.Motion.VERTICAL)) {
			String stock = RegionSwings.stock(RegionSwings.Motion.VERTICAL, family, twoHanded);
			if (stock != null) {
				return new Shaped(-1, stock);
			}
		}
		for (int i = 0; i < mine.size(); i++) {
			if (RegionSwings.motion(mine.get(i)) == RegionSwings.Motion.THRUST) {
				return new Shaped(i, mine.get(i));
			}
		}
		return new Shaped(0, mine.get(0));
	}

	/** A and D: a side cut from that side; else the other side's turned round; else a stock one; else any side cut. */
	private static Shaped side(List<String> mine, RegionSwings.@Nullable Family family, boolean twoHanded, boolean left) {
		int any = -1;
		for (int i = 0; i < mine.size(); i++) {
			String animation = mine.get(i);
			if (RegionSwings.motion(animation) != RegionSwings.Motion.HORIZONTAL) {
				continue;
			}
			if (any < 0) {
				any = i;
			}
			// (a side cut whose name has no side is taken as from the right, the sword arm's)
			boolean fromLeft = leftSide(animation), fromRight = rightSide(animation) || !fromLeft;
			if (left ? fromLeft : fromRight) {
				return new Shaped(i, animation);
			}
		}
		// the other side's own cut, turned round, where Better Combat has the turned clip
		for (String animation : mine) {
			if (RegionSwings.motion(animation) == RegionSwings.Motion.HORIZONTAL) {
				String turned = turned(animation);
				if (turned != null && STOCK.contains(turned)) {
					return new Shaped(-1, turned);
				}
			}
		}
		if (family == null || family.can(RegionSwings.Motion.HORIZONTAL)) {
			String hand = twoHanded ? "bettercombat:two_handed_" : "bettercombat:one_handed_";
			return new Shaped(-1, hand + "slash_horizontal_" + (left ? "left" : "right"));
		}
		int at = any >= 0 ? any : Math.min(left ? 1 : 2, mine.size() - 1);
		return new Shaped(at, mine.get(at));
	}

	/** S, the reaching blow: a thrust; else a stock one where the weapon can thrust; else a sweep; else its last attack. */
	private static Shaped thrust(List<String> mine, RegionSwings.@Nullable Family family, boolean twoHanded) {
		for (int i = 0; i < mine.size(); i++) {
			if (RegionSwings.motion(mine.get(i)) == RegionSwings.Motion.THRUST) {
				return new Shaped(i, mine.get(i));
			}
		}
		if (family == null || family.can(RegionSwings.Motion.THRUST)) {
			String stock = RegionSwings.stock(RegionSwings.Motion.THRUST, family == null ? RegionSwings.Family.BLADE : family, twoHanded);
			if (stock != null) {
				return new Shaped(-1, stock);
			}
		}
		for (int i = 0; i < mine.size(); i++) {
			if (RegionSwings.motion(mine.get(i)) == RegionSwings.Motion.SWEEP) {
				return new Shaped(i, mine.get(i));
			}
		}
		int last = mine.size() - 1;
		return new Shaped(last, mine.get(last));
	}

	/** Better Combat's own side cuts, both ways round: the clips a weapon's cut can be turned into. */
	private static final Set<String> STOCK = Set.of("bettercombat:one_handed_slash_horizontal_left", "bettercombat:one_handed_slash_horizontal_right",
		"bettercombat:two_handed_slash_horizontal_left", "bettercombat:two_handed_slash_horizontal_right");

	/** {@code animation} with its side swapped (left for right), or null if its name has no side. */
	static @Nullable String turned(String animation) {
		if (animation.endsWith("_left")) {
			return animation.substring(0, animation.length() - 5) + "_right";
		}
		if (animation.endsWith("_right")) {
			return animation.substring(0, animation.length() - 6) + "_left";
		}
		return null;
	}

	private static boolean leftSide(String animation) {
		return animation.toLowerCase(Locale.ROOT).contains("left");
	}

	private static boolean rightSide(String animation) {
		return animation.toLowerCase(Locale.ROOT).contains("right");
	}

	private static boolean downward(String animation) {
		String name = animation.toLowerCase(Locale.ROOT);
		return RegionSwings.motion(animation) == RegionSwings.Motion.VERTICAL && !name.contains("uppercut") && !name.contains("rising");
	}

	/**
	 * What {@code place} of a boxing style's string throws left on default, from the punches it can throw ({@code pool}):
	 * W the jab (or the straight), A a lead hook (or a lead blow to the body), D the rear hook (or the overhand, the
	 * cross), S the stepping straight (or the straight, the cross); a kicker's (Branching) W the front kick, A the lead
	 * roundhouse, D the rear one, S the back kick. Null where the style has none of them, or for any other place: it then throws its own.
	 */
	public static com.jaymospowers.boxing.Boxing.@Nullable Punch punch(java.util.Collection<com.jaymospowers.boxing.Boxing.Punch> pool, int place) {
		com.jaymospowers.boxing.Boxing.Punch[] wanted = switch (place) {
<<<<<<< HEAD
			case W -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.FRONT_KICK, com.jaymospowers.boxing.Boxing.Punch.JAB, com.jaymospowers.boxing.Boxing.Punch.DOUBLE_JAB,
				com.jaymospowers.boxing.Boxing.Punch.STRAIGHT, com.jaymospowers.boxing.Boxing.Punch.SUPERMAN};
			case A -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.ROUNDHOUSE, com.jaymospowers.boxing.Boxing.Punch.LEAD_HOOK, com.jaymospowers.boxing.Boxing.Punch.CHECK_HOOK,
				com.jaymospowers.boxing.Boxing.Punch.LEAD_BODY_HOOK, com.jaymospowers.boxing.Boxing.Punch.SHOVEL_HOOK,
				com.jaymospowers.boxing.Boxing.Punch.BODY_JAB, com.jaymospowers.boxing.Boxing.Punch.ELBOW};
			case D -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.REAR_ROUNDHOUSE, com.jaymospowers.boxing.Boxing.Punch.REAR_HOOK, com.jaymospowers.boxing.Boxing.Punch.OVERHAND,
				com.jaymospowers.boxing.Boxing.Punch.CROSS, com.jaymospowers.boxing.Boxing.Punch.BODY_CROSS, com.jaymospowers.boxing.Boxing.Punch.SPINNING_BACKFIST};
			case S -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.BACK_KICK, com.jaymospowers.boxing.Boxing.Punch.STEP_STRAIGHT,
=======
			case W -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.JAB, com.jaymospowers.boxing.Boxing.Punch.DOUBLE_JAB,
				com.jaymospowers.boxing.Boxing.Punch.STRAIGHT, com.jaymospowers.boxing.Boxing.Punch.SUPERMAN};
			case A -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.LEAD_HOOK, com.jaymospowers.boxing.Boxing.Punch.CHECK_HOOK,
				com.jaymospowers.boxing.Boxing.Punch.LEAD_BODY_HOOK, com.jaymospowers.boxing.Boxing.Punch.SHOVEL_HOOK,
				com.jaymospowers.boxing.Boxing.Punch.BODY_JAB, com.jaymospowers.boxing.Boxing.Punch.ELBOW};
			case D -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.REAR_HOOK, com.jaymospowers.boxing.Boxing.Punch.OVERHAND,
				com.jaymospowers.boxing.Boxing.Punch.CROSS, com.jaymospowers.boxing.Boxing.Punch.BODY_CROSS, com.jaymospowers.boxing.Boxing.Punch.SPINNING_BACKFIST};
			case S -> new com.jaymospowers.boxing.Boxing.Punch[] {com.jaymospowers.boxing.Boxing.Punch.STEP_STRAIGHT,
>>>>>>> origin/master
				com.jaymospowers.boxing.Boxing.Punch.STRAIGHT, com.jaymospowers.boxing.Boxing.Punch.CROSS, com.jaymospowers.boxing.Boxing.Punch.HAMMER_FIST};
			default -> new com.jaymospowers.boxing.Boxing.Punch[0];
		};
		for (com.jaymospowers.boxing.Boxing.Punch punch : wanted) {
			if (pool.contains(punch)) {
				return punch;
			}
		}
		return null;
	}
}
