package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.ThrustRules;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * How each player you can see is flying on thrusters: how hard the jets are burning, and how far the body
 * has tipped over into its flying pose. Worked out from how they actually move (so it looks the same for
 * your own player and for anyone else), once per game tick, and smoothed so the body leans into a flight
 * and straightens up as it slows to a hover.
 */
public final class ThrustLook {
	private ThrustLook() {
	}

	/**
	 * @param on flying on thrusters right now
	 * @param power how hard the jets push: 0 hovering, 1 cruising, 2 on the boosters
	 * @param tilt how far the body has tipped over: 0 upright (hovering), 1 lying along the flight
	 * @param lit how brightly the jets burn: 0 out, 1 full (they flare up when lit and gutter out when cut)
	 * @param seconds how long this flight has lasted (game time)
	 * @param time a steady clock in seconds (game time), for the flicker
	 */
	public record Pose(boolean on, float power, float tilt, float lit, float seconds, float time) {
		public static final Pose OFF = new Pose(false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);

		/** Any jets to draw. */
		public boolean any() {
			return this.lit > 0.01F;
		}

		/** Holding the flying pose (or still straightening up out of it). */
		public boolean posed() {
			return this.on || this.tilt > 0.02F || this.lit > 0.05F;
		}
	}

	private static final class State {
		boolean on;
		int tick = Integer.MIN_VALUE;
		float power;
		float powerO;
		float tilt;
		float tiltO;
		float lit;
		float litO;
		int flightTicks;
		long seenNanos;
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static long lastCleanup;

	public static Pose update(final Player player, final float partialTicks) {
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
		final boolean on = NanoAttachments.get(player).form() == NanoForm.THRUST && !player.isSpectator();
		State state = STATES.get(player.getId());
		if (state == null) {
			state = new State();
			STATES.put(player.getId(), state);
		}
		state.seenNanos = now;
		if (state.tick == Integer.MIN_VALUE || player.tickCount < state.tick || player.tickCount - state.tick > 40) {
			// seen for the first time (or after a long gap): already in whatever pose it's in, no flare
			state.tick = player.tickCount;
			state.on = on;
			state.lit = on ? 1.0F : 0.0F;
			state.litO = state.lit;
			state.tilt = 0.0F;
			state.tiltO = 0.0F;
			state.flightTicks = on ? 100 : 0;
		}
		while (state.tick < player.tickCount) {
			state.tick++;
			step(player, state, on);
		}
		final float tilt = Mth.lerp(partialTicks, state.tiltO, state.tilt);
		final float lit = Mth.lerp(partialTicks, state.litO, state.lit);
		final float power = Mth.lerp(partialTicks, state.powerO, state.power);
		return new Pose(state.on, power, tilt, lit, (state.flightTicks + partialTicks) / 20.0F, (player.tickCount + partialTicks) / 20.0F);
	}

	/** One game tick: follow how the player is really moving. */
	private static void step(final Player player, final State state, final boolean on) {
		state.tiltO = state.tilt;
		state.litO = state.lit;
		state.powerO = state.power;
		if (on && !state.on) {
			state.flightTicks = 0;
		}
		state.on = on;
		state.flightTicks = on ? state.flightTicks + 1 : 0;
		final double vx = player.getX() - player.xo;
		final double vy = player.getY() - player.yo;
		final double vz = player.getZ() - player.zo;
		final double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		// how much of that is along the way the player looks (flying backward or sideways doesn't tip you over)
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final float pitch = player.getXRot() * Mth.DEG_TO_RAD;
		final double along = vx * -Mth.sin(yaw) * Mth.cos(pitch) + vy * -Mth.sin(pitch) + vz * Mth.cos(yaw) * Mth.cos(pitch);
		final float wantTilt = on ? (float) Mth.clamp(along / ThrustRules.CRUISE, 0.0, 1.0) * 0.92F : 0.0F;
		state.tilt += (wantTilt - state.tilt) * 0.16F;
		final float wantPower = on ? ThrustRules.power(speed) : 0.0F;
		state.power += (wantPower - state.power) * 0.3F;
		if (on) {
			state.lit += (1.0F - state.lit) * 0.4F;
		} else {
			state.lit *= 0.55F;
		}
	}

	/**
	 * The flying pose (called after the game has posed the model): arms down and a little out with the palms
	 * facing down while hovering, drawn in along the body as it tips over into a flight; legs straight and
	 * together; the head still looking where the player looks, however far the body has tipped.
	 */
	public static void pose(final HumanoidModel<?> model, final HumanoidRenderState state, final Pose thrust) {
		final float tilt = thrust.tilt();
		final float hover = 1.0F - tilt;
		final float bob = Mth.sin(thrust.time() * 2.2F);
		model.body.xRot = 0.0F;
		if (state.swingAnimation <= 0.0F && !state.isUsingItem) {
			// (a punch or a held item in use keeps the game's own arm movement)
			model.rightArm.xRot = 0.12F * hover + 0.03F * bob;
			model.leftArm.xRot = 0.12F * hover + 0.03F * bob;
			model.rightArm.yRot = 0.0F;
			model.leftArm.yRot = 0.0F;
			model.rightArm.zRot = 0.34F * hover + 0.1F * tilt + 0.02F * bob;
			model.leftArm.zRot = -(0.34F * hover + 0.1F * tilt + 0.02F * bob);
		}
		model.rightLeg.xRot = -0.07F * hover + 0.04F * tilt;
		model.leftLeg.xRot = 0.11F * hover + 0.04F * tilt;
		model.rightLeg.yRot = 0.0F;
		model.leftLeg.yRot = 0.0F;
		model.rightLeg.zRot = 0.05F;
		model.leftLeg.zRot = -0.05F;
		// the body is tipped over by (90 + pitch) degrees times the tilt; turn the head back by as much
		final float bodyTip = -(90.0F + state.xRot) * tilt;
		model.head.xRot = Mth.clamp(state.xRot + bodyTip, -62.0F, 65.0F) * Mth.DEG_TO_RAD;
	}
}
