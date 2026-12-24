package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.api.PowerKey;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * What a lodestone (Andy's picks, 2026-12-24: one in twenty of the Solmeri blood, born with dark red bands through their gold)
 * can do besides the Gravitas moves: all of Polestar's kit, the Xeno-Band's lodestone alien ({@code xenoform.forms.Polestar}), in
 * the same eight slots. Each stands for the Polestar key it is ({@link #key}, and {@link #sneak} for Pin and Ride, which the alien
 * has on Sneak). With the gold over the shoulder they grow into Lodestar's ({@link Lodestones}); Pin and Ride stay Polestar's, as
 * Lodestar has none of its own.
 */
public enum LodeMove {
	/** What wears iron in front of you is dragged to you; at the shoulder, Great Pull. */
	PULL(PowerKey.ABILITY_1, false, false),
	/** What wears iron in front of you is pressed flat and held. */
	PIN(PowerKey.ABILITY_1, true, false),
	/** A burst that throws back everything iron round you; at the shoulder, Shock Repel. */
	REPEL(PowerKey.ABILITY_2, false, false),
	/** An iron block torn out of the world and held overhead, the key again throws it; at the shoulder, Triple Lift. */
	LIFT(PowerKey.ABILITY_3, false, false),
	/** An iron block torn up (or the one held) under your feet, carrying you along your look; the key again steps off. */
	RIDE(PowerKey.ABILITY_3, true, false),
	/** Held: arrows that come near fly back at whoever shot them; at the shoulder, Bastion Field. */
	FIELD(PowerKey.ABILITY_4, false, true);

	private static final LodeMove[] VALUES = values();

	/** The Polestar key it is (R, G, V or B). */
	public final PowerKey key;
	/** Polestar's Sneak with that key (Pin, Ride). */
	public final boolean sneak;
	/** Held down, and let go to end. */
	public final boolean held;

	LodeMove(PowerKey key, boolean sneak, boolean held) {
		this.key = key;
		this.sneak = sneak;
		this.held = held;
	}

	/** Its name in saves and lang keys, e.g. {@code lode_pull}. */
	public String id() {
		return "lode_" + name().toLowerCase(Locale.ROOT);
	}

	/** Whether it stays Polestar's with the gold over the shoulder (Lodestar has no Pin or Ride). */
	public boolean staysPolestar() {
		return this == PIN || this == RIDE;
	}

	public static @Nullable LodeMove byId(@Nullable String id) {
		for (LodeMove move : VALUES) {
			if (move.id().equals(id)) {
				return move;
			}
		}
		return null;
	}

	public static LodeMove[] all() {
		return VALUES;
	}
}
