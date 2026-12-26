package com.jaymospowers.fight;

/** Attack tags shared with Kingdoms. Only a precise melee parry can turn a red attack. */
public final class Unparryable {
	/** The tag on an attacker whose blow under way is red. */
	public static final String TAG = "jaymospowers.unparryable";

	/** A violet blow passes a held guard, but a fresh guard can parry it. */
	public static final String VIOLET = "jaymospowers.unblockable";

	static boolean heavy(Swing swing) {
		return FightModules.HEAVIES && (swing.style.drag >= 0.9F || swing.owner.entityTags().contains(TAG));
	}

	private Unparryable() {
	}
}
