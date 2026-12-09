package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The superhero landing, as it looks: the body drops onto one knee with a fist on the ground, the other arm swept
 * back, head down; it holds there for a moment, looks up, then stands. (The legs bursting out across the ground is
 * the cube cloud's part, see CubeCloud.) Moving cuts the hold short.
 *
 * And the cushion's soft landing: a quick give at the knees as you land a big fall, a quarter of a second from
 * touching down to standing tall again, and you never stop moving (a few cubes splash out at the feet: CubeCloud).
 */
public final class LandingLook {
	private LandingLook() {
	}

	/** How far into the landing pose (0 to 1), how far the head has come up again (0 to 1), how hard it landed, and whether it's a soft landing. */
	public record Pose(float amount, float headUp, float power, boolean soft) {
		public static final Pose NONE = new Pose(0.0F, 0.0F, 0.0F, false);

		public boolean any() {
			return this.amount > 0.001F;
		}
	}

	/** Dropping into the pose, holding it, and standing up again (seconds). */
	private static final float DROP = 0.08F;
	private static final float HOLD = 1.2F;
	private static final float RISE = 0.4F;
	/** How far the body sinks at the bottom of the pose (blocks, at normal size). */
	private static final float SINK = 0.36F;
	/** The soft landing: giving at the knees, and back up (seconds); how far it sinks, a little more the harder it lands. */
	private static final float SOFT_DOWN = 0.07F;
	private static final float SOFT_UP = 0.2F;
	private static final float SOFT_SINK = 0.14F;
	private static final float SOFT_SINK_MORE = 0.14F;

	/** When each player's landing started (nanoseconds), and how hard it was. */
	private static final Map<Integer, float[]> LANDINGS = new HashMap<>();

	/** A landing just happened for this player (from the world). */
	public static void start(final int entityId, final float power) {
		synchronized (LANDINGS) {
			LANDINGS.put(entityId, new float[] {secondsNow(), power, 0.0F});
		}
	}

	/** A soft landing just happened for this player (your own, as you land; anyone else's, from the world). */
	public static void startSoft(final int entityId, final float power) {
		synchronized (LANDINGS) {
			final float[] now = LANDINGS.get(entityId);
			if (now != null && now[2] == 0.0F) {
				return; // a superhero landing is showing: that's the landing
			}
			LANDINGS.put(entityId, new float[] {secondsNow(), power, 1.0F});
		}
	}

	/** Game time in seconds (stops while the game is paused, and keeps step with the game when it runs slow). */
	private static float secondsNow() {
		final net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		if (minecraft.level == null) {
			return 0.0F;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		return (float) (((minecraft.level.getGameTime() % 2000000L) + partial) / 20.0);
	}

	/** The pose for this player right now; {@code moving}: they're walking, which cuts the hold short. */
	public static Pose of(final int entityId, final boolean moving) {
		final float[] landing;
		synchronized (LANDINGS) {
			landing = LANDINGS.get(entityId);
		}
		if (landing == null) {
			return Pose.NONE;
		}
		float t = secondsNow() - landing[0];
		if (landing[2] != 0.0F) {
			// the soft landing: down and straight back up
			if (t < 0.0F || t > SOFT_DOWN + SOFT_UP) {
				synchronized (LANDINGS) {
					LANDINGS.remove(entityId);
				}
				return Pose.NONE;
			}
			final float give = t < SOFT_DOWN ? smooth(t / SOFT_DOWN) : 1.0F - smooth((t - SOFT_DOWN) / SOFT_UP);
			return new Pose(give, 1.0F, landing[1], true);
		}
		if (t < 0.0F || t > DROP + HOLD + RISE) {
			synchronized (LANDINGS) {
				LANDINGS.remove(entityId);
			}
			return Pose.NONE;
		}
		if (moving && t > DROP + 0.15F && t < DROP + HOLD) {
			// walking off: skip the rest of the hold
			landing[0] -= DROP + HOLD - t;
			t = DROP + HOLD;
		}
		final float amount;
		if (t < DROP) {
			amount = smooth(t / DROP);
		} else if (t < DROP + HOLD) {
			amount = 1.0F;
		} else {
			amount = 1.0F - smooth((t - DROP - HOLD) / RISE);
		}
		// the look up: the head lifts near the end of the hold
		final float headUp = smooth((t - DROP - HOLD * 0.6F) / (HOLD * 0.3F));
		return new Pose(amount, headUp, landing[1], false);
	}

	/** How far the whole body is lowered right now (blocks, at normal size). */
	public static float sink(final Pose pose) {
		return pose.soft ? (SOFT_SINK + SOFT_SINK_MORE * pose.power) * pose.amount : SINK * pose.amount;
	}

	/**
	 * Once the game has posed a player: down on the right knee (that leg back along the ground), the left foot planted in
	 * front, leaning forward, right fist on the ground, left arm swept back and out, head down (then up).
	 */
	public static void pose(final HumanoidModel<?> model, final HumanoidRenderState state, final Pose pose) {
		if (pose.soft) {
			softPose(model, pose);
			return;
		}
		kneel(model, pose.amount, pose.headUp, state.swingAnimation <= 0.0F && !state.isUsingItem);
	}

	/**
	 * The one-knee pose itself, {@code a} of the way in (0 to 1), the head {@code headUp} of the way back up; with
	 * {@code armsFree} the fist goes to the ground and the other arm sweeps back. Shared: every one-knee landing in the pack
	 * is drawn this way (Andy's nanite picks D2 and Q7; the Rig's landing, RigPose's KNEE, too).
	 */
	public static void kneel(final HumanoidModel<?> model, final float a, final float headUp, final boolean armsFree) {
		// lean forward like crouching, with the hips and shoulders shifted the way the game does it for a crouch
		model.body.xRot = Mth.lerp(a, model.body.xRot, 0.5F);
		model.body.y = Mth.lerp(a, model.body.y, 3.2F);
		model.head.y = Mth.lerp(a, model.head.y, 4.2F);
		model.rightArm.y = Mth.lerp(a, model.rightArm.y, 5.2F);
		model.leftArm.y = Mth.lerp(a, model.leftArm.y, 5.2F);
		model.rightLeg.y = Mth.lerp(a, model.rightLeg.y, 12.2F);
		model.leftLeg.y = Mth.lerp(a, model.leftLeg.y, 12.2F);
		model.rightLeg.z = Mth.lerp(a, model.rightLeg.z, 4.0F);
		model.leftLeg.z = Mth.lerp(a, model.leftLeg.z, 4.0F);
		// one knee down: the right leg back along the ground; the left foot planted out in front
		model.rightLeg.xRot = Mth.lerp(a, model.rightLeg.xRot, 1.15F);
		model.rightLeg.yRot = Mth.lerp(a, model.rightLeg.yRot, 0.0F);
		model.rightLeg.zRot = Mth.lerp(a, model.rightLeg.zRot, 0.08F);
		model.leftLeg.xRot = Mth.lerp(a, model.leftLeg.xRot, -0.75F);
		model.leftLeg.yRot = Mth.lerp(a, model.leftLeg.yRot, 0.0F);
		model.leftLeg.zRot = Mth.lerp(a, model.leftLeg.zRot, -0.12F);
		if (armsFree) {
			// the right fist on the ground in front; the left arm swept back and out
			model.rightArm.xRot = Mth.lerp(a, model.rightArm.xRot, -0.95F);
			model.rightArm.yRot = Mth.lerp(a, model.rightArm.yRot, 0.0F);
			model.rightArm.zRot = Mth.lerp(a, model.rightArm.zRot, 0.12F);
			model.leftArm.xRot = Mth.lerp(a, model.leftArm.xRot, 0.85F);
			model.leftArm.yRot = Mth.lerp(a, model.leftArm.yRot, 0.0F);
			model.leftArm.zRot = Mth.lerp(a, model.leftArm.zRot, -0.95F);
		}
		// head down, then the look up
		final float down = Mth.lerp(headUp, 0.85F, -0.15F);
		model.head.xRot = Mth.lerp(a, model.head.xRot, down);
		model.head.yRot = Mth.lerp(a, model.head.yRot, 0.0F);
	}

	/**
	 * The soft landing's give: most of the way into a crouch (hips back, shoulders forward), arms out a little for
	 * balance. The body sinking with it (see {@link #sink}) is what makes the knees look bent.
	 */
	private static void softPose(final HumanoidModel<?> model, final Pose pose) {
		final float a = pose.amount * (0.65F + 0.35F * pose.power);
		model.body.xRot = Mth.lerp(a, model.body.xRot, 0.45F);
		model.body.y = Mth.lerp(a, model.body.y, 3.2F);
		model.head.y = Mth.lerp(a, model.head.y, 4.2F);
		model.rightArm.y = Mth.lerp(a, model.rightArm.y, 5.2F);
		model.leftArm.y = Mth.lerp(a, model.leftArm.y, 5.2F);
		model.rightLeg.y = Mth.lerp(a, model.rightLeg.y, 12.2F);
		model.leftLeg.y = Mth.lerp(a, model.leftLeg.y, 12.2F);
		model.rightLeg.z = Mth.lerp(a, model.rightLeg.z, 4.0F);
		model.leftLeg.z = Mth.lerp(a, model.leftLeg.z, 4.0F);
		model.rightArm.zRot += 0.3F * a;
		model.leftArm.zRot -= 0.3F * a;
	}

	/** In first person: how far the view dips as you land (blocks). */
	public static float viewDip(final Pose pose) {
		return pose.soft ? pose.amount * (0.16F + 0.14F * pose.power) : pose.amount * (0.5F + 0.15F * pose.power);
	}

	private static float smooth(final float x) {
		final float c = Mth.clamp(x, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/** The pose of the player whose eyes the camera is (for the first-person dip), or none. */
	public static Pose own(final net.minecraft.world.entity.@Nullable Entity entity) {
		return entity == null ? Pose.NONE : of(entity.getId(), entity.getDeltaMovement().horizontalDistanceSqr() > 0.004);
	}
}
