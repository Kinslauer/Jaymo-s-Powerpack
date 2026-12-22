package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.form.SlipRules;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The third-person camera around the things you slip through (bars, fences, doors with holes, grates, leaves). The game
 * pulls its camera in front of anything between it and your head, so pushing through a door or a hedge dragged the
 * camera into your head. For someone who can slip through them, the camera now looks past the ones right around you,
 * and past everything of the kind for a moment after you've been through one (as if they weren't there, the way it
 * looks past glass), and when one does come between it and you, it eases in rather than jumping. Anything solid still
 * stops it at once, as always.
 */
public final class SlipCamera {
	private SlipCamera() {
	}

	/** Slip-through blocks this close to your eyes (blocks) are never in the camera's way. */
	private static final double AROUND = 1.3;
	/** For this long after you've been part way through one (ticks), none of them are. */
	private static final long AFTER = 30;
	/** How fast the camera eases in or out past them (blocks a second). */
	private static final float EASE = 7.0F;

	/** While the camera works out how far back it can go: where your eyes are (null: it looks past nothing). */
	private static @Nullable Vec3 eye;
	/** ...and whether it looks past every slip-through block, not just the ones around you. */
	private static boolean all;
	private static @Nullable Thread thread;
	/** Working out how far it could go past every one of them (a second look, inside the first). */
	private static boolean nested;
	private static float last = -1.0F;
	/** When the camera was last placed (game time, in ticks), so it eases at the game's own pace. */
	private static double lastClock;
	private static boolean easing;
	/** A slip-through block was what stopped it last time (it eases back out once it doesn't). */
	private static boolean held;
	/** The game's clock this frame (ticks, with the part of a tick). */
	private static double clock;

	/** Before the camera works out how far back it can go (its start: your eyes). */
	public static void begin(final @Nullable Entity entity, final Vec3 start) {
		if (nested) {
			return;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		if (entity instanceof Player player && player == minecraft.player && SlipRules.canSlip(player)) {
			eye = start;
			clock = player.level().getGameTime() + (double) minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			all = player.level().getGameTime() - SlipRules.clientInsideAt < AFTER;
			thread = Thread.currentThread();
		} else {
			eye = null;
		}
	}

	/** Works something out looking past every slip-through block, if this player can slip through them. */
	static double lookingPast(final Player player, final Vec3 start, final java.util.function.DoubleSupplier what) {
		if (eye != null || !SlipRules.canSlip(player)) {
			return what.getAsDouble();
		}
		eye = start;
		all = true;
		thread = Thread.currentThread();
		try {
			return what.getAsDouble();
		} finally {
			eye = null;
			all = false;
		}
	}

	/** Is this block out of the camera's way right now? */
	public static boolean looksPast(final BlockState state, final BlockPos pos) {
		final Vec3 at = eye;
		if (at == null || Thread.currentThread() != thread || !state.is(SlipRules.THROUGH)) {
			return false;
		}
		if (all) {
			return true;
		}
		// the nearest point of the block to your eyes
		final double dx = Math.max(0.0, Math.max(pos.getX() - at.x, at.x - (pos.getX() + 1)));
		final double dy = Math.max(0.0, Math.max(pos.getY() - at.y, at.y - (pos.getY() + 1)));
		final double dz = Math.max(0.0, Math.max(pos.getZ() - at.z, at.z - (pos.getZ() + 1)));
		return dx * dx + dy * dy + dz * dz < AROUND * AROUND;
	}

	/**
	 * After: how far back the camera goes ({@code zoom}, looking past the slip-through blocks around you), eased if a
	 * slip-through block is what's in its way. {@code farthest} works out how far it could go past all of them.
	 */
	public static float end(final float zoom, final java.util.function.Supplier<Float> farthest) {
		if (nested) {
			return zoom;
		}
		if (eye == null) {
			last = -1.0F;
			easing = false;
			held = false;
			return zoom;
		}
		final boolean wasAll = all;
		nested = true;
		all = true;
		final float far;
		try {
			far = farthest.get();
		} finally {
			nested = false;
			all = wasAll;
			eye = null;
		}
		// (the game's clock can step back a tick when the server sets it: that's no time at all, not a reason to jump)
		final double delta = (clock - lastClock) / 20.0;
		final float seconds = (float) Math.max(0.0, delta);
		lastClock = clock;
		final boolean holding = far > zoom + 0.01F;
		float out = zoom;
		if (last >= 0.0F && delta > -1.0 && delta < 0.25 && (holding || held || easing)) {
			// a slip-through block is in the way (or was a moment ago): ease toward where it may be, never past anything solid
			final float step = EASE * seconds;
			out = Math.min(far, last + Math.max(-step, Math.min(step, zoom - last)));
			easing = Math.abs(out - zoom) > 0.01F;
		} else {
			easing = false;
		}
		held = holding;
		last = out;
		return out;
	}
}
