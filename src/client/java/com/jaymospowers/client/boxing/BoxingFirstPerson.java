package com.jaymospowers.client.boxing;

import com.jaymospowers.boxing.Boxing;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A boxer's own arms seen from their own eyes, where First-person Model draws the body in first person (Andy, 2026-12-19:
 * "unarmed attacks are not visible in first person"). The vanilla hands are put away while you fight with the body shown
 * ({@code BodyFirstPersonHandMixin}), so the body's own arms carry the stance and the punches; but that body is drawn a
 * quarter block behind the camera, so its shoulders sit well under and behind your eyes, and a punch thrown level from
 * them, as everyone else sees it, passed under the bottom of the screen: only the swing's trail showed. For that one draw
 * of your own body, after {@link BoxingPoses} has posed it: both shoulders come up and forward toward the eyes (the guard's
 * fists at the bottom of the view, as the vanilla hands' guard stands), and the punching arm, as it goes out, turns from
 * the stance's line onto the line from its shoulder to where you are looking, so the fist travels into the middle of the
 * view and lands where the blow lands. A straight goes all the way onto it; a hook or a rising punch keeps its own arc
 * and is only drawn toward it. Everyone else (and you in third person) still see the punch as it is posed.
 */
public final class BoxingFirstPerson {
	/** Both shoulders, in first person: raised and brought forward toward the eyes (model pixels). */
	static final float LIFT = 1.0F, AHEAD = 3.0F;
	/**
	 * The punching shoulder's further reach at full extension (model pixels). Andy (2026-12-20): "the arms barely extend
	 * during punches": with the body drawn a quarter block behind the eyes, 2 pixels left the fist hardly past the camera at
	 * full reach; the shoulder now drives on well ahead with it, as a punch's does.
	 */
	static final float PUNCH_AHEAD = 6.0F;
	/**
	 * How far under the middle of the view the fist is aimed (model pixels at {@link #AIM_DISTANCE}): the arm rises a
	 * little less than straight at the crosshair, so you look along the top of the forearm to the fist (straight at it,
	 * you'd look into the cut end of the arm, which First-person Model's body has open, {@code FirstPersonTrim}).
	 */
	static final float AIM_DROP = 7.0F;
	/** Where your eyes are in your own body's model in first person (model pixels: y down from the neck, z ahead negative): First-person Model draws the body 0.25 blocks behind the camera, eye height 1.62, the model scaled 0.9375. */
	static final float EYE_Y = 24.0F - 1.62F / 0.9375F * 16.0F, EYE_Z = -0.25F / 0.9375F * 16.0F;
	/** How far ahead of the eyes the punch is aimed (model pixels, about two and a half blocks). */
	static final float AIM_DISTANCE = 40.0F;
	/** How much of the way onto the aim line each kind of punch is turned at full reach: a straight, and a hook or rising punch (its arc kept). */
	static final float STRAIGHT_AIM = 1.0F, ARC_AIM = 0.45F;

	private BoxingFirstPerson() {
	}

	/**
	 * Frames the boxer's arms on {@code model} (your own body, drawn in first person) for your eyes: {@code punching} is the
	 * arm throwing {@code punch} (null when none is), {@code out} how far it is out (0 home to 1 at full reach).
	 */
	static void frame(HumanoidModel<?> model, HumanoidRenderState state, @Nullable ModelPart punching, Boxing.@Nullable Punch punch, float out) {
		// the finishing push moves the view in (HitWeightClient): the fists come along so they stay where they were seen
		float push = com.jaymospowers.client.combat.HitWeightClient.push(net.minecraft.client.Minecraft.getInstance().getDeltaTracker()
			.getGameTimeDeltaPartialTick(false)) / 0.9375F * 16.0F;
		for (ModelPart arm : new ModelPart[] {model.rightArm, model.leftArm}) {
			arm.y -= LIFT;
			arm.z -= AHEAD + push;
		}
		if (punching == null || punch == null || punch.kick() || punch.turning() || out <= 0.0F) {
			return;
		}
		float reach = Mth.clamp(out, 0.0F, 1.0F);
		punching.z -= PUNCH_AHEAD * reach;
		float share = (punch.hook() || punch.rising() ? ARC_AIM : STRAIGHT_AIM) * reach;
		// where you look, from your eyes, in the body's model (it faces -z, y down): the head's turn off the body and its pitch
		float yaw = state.yRot * Mth.DEG_TO_RAD, pitch = state.xRot * Mth.DEG_TO_RAD;
		Vector3f look = new Vector3f(0.0F, 0.0F, -1.0F).rotateX(pitch).rotateY(yaw);
		Vector3f aim = new Vector3f(look).mul(AIM_DISTANCE).add(0.0F, EYE_Y + AIM_DROP, EYE_Z - push).sub(punching.x, punching.y, punching.z).normalize();
		// the arm hangs down its own +y: turned by yRot then xRot (ModelPart's order, no roll) onto aim
		float xRot = -(float) Math.acos(Mth.clamp(aim.y, -1.0F, 1.0F));
		float yRot = (float) Math.atan2(-aim.x, -aim.z);
		punching.xRot = turnLerp(share, punching.xRot, xRot);
		punching.yRot = turnLerp(share, punching.yRot, yRot);
		punching.zRot = Mth.lerp(share, punching.zRot, 0.0F);
	}

	/** An angle {@code amount} of the way from {@code a} to {@code b}, the short way round. */
	private static float turnLerp(float amount, float a, float b) {
		float d = b - a;
		d -= Mth.TWO_PI * Math.round(d / Mth.TWO_PI);
		return a + d * amount;
	}
}
