package com.jaymospowers.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A mash read on the server from a key's down state (sneak while out cold, a clash's key): a fresh press counts, and so
 * does a key held down, once each {@link #EVERY} ticks after it went down. Andy's accessibility pick i1 (2026-12-19):
 * holding counts as steady presses at a middling pace, so nobody has to hammer a key; a quick masher still gets there
 * sooner. Nothing new is said on screen. One per mash; its map is pruned as keys go up and when the mash ends.
 */
public final class HeldMash {
	/** A held key counts again this often (ticks): four presses a second. */
	public static final int EVERY = 5;
	private final Map<UUID, Long> held = new HashMap<>();

	/**
	 * Whether {@code id}'s key ({@code down} now, at game time {@code now}) counts as a press this tick: freshly down, or held
	 * a whole number of {@link #EVERY} ticks since it went down.
	 */
	public boolean press(UUID id, boolean down, long now) {
		if (!down) {
			held.remove(id);
			return false;
		}
		Long since = held.putIfAbsent(id, now);
		return since == null || now > since && (now - since) % EVERY == 0;
	}

	/** {@code id}'s key was already down as the mash began: not a press now, but held on it counts from here. */
	public void hold(UUID id, long now) {
		held.putIfAbsent(id, now);
	}

	public void remove(UUID id) {
		held.remove(id);
	}

	public void clear() {
		held.clear();
	}
}
