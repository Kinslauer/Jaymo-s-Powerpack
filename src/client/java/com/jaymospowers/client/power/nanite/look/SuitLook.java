package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.world.entity.player.Player;

/**
 * Whether each player you can see is suited up, and how long since it changed (the plating ripples
 * out from the back unit between the shoulders when it goes on, and lets go the same way when it comes off). Each piece (helmet, chest, legs,
 * boots) keeps its own time too, for the pieces called on one at a time (SuitCall).
 */
public final class SuitLook {
	private SuitLook() {
	}

	/** How long (seconds) the ripple takes to run from the back unit to the toes and fingertips, and then settle. */
	public static final float CHANGE_TIME = 1.0F;
	/** The pieces: helmet, chest, legs, boots and gloves (bits 1 to 16). */
	static final int PIECES = 5;

	/**
	 * Suited ({@code on}), and seconds since that last changed; {@code pieces} the pieces called on (SuitRules.bit, 0 with
	 * the suit off), and seconds since each piece last changed (helmet, chest, legs, boots, gloves).
	 */
	public record Pose(boolean on, float seconds, int pieces, float[] since, float shield, boolean right, int offer) {
		public static final Pose OFF = new Pose(false, 1000.0F);

		public Pose(final boolean on, final float seconds) {
			this(on, seconds, on ? NanoAttachments.SUIT_ALL : 0, new float[] {seconds, seconds, seconds, seconds, seconds}, 0, false, 0);
		}

		/** Anything to draw: suited, or the suit (or a piece of it) still coming off. */
		public boolean any() {
			if (this.on || this.seconds < CHANGE_TIME) {
				return true;
			}
			for (float piece : this.since) {
				if (piece < CHANGE_TIME) {
					return true;
				}
			}
			return false;
		}

		/** The pieces called off a moment ago, still letting go (bits from SuitRules.bit). */
		public int fading() {
			int bits = 0;
			for (int i = 0; i < PIECES; i++) {
				if ((this.pieces & 1 << i) == 0 && this.since[i] < CHANGE_TIME) {
					bits |= 1 << i;
				}
			}
			return bits;
		}

		/** One piece's own change (a bit from SuitRules.bit): on while it's called on, and seconds since that changed. */
		public Pose piece(final int bit) {
			final int index = Integer.numberOfTrailingZeros(bit);
			if (bit == 0 || index >= PIECES) {
				return this;
			}
			return new Pose((this.pieces & bit) != 0, this.since[index], this.pieces, this.since, shield, right, offer);
		}
	}

	private static final class State {
		boolean on;
		long changedNanos;
		long seenNanos;
		int pieces;
		final long[] pieceNanos = new long[PIECES];
	}

	/**
	 * The nanite armor pieces to draw: the ones built now (SuitRules.built), and any piece called off a moment ago that is
	 * still letting go.
	 */
	public static int armor(final Player player, final Pose pose) {
		return com.jaymospowers.power.nanite.form.SuitRules.built(player)
			| pose.fading() & com.jaymospowers.power.nanite.form.SuitRules.uncovered(player);
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static long lastCleanup;

	public static Pose update(final Player player) {
		final long now = System.nanoTime();
		if (now - lastCleanup > 5_000_000_000L) {
			lastCleanup = now;
			final Iterator<State> it = STATES.values().iterator();
			while (it.hasNext()) {
				if (now - it.next().seenNanos > 10_000_000_000L) {
					it.remove();
				}
			}
		}
		final boolean suited = NanoAttachments.get(player).suited() && NanoLook.drawsCubes(player);
		final int pieces = suited ? com.jaymospowers.power.nanite.form.SuitRules.built(player)
			| (NanoAttachments.available(player) & NanoAttachments.SUIT_GLOVES) : 0;
		State state = STATES.get(player.getId());
		if (state == null) {
			// seen for the first time: already in whatever it's in (no ripple for someone walking into view)
			state = new State();
			state.on = suited;
			state.changedNanos = now - 10_000_000_000L;
			state.pieces = pieces;
			java.util.Arrays.fill(state.pieceNanos, state.changedNanos);
			STATES.put(player.getId(), state);
		}
		state.seenNanos = now;
		if (state.on != suited) {
			state.on = suited;
			state.changedNanos = now;
		}
		final float[] since = new float[PIECES];
		for (int i = 0; i < PIECES; i++) {
			if (((state.pieces ^ pieces) & 1 << i) != 0) {
				state.pieceNanos[i] = now;
			}
			since[i] = (now - state.pieceNanos[i]) / 1.0E9F;
		}
		state.pieces = pieces;
		Long guard = player.getAttached(NanoAttachments.GUARD_START);
		float shield = guard == null ? 0 : Math.clamp((player.level().getGameTime() - guard + 1) / 6.0F, 0, 1);
		return new Pose(state.on, (now - state.changedNanos) / 1.0E9F, pieces, since, shield,
			player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT, player.getAttachedOrElse(NanoAttachments.OFFERED, 0));
	}
}
