package com.jaymospowers.mortal.gravitas;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The Gravitas moves of one born to the Solmeri blood (Andy's picks, 2026-12-24), after Viltrumite's abilities (baranhan's
 * Viltrumite, ported with their leave: {@code licenses/viltrumite/PERMISSION.md}), in the order they are learned. Each opens
 * once the gold has climbed as far up the arm as {@link #reach} (0 the hands, 1 half the forearm, 2 the forearm, 3 the whole
 * arm, 4 over the shoulder: Andy's "a step at a time").
 */
public enum GravitasMove {
	/** A punch whose shockwave breaks blocks in a cone and throws whoever it meets; harder in flight. */
	SONIC_PUNCH(0, 40, false, true),
	/** Someone taken up in the arms ({@code core.Carry}); the key again throws them. Known from the start, and on F + left click ({@code fight.GrabPick}). */
	GRAB(0, 20, false, false),
	/** A burst forward through blocks and people. */
	DASH(0, 30, false, true),
	/** Held: a run of rapid punches, four seconds at the most. */
	BARRAGE(1, 80, true, true),
	/** An arm like a blade: a hard cut all round in front, and the cut bleeds. */
	LETHAL_CHOP(1, 60, false, true),
	/** On and off: very fast on the ground (not in flight), and whoever is run into is knocked aside. */
	SUPER_SPEED(2, 20, false, false),
	/** Hands slammed together: a shockwave that runs along the ground ahead, tearing it up and throwing people high. */
	THUNDERCLAP(3, 100, false, true),
	/** Held: people drawn up in front of you; let go, an uppercut that throws them high and breaks any guard. */
	SKY_BREAKER(4, 160, true, true);

	private static final GravitasMove[] VALUES = values();

	/** How far up the arm the gold must reach for it. */
	public final int reach;
	/** The ticks before it can be used again. */
	public final int wait;
	/** Held down, and let go to finish. */
	public final boolean held;
	/** Whether the Solmeri themselves throw it in a fight. */
	public final boolean npc;

	GravitasMove(int reach, int wait, boolean held, boolean npc) {
		this.reach = reach;
		this.wait = wait;
		this.held = held;
		this.npc = npc;
	}

	/** Its name in saves and lang keys, e.g. {@code sonic_punch}. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static @Nullable GravitasMove byId(@Nullable String id) {
		for (GravitasMove move : VALUES) {
			if (move.id().equals(id)) {
				return move;
			}
		}
		return null;
	}

	public static GravitasMove[] all() {
		return VALUES;
	}
}
