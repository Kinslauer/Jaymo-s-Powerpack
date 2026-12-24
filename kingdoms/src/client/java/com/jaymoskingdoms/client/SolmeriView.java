package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GravitasPlayers;
import com.jaymoskingdoms.SolmeriFlight;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Your own view in Solmeri flight ({@code SolmeriFlight}): ported from baranhan's Viltrumite Flight (its FOV mixin and the roll
 * of its FlightCamera, with its default settings; All Rights Reserved, ported with the author's written leave, see
 * licenses/viltrumite/PERMISSION.md). The view widens with the throttle, and at speed it rolls a little into a bank. The boom
 * and the take-off shake it (where Viltrumite Flight does that with a screen shader, this turns the camera). Reduced motion
 * keeps the widening and drops the roll and the shake.
 * <p>
 * The camera mixin ({@code SolmeriViewMixin}) reads {@link #roll} and {@link #shakeYaw}/{@link #shakePitch} each frame; the
 * field-of-view mixin {@link #fov}.
 */
public final class SolmeriView {
	/** How much the throttle widens the view (a share of the view, at full throttle). */
	static final float FOV = 0.5F;
	/** The roll: the most (degrees), how much of the body's bank it takes, and the spring's time (seconds) and damping. */
	static final float ROLL_MAX = 28.0F, ROLL_BANK = 0.25F, ROLL_TIME = 0.25F, ROLL_DAMPING = 1.0F;
	/** The shake at its strongest (degrees), how fast it dies away (a second), and the buffet held at sonic speed. */
	static final float SHAKE = 1.6F, SHAKE_FADE = 2.2F, BUFFET = 0.25F;

	private static float lastAge = -1.0F, speed, roll, rollV, kick, shakeYaw, shakePitch;
	private static int lastId = -1;

	private SolmeriView() {
	}

	/** A jolt to the view: 1 for the boom. */
	static void kick(float amount) {
		kick = Math.max(kick, amount);
	}

	/** The field-of-view modifier with the throttle's widening added. */
	public static float fov(Player player, float modifier, float effectScale) {
		if (player != Minecraft.getInstance().player || !GravitasPlayers.flying(player)) {
			return modifier;
		}
		return modifier + SolmeriFlight.localThrottle * FOV * effectScale;
	}

	/** Steps the roll and the shake for this frame ({@code entity} is the camera's). */
	public static void update(Entity entity, float partialTicks) {
		if (!(entity instanceof Player player) || player != Minecraft.getInstance().player) {
			speed = roll = rollV = kick = shakeYaw = shakePitch = 0.0F;
			lastAge = -1.0F;
			return;
		}
		float age = player.tickCount + partialTicks, dt;
		if (lastAge < 0.0F || player.getId() != lastId || age < lastAge || age > lastAge + 20.0F) {
			dt = 0.0F;
			roll = rollV = 0.0F;
		} else {
			dt = Math.min((age - lastAge) / 20.0F, 0.1F);
		}
		lastAge = age;
		lastId = player.getId();
		boolean flying = GravitasPlayers.flying(player);
		float throttle = flying ? SolmeriFlight.localThrottle : 0.0F;
		float target = flying ? Mth.clamp((throttle - 0.2F) / 0.8F, 0.0F, 1.0F) : 0.0F;
		if (dt > 0.0F) {
			speed += (target - speed) * (1.0F - (float)Math.exp(-dt / 0.3F));
		}
		float s = smooth(speed);
		// the roll: a share of the body's bank, on a spring
		SolmeriPose.Frame frame = SolmeriPose.step(player, partialTicks);
		float bank = frame == null ? 0.0F : frame.axisRoll + frame.roll;
		float rollTarget = softLimit(-ROLL_BANK * bank * s, ROLL_MAX);
		if (dt > 0.0F) {
			float omega = 2.0F / ROLL_TIME;
			int steps = Math.max(1, (int)Math.ceil(omega * dt / 0.25F));
			float h = dt / steps;
			for (int i = 0; i < steps; i++) {
				float acc = omega * omega * (rollTarget - roll) - 2.0F * ROLL_DAMPING * omega * rollV;
				rollV += acc * h;
				roll += rollV * h;
			}
			kick = Math.max(0.0F, kick - SHAKE_FADE * dt * kick - dt * 0.05F);
		}
		// the shake: a jolt that dies away, and a faint buffet held at sonic speed
		float shake = SHAKE * kick * kick + (throttle >= SolmeriFlight.SONIC_AT ? BUFFET * s : 0.0F);
		shakeYaw = shake * (Mth.sin(age * 2.7F) * 0.6F + Mth.sin(age * 6.1F + 1.3F) * 0.4F);
		shakePitch = shake * (Mth.sin(age * 3.3F + 0.7F) * 0.6F + Mth.sin(age * 7.9F + 2.1F) * 0.4F);
		if (!flying && kick <= 0.0F) {
			shakeYaw = shakePitch = 0.0F;
		}
	}

	public static float roll() {
		return MotionPrefs.reduced() ? 0.0F : roll;
	}

	public static float shakeYaw() {
		return MotionPrefs.reduced() ? 0.0F : shakeYaw;
	}

	public static float shakePitch() {
		return MotionPrefs.reduced() ? 0.0F : shakePitch;
	}

	private static float softLimit(float x, float max) {
		return max * (float)Math.tanh(x / max);
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}
}
