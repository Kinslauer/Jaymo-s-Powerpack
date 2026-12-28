package com.jaymospowers.fight;

/** Attack tags shared with Kingdoms. Only a precise melee parry can turn a red attack. */
public final class Unparryable {
	/** The tag on an attacker whose blow under way is red. */
	public static final String TAG = "jaymospowers.unparryable";

	/** A violet blow passes a held guard, but a fresh guard can parry it. */
	public static final String VIOLET = "jaymospowers.unblockable";

	static boolean heavy(Swing swing) {
		return FightModules.HEAVIES && (School.drag(swing.style, swing.move) >= 0.9F || School.heavy(swing.move) || swing.charge >= 1.0F || Drill.red(swing.owner) || swing.owner.entityTags().contains(TAG));
	}

	private Unparryable() {
	}
}
