package com.jaymospowers.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * One of our move sets thrown as Combo Clash's 4-hit string (Andy, 2026-11-29: "the z fighter hold attack animations
 * should instead be mapped into the 4 hit combo system", and with them Webbed Fists, Boxing's three styles, the katana
 * forms, Chrono's overclocked flurry, Sword Technique, the Great Ape's swipes and Better Combat's weapon swings). Combo
 * Clash keeps the timing, reach and damage; the set picks the move each blow is, draws it, and adds what that move does
 * as it lands. {@link ComboClashCompat#ownSwing} asks the sets in order and the first to take a blow owns it: only that
 * set hears about that blow's hold, reach, damage and landing.
 */
public interface ClashMoveSet {
	/**
	 * Combo Clash is starting {@code blow} on {@code player}. {@link ComboClashCompat#NOT_OURS} if it isn't this set's to
	 * throw (Combo Clash's own motion plays), else {@link ComboClashCompat#THROWN}, or {@link ComboClashCompat#LUNGE} for
	 * a blow thrown out of a forward dash (yellow: through a plain block).
	 */
	int swing(ServerPlayer player, Blow blow);

	/** The blow turned held (red), {@code left} ticks before it lands, its wind-up already made longer. */
	default void held(ServerPlayer player, int left) {
	}

	/** A heavy, wound up till now, is let go: its motion is drawn again as {@code blow}, landing {@code blow.impact()} ticks on. */
	default void redraw(ServerPlayer player, Blow blow) {
		swing(player, blow);
	}

	/** The blow was cut short by a dash before it was done: stop drawing it, and anything it still had to come. */
	default void cancelled(ServerPlayer player) {
	}

	/** As the blow lands, before Combo Clash's own hit: for blows that reach past Combo Clash's (a stretch, a giant's arc). */
	default void reach(ServerPlayer player) {
	}

	/** Combo Clash's damage for the blow on {@code target}, as this set changes it; {@code held}, a held blow. */
	default float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
		return damage;
	}

	/** One of Combo Clash's blows of this set landed on {@code target} for {@code damage} (once per foe it hits). */
	default void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
	}

	/**
	 * A blow Combo Clash is starting: {@code fourth}, the string's last (its finisher); {@code jump}, that blow with jump
	 * held (its uppercut, our launcher); {@code rate}, its speed (1 normal); {@code outOfDash}, thrown a moment after a
	 * forward dash; {@code impact}, ticks until it lands at its own speed (before any hold).
	 */
	record Blow(boolean fourth, boolean jump, float rate, boolean outOfDash, int impact) {
		/** The blow's variant as Combo Clash's hooks give it (3 the fourth, 0 the others). */
		public int variant() {
			return fourth ? ComboClashCompat.FOURTH : 0;
		}

		/** How long a move drawn for this blow should run (ticks): twice its wind-up, so it lands halfway, as ours do. */
		public int drawTicks() {
			return Math.max(4, 2 * impact);
		}
	}
}
