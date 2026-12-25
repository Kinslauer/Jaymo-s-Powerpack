package com.jaymospowers.fight;

/**
 * A red blow: too heavy to parry. Whoever swings or shoots one carries {@link #TAG} while it's under way (Jaymo's
 * Kingdoms' heavy blows and the future's gunners put it on), and anyone downed it strikes dies at once.
 */
public final class Unparryable {
	/** The tag on an attacker whose blow under way is red. */
	public static final String TAG = "jaymospowers.unparryable";

	private Unparryable() {
	}
}
