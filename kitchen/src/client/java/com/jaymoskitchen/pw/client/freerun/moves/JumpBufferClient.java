package com.jaymoskitchen.pw.client.freerun.moves;

import net.minecraft.client.player.LocalPlayer;

/**
 * Jump buffering (Andy's AAA polish tips, 2026-12-02: "press a button a few frames before landing ... and it
 * automatically comes out, no inputs ever get eaten"). Vanilla jumps on landing only if Jump is still held; a tap let go
 * a moment too soon was lost. Now a fresh press of Jump while falling, within {@link #BUFFER_TICKS} ticks of the feet
 * touching down, jumps as they do. Coyote time ({@code CoyoteTimeClient}) is the same kindness the other way, a press
 * just after leaving an edge.
 * <p>
 * A press the air used for something of its own (a power's second jump, the cloud in a bottle, a late coyote jump: the
 * body is thrown upward after it) is spent, and no jump follows on landing. Nothing while flying, swimming, climbing,
 * gliding or riding. Asked at the top of each of your body's ticks by {@code CoyoteTimeMixin}.
 */
public final class JumpBufferClient {
	/** A press this many ticks or fewer before landing still jumps. */
	static final int BUFFER_TICKS = 4;
	/** A rise of this much (blocks a tick, over the last tick) after the press means the air used it. */
	static final double SPENT_RISE = 0.05;

	private static final int NONE = Integer.MIN_VALUE / 2;
	/** The tick the buffered press came in, or NONE; Jump as last seen; the fall's speed last tick. */
	private static int pressedAt = NONE;
	private static boolean jumpWas;
	private static double lastDy;

	private JumpBufferClient() {
	}

	/** Whether a buffered jump goes now ({@code jumping}: Jump held as the game reads it). */
	public static boolean landJump(LocalPlayer player, boolean jumping) {
		boolean fresh = jumping && !jumpWas;
		jumpWas = jumping;
		double dy = player.getDeltaMovement().y;
		if (!player.onGround()) {
			if (pressedAt != NONE && dy > lastDy + SPENT_RISE) {
				pressedAt = NONE;
			}
			if (fresh && dy <= 0.0 && free(player)) {
				pressedAt = player.tickCount;
			}
			lastDy = dy;
			return false;
		}
		boolean go = !jumping && pressedAt != NONE && player.tickCount - pressedAt <= BUFFER_TICKS && free(player)
			&& !CoyoteTimeClient.justTook(player);
		pressedAt = NONE;
		lastDy = 0.0;
		return go;
	}

	/** The body is its own on its feet: not flying, swimming, climbing, gliding or riding. */
	private static boolean free(LocalPlayer player) {
		return !player.getAbilities().flying && !player.isPassenger() && !player.isInWater() && !player.isInLava()
			&& !player.onClimbable() && !player.isFallFlying() && !player.isSpectator();
	}
}
