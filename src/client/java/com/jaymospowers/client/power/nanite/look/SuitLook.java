package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.world.entity.player.Player;

/**
 * Whether each player you can see is suited up, and how long since it changed (the plating ripples
 * out from the chest when it goes on, and lets go the same way when it comes off).
 */
public final class SuitLook {
	private SuitLook() {
	}

	/** How long (seconds) the ripple takes to run from the chest to the toes and fingertips, and then settle. */
	public static final float CHANGE_TIME = 1.0F;

	/** Suited ({@code on}), and seconds since that last changed. */
	public record Pose(boolean on, float seconds) {
		public static final Pose OFF = new Pose(false, 1000.0F);

		/** Anything to draw: suited, or the suit still coming off. */
		public boolean any() {
			return this.on || this.seconds < CHANGE_TIME;
		}
	}

	private static final class State {
		boolean on;
		long changedNanos;
		long seenNanos;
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
		State state = STATES.get(player.getId());
		if (state == null) {
			// seen for the first time: already in whatever it's in (no ripple for someone walking into view)
			state = new State();
			state.on = suited;
			state.changedNanos = now - 10_000_000_000L;
			STATES.put(player.getId(), state);
		}
		state.seenNanos = now;
		if (state.on != suited) {
			state.on = suited;
			state.changedNanos = now;
		}
		return new Pose(state.on, (now - state.changedNanos) / 1.0E9F);
	}
}
