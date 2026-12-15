package com.jaymospowers.combat.tail;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's tail fighting picks, 2026-12-14) The nine tail moves. Six are blows a tailed fighter puts in their strings
 * ({@link #blow}: picked from the character menu's Strings and Styles tab, thrown by {@link TailClash}); three are always
 * on once known (the tail guard, tail balance and tail spring, {@link TailPassives}). A pick of a tail move is kept in
 * {@code combat.StringPicks} as {@link #pick} (below every weapon's, punch's and Z Fighter move's own ids, all 0 or more).
 */
public enum TailMove {
	/** Drop low and spin: trips everyone in the ring. */
	SWEEP("tail_sweep", 4.0F, false),
	/** Over the shoulder at long reach: drives them back. */
	LASH("tail_lash", 5.0F, false),
	/** While you guard, the tail catches a blow from the side or behind and leaves them open. */
	GUARD(null, 0.0F, false),
	/** Sit back on the tail and kick with both feet: launches them. */
	BRACE("tail_brace", 5.5F, false),
	/** On a floored foe, a finisher; bleeds with a blade tip or a stinger. */
	STAB("tail_stab", 7.0F, false),
	/** Hook an ankle and pull: trips them toward you. */
	COIL("tail_coil", 3.5F, false),
	/** Always on: harder to trip or knock down. */
	BALANCE(null, 0.0F, false),
	/** Push off the tail to spring up when floored. */
	SPRING(null, 0.0F, false),
	/** Coil the foe and fling them (Andy: "only long tails like bio built serpen and cogtails"). */
	THROW("tail_throw", 4.0F, true);

	/** Where tail moves' picks start (downward: {@code PICK_BASE - ordinal}). */
	public static final int PICK_BASE = -10;

	/** Its body clip ({@code player_animations/<clip>.json}), or null for a move that isn't a blow. */
	public final @Nullable String clip;
	/** Its blow's damage before the tail's weight. */
	public final float hit;
	/** Only a long tail can throw it. */
	public final boolean longOnly;

	TailMove(@Nullable String clip, float hit, boolean longOnly) {
		this.clip = clip;
		this.hit = hit;
		this.longOnly = longOnly;
	}

	/** Whether it's a blow placed in a string (else always on once known). */
	public boolean blow() {
		return this.clip != null;
	}

	/** Its key (lang: {@code tail.jaymospowers.move.<key>}). */
	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Its pick in a string ({@code combat.StringPicks}). */
	public int pick() {
		return PICK_BASE - ordinal();
	}

	/** The tail move a string's pick is, or null if the pick is something else. */
	public static @Nullable TailMove ofPick(int pick) {
		int index = PICK_BASE - pick;
		return index >= 0 && index < values().length ? values()[index] : null;
	}

	/** Whether every tailed fighter knows it from the start (the rest are learnt by watching them land, {@link TailMoves}). */
	public boolean innate() {
		return this == SWEEP || this == LASH || this == GUARD || this == BALANCE || this == SPRING;
	}
}
