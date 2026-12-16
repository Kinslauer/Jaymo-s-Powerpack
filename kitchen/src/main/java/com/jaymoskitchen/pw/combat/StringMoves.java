package com.jaymoskitchen.pw.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The swings a string can be set to beyond its family's own Fiery ones (Andy's Vanilla+ picks, 2026-12-11: the main pack's
 * new punches and weapon swings brought over). Each is a clip of ours ({@code player_animations/string_*.json}, written
 * by {@code tools/kitchen_string_clips.py}) and belongs to the weapon kinds it fits ({@link #kinds}); it swings at the pace
 * of its family's own first swing (vk3: "like the family swing nearest them: same speed, damage and reach"), and a held
 * click still makes it a heavy or a launcher. In a string it's {@link #EXTRA} plus its place here ({@link #code}), past
 * every family's own swings.
 * <ul>
 * <li>Weapon swings: the pommel strike, backhand cut, spinning chop, rising cut, overhead chop and shove thrust (the main
 * pack's six), and our own quick chop, rising hack and switch-blade cut (Better Combat's are not ours to ship).</li>
 * <li>Punches, for fists only: all sixteen of the main pack's boxer, each its own clip from the fist stance. Body shots
 * ({@link #body}) aim low and count double against the foe's poise ({@link CombatMode}).</li>
 * <li>The launchers, never picked: one for each kind of weapon, thrown by Shift + attack ({@link #launcher}).</li>
 * </ul>
 */
public enum StringMoves {
	// ---- weapon swings: the clip's blow comes at tick 10 ----------------------------------------------------------------
	POMMEL_STRIKE("pommel_strike", 10, Shape.STRAIGHT, false, false, "sword", "rapier", "dagger"),
	BACKHAND_CUT("backhand_cut", 10, Shape.HOOK, false, false, "sword", "axe", "dagger", "claw"),
	SPINNING_CHOP("spinning_chop", 10, Shape.OVERHAND, false, false, "sword", "axe", "mace"),
	RISING_CUT("rising_cut", 10, Shape.RISING, false, false, "greatsword", "axe", "staff", "polearm"),
	OVERHEAD_CHOP("overhead_chop", 10, Shape.OVERHAND, false, false, "greatsword", "hammer", "polehammer"),
	SHOVE_THRUST("shove_thrust", 10, Shape.STRAIGHT, false, false, "spear", "polearm", "polehammer", "staff"),
	QUICK_CHOP("quick_chop", 6, Shape.OVERHAND, false, false, "axe", "mace"),
	RISING_HACK("rising_hack", 8, Shape.RISING, false, false, "axe", "hammer"),
	SWITCH_BLADE_CUT("switch_blade_cut", 8, Shape.HOOK, false, false, "dagger", "claw"),
	// ---- punches (fists): the blow comes at tick 4 (the double jab's second at 5) ---------------------------------------
	JAB("jab", 4, Shape.STRAIGHT, true, false, StringPicks.FISTS),
	CROSS("cross", 4, Shape.STRAIGHT, false, false, StringPicks.FISTS),
	LEAD_HOOK("lead_hook", 4, Shape.HOOK, true, false, StringPicks.FISTS),
	REAR_HOOK("rear_hook", 4, Shape.HOOK, false, false, StringPicks.FISTS),
	UPPERCUT("uppercut", 4, Shape.RISING, false, false, StringPicks.FISTS),
	STRAIGHT("straight", 4, Shape.STRAIGHT, false, false, StringPicks.FISTS),
	PULL_COUNTER("pull_counter", 4, Shape.STRAIGHT, false, false, StringPicks.FISTS),
	LEAD_BODY_HOOK("lead_body_hook", 4, Shape.HOOK, true, true, StringPicks.FISTS),
	SHOVEL_HOOK("shovel_hook", 4, Shape.RISING, true, true, StringPicks.FISTS),
	LEAD_UPPERCUT("lead_uppercut", 4, Shape.RISING, true, false, StringPicks.FISTS),
	DOUBLE_JAB("double_jab", 5, Shape.STRAIGHT, true, false, StringPicks.FISTS),
	BODY_JAB("body_jab", 4, Shape.STRAIGHT, true, true, StringPicks.FISTS),
	STEP_STRAIGHT("step_straight", 4, Shape.STRAIGHT, false, false, StringPicks.FISTS),
	OVERHAND("overhand", 4, Shape.OVERHAND, false, false, StringPicks.FISTS),
	CHECK_HOOK("check_hook", 4, Shape.HOOK, true, false, StringPicks.FISTS),
	BODY_CROSS("body_cross", 4, Shape.STRAIGHT, false, true, StringPicks.FISTS),
	// ---- from a bind (Bind): never picked, thrown when the blow before was turned by a guard; the blow comes at tick 8 -----
	ZWERCHHAU("zwerchhau", "fiery_zwerchhau", 8, Shape.HOOK, false),
	KRUMPHAU("krumphau", "fiery_krumphau", 8, Shape.OVERHAND, false),
	SCHIELHAU("schielhau", "fiery_schielhau", 8, Shape.OVERHAND, false),
	MORDHAU("mordhau", "fiery_mordhau", 9, Shape.OVERHAND, false),
	AXE_HOOK("axe_hook", "fiery_axe_hook", 8, Shape.HOOK, false),
	BUTT_STRIKE("butt_strike", "fiery_butt_strike", 8, Shape.STRAIGHT, false),
	CROWN("crown", "fiery_crown", 8, Shape.OVERHAND, false),
	DAGGER_OVER("dagger_over", "fiery_dagger_over", 7, Shape.OVERHAND, false),
	OFFHAND_CUT("offhand_cut", "fiery_offhand_cut", 8, Shape.HOOK, true),
	// (Hellish Quart picks) the close blows inside arm's length (CloseBlows): never picked, the blow at tick 6; last, so no saved
	// pick's number moves
	KNEE_STRIKE("knee_strike", 6, Shape.RISING, false, true),
	ELBOW_STRIKE("elbow_strike", 6, Shape.HOOK, false, false),
	// (Hellish Quart picks) the sabre's wrist cut and the hanging blow (QuartCuts), picked into a sword's or a rapier's string;
	// last, so no saved pick's number moves
	WRIST_CUT("wrist_cut", 4, Shape.STRAIGHT, false, false, "sword", "rapier"),
	HANGING_CUT("hanging_cut", 10, Shape.OVERHAND, false, false, "sword", "rapier"),
	// the launchers (Shift + attack in combat mode, CombatMode#Launch): never picked, one for each kind of weapon, its own clip
	// (tools/launcher_clips.py), the blow at tick 8; last, so no saved pick's number moves
	LAUNCHER_DAGGER("launcher_dagger", "launcher_dagger", 8, Shape.RISING, false),
	LAUNCHER_CLAW("launcher_claw", "launcher_claw", 8, Shape.RISING, false),
	LAUNCHER_FIST("launcher_fist", "launcher_fist", 8, Shape.RISING, false),
	LAUNCHER_SWORD("launcher_sword", "launcher_sword", 8, Shape.RISING, false),
	LAUNCHER_RAPIER("launcher_rapier", "launcher_rapier", 8, Shape.RISING, false),
	LAUNCHER_GREATSWORD("launcher_greatsword", "launcher_greatsword", 8, Shape.RISING, false),
	LAUNCHER_AXE("launcher_axe", "launcher_axe", 8, Shape.RISING, false),
	LAUNCHER_MACE("launcher_mace", "launcher_mace", 8, Shape.RISING, false),
	LAUNCHER_HAMMER("launcher_hammer", "launcher_hammer", 8, Shape.RISING, false),
	LAUNCHER_STAFF("launcher_staff", "launcher_staff", 8, Shape.RISING, false),
	LAUNCHER_POLEARM("launcher_polearm", "launcher_polearm", 8, Shape.RISING, false),
	LAUNCHER_POLEHAMMER("launcher_polehammer", "launcher_polehammer", 8, Shape.RISING, false),
	LAUNCHER_SPEAR("launcher_spear", "launcher_spear", 8, Shape.RISING, false);

	/** Where these start among a string's swings: a family's own are numbered below it. */
	public static final int EXTRA = 100;
	/** A body shot counts this many times against the foe's poise (Andy's vp4: "count double toward breaking the foe's poise"). */
	public static final float BODY_POISE = 2.0F;

	/** How a swing travels, for the first-person fist ({@code FirstPersonCombatStance}). */
	public enum Shape { STRAIGHT, HOOK, RISING, OVERHAND }

	public final String id;
	/** Ticks from the clip's start to its blow, at its own pace. */
	public final int clipPeak;
	public final Shape shape;
	/** Whether the lead (off) hand throws it. */
	public final boolean lead;
	/** Whether it goes to the body. */
	public final boolean body;
	private final Set<String> kinds;
	/** A clip of its own name, for a technique from a bind ({@link Bind}); null for {@code string_<id>}. */
	private final @Nullable String ownClip;

	StringMoves(String id, int clipPeak, Shape shape, boolean lead, boolean body, String... kinds) {
		this.id = id;
		this.clipPeak = clipPeak;
		this.shape = shape;
		this.lead = lead;
		this.body = body;
		this.kinds = Set.of(kinds);
		this.ownClip = null;
	}

	/** A technique from a bind: fits no string's picks, plays {@code clip} ({@code tools/gen_weapon_stances.py}). */
	StringMoves(String id, String clip, int clipPeak, Shape shape, boolean lead) {
		this.id = id;
		this.clipPeak = clipPeak;
		this.shape = shape;
		this.lead = lead;
		this.body = false;
		this.kinds = Set.of();
		this.ownClip = clip;
	}

	/** Its number in a string ({@link #EXTRA} plus its place). */
	public int code() {
		return EXTRA + ordinal();
	}

	/** Its clip's name ({@code player_animations/string_<id>.json}), and its name's lang key's last part. */
	public String clip() {
		return ownClip != null ? ownClip : "string_" + id;
	}

	/** The technique from a bind that plays {@code clip}, or null. */
	public static @Nullable StringMoves technique(String clip) {
		for (StringMoves move : values()) {
			if (clip.equals(move.ownClip)) {
				return move;
			}
		}
		return null;
	}

	/** The launcher for a weapon of {@code kind} ({@link CombatMode}; a bare hand's is the fist's). */
	public static StringMoves launcher(@Nullable WeaponKind kind) {
		return valueOf("LAUNCHER_" + (kind == null ? WeaponKind.FIST : kind).name());
	}

	/** Whether it's one of the launchers ({@link #launcher}). */
	public boolean launcher() {
		return name().startsWith("LAUNCHER_");
	}

	/** The {@link QuartCuts} clip it is ({@link QuartCuts#WRIST} or {@link QuartCuts#HANGING}), or empty. */
	public String quart() {
		return this == WRIST_CUT ? QuartCuts.WRIST : this == HANGING_CUT ? QuartCuts.HANGING : "";
	}

	/** Whether {@code kind}'s string may be set to it. */
	public boolean fits(String kind) {
		return kinds.contains(kind);
	}

	/** Whether it's a punch (fists only). */
	public boolean punch() {
		return kinds.contains(StringPicks.FISTS);
	}

	/** The swing a string's number {@code code} stands for, or null if it's one of a family's own. */
	public static @Nullable StringMoves of(int code) {
		int at = code - EXTRA;
		return at >= 0 && at < values().length ? values()[at] : null;
	}

	/** The extra swings {@code kind}'s string may be set to, in order. */
	public static List<StringMoves> forKind(String kind) {
		List<StringMoves> out = new ArrayList<>();
		for (StringMoves move : values()) {
			if (move.fits(kind)) {
				out.add(move);
			}
		}
		return out;
	}

	/** Its name in a lang key ({@code move.jaymoskitchen.string_<id>}). */
	@Override
	public String toString() {
		return name().toLowerCase(Locale.ROOT);
	}
}
