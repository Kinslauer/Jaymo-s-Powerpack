package com.jaymospowers.client;

/**
 * The lock-on key out of combat mode ({@link LockOnClient}), as Andy asked for it (2026-12-31): "i want the dot outside of
 * combat to only appear while holding the mmb, then after locking on a target it stays toggled until you use mmb again or
 * escape or you leave the conversation through talk."
 * <ul>
 * <li>Nobody held: a press brings the dot up for as long as the key is down, and it takes whoever it rests on
 * ({@link Does#BEGIN}, then {@link Does#SNAP} each tick). A tap is a short hold.</li>
 * <li>Somebody held: a press lets them go at once ({@link Does#LET_GO}). Kept down past {@link #AGAIN_TICKS}, the dot comes
 * back to take someone else; the one just let go isn't taken again by the same press until the dot has left them
 * ({@link #shunned}), so a slow press still lets go.</li>
 * </ul>
 * Nothing of the game is in here: only when the key went down and who is held.
 */
final class HailKey {
	/** A press that let someone go, kept down this many ticks, brings the dot back to take someone else. */
	static final int AGAIN_TICKS = 6;

	/** What a tick of the key asks for. */
	enum Does {
		NOTHING,
		/** Let go of the one held. */
		LET_GO,
		/** A fresh press with nobody held: whoever is under the dot is taken, or a foe there is squared up to. */
		BEGIN,
		/** The dot is out: it goes to whoever is nearest it. */
		SNAP
	}

	private boolean holding, wasDown;
	private int again, shunned = -1;

	/** The dot is out, looking for someone (the key is down). */
	boolean holding() {
		return this.holding;
	}

	/** Whom this press let go of (their entity id), not to be taken by it again; -1 for nobody. */
	int shunned() {
		return this.shunned;
	}

	/** The dot has left the one let go of: this press may take them again. */
	void unshun() {
		this.shunned = -1;
	}

	/** The dot goes, whatever the key does, until the next press. */
	void stop() {
		this.holding = false;
		this.again = 0;
		this.shunned = -1;
	}

	/**
	 * One tick: {@code pressed}, the key was pressed since the last; {@code down}, it's down now; {@code free}, a hail can be
	 * made (combat mode off, no screen up); {@code held}, whom the lock holds (-1 nobody).
	 */
	Does tick(boolean pressed, boolean down, boolean free, int held) {
		// (a key on the keyboard repeats its press while it's held: only the first is one)
		boolean fresh = pressed && !this.wasDown;
		this.wasDown = down;
		if (!free) {
			stop();
			return Does.NOTHING;
		}
		if (fresh) {
			this.holding = false;
			if (held >= 0) {
				this.again = down ? AGAIN_TICKS : 0;
				this.shunned = down ? held : -1;
				return Does.LET_GO;
			}
			this.again = 0;
			this.shunned = -1;
			this.holding = down;
			return Does.BEGIN;
		}
		if (!down) {
			stop();
			return Does.NOTHING;
		}
		if (this.again > 0 && --this.again == 0) {
			this.holding = true;
		}
		return this.holding ? Does.SNAP : Does.NOTHING;
	}
}
