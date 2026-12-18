package com.jaymospowers.client.combat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * A quick flick of the view up or down with the guard key held steps the guard's line, as a notch of the wheel does
 * ({@link GuardLineScroll#step}). Andy (2026-12-18): "swapping guards isnt responsive, I would hold F and nothing happens,
 * i think the view flick up or down should swap your guard too while holding f". This is the free view's: the view still
 * turns, and only a sharp move counts ({@link #DEGREES} within {@link #WINDOW_TICKS}), so looking up or down slowly never
 * swaps. Locked on, where the mouse flicks the weapon's side and not the view, {@link FlickStanceClient} does it.
 *
 * <p>Costs: a few adds per mouse move while the guard key is held, and a small array cleared each tick; nothing otherwise.
 */
public final class GuardFlick {
	// ===== the knobs ================================================================================================
	/** How far up or down (degrees of pitch) the view must turn within {@link #WINDOW_TICKS} to step the guard. */
	static final float DEGREES = 10.0F;
	/** The window a flick is measured over (3 ticks: 0.15 s). */
	static final int WINDOW_TICKS = 3;
	/** Ticks after a flick before another counts (0.25 s). */
	static final int COOLDOWN_TICKS = 5;
	/** Degrees per unit of the turn (as {@code Entity.turn} takes it). */
	static final double DEGREES_PER_UNIT = 0.15;
	// ================================================================================================================

	/** Pitch and yaw turned (degrees) in each of the last {@link #WINDOW_TICKS} ticks, this one at {@link #at}. */
	private static final float[] PITCH = new float[WINDOW_TICKS], YAW = new float[WINDOW_TICKS];
	private static int at;
	private static long cooldownUntil = Long.MIN_VALUE;

	private GuardFlick() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			at = (at + 1) % WINDOW_TICKS;
			PITCH[at] = 0.0F;
			YAW[at] = 0.0F;
		});
	}

	/** From {@link FlickStanceClient} (not locked on): the mouse turned the view by these units (pitch + is down). */
	static void turned(double yawUnits, double pitchUnits) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !GuardLineScroll.able(minecraft, player)) {
			clear();
			return;
		}
		PITCH[at] += (float)(pitchUnits * DEGREES_PER_UNIT);
		YAW[at] += (float)(yawUnits * DEGREES_PER_UNIT);
		long now = player.level().getGameTime();
		if (now < cooldownUntil && cooldownUntil - now <= COOLDOWN_TICKS) {
			return;
		}
		float pitch = 0.0F, yaw = 0.0F;
		for (int i = 0; i < WINDOW_TICKS; i++) {
			pitch += PITCH[i];
			yaw += YAW[i];
		}
		// up or down, more than across: a flick to the side or a sweep round is the view's alone
		if (Math.abs(pitch) < DEGREES || Math.abs(pitch) < Math.abs(yaw)) {
			return;
		}
		clear();
		cooldownUntil = now + COOLDOWN_TICKS;
		GuardLineScroll.step(player, pitch > 0.0F ? -1 : 1, true);
	}

	private static void clear() {
		java.util.Arrays.fill(PITCH, 0.0F);
		java.util.Arrays.fill(YAW, 0.0F);
	}
}
