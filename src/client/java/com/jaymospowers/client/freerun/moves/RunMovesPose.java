package com.jaymospowers.client.freerun.moves;

import com.jaymospowers.freerun.moves.Breach;
import com.jaymospowers.freerun.moves.BulletJump;
import com.jaymospowers.freerun.moves.Leap;
import com.jaymospowers.freerun.moves.LongJump;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.freerun.moves.SkyDive;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The running and falling moves ({@link RunMoves}) as everyone sees them, from the synced {@link RunMoves#POSE} and
 * {@link SkyDive#ACTIVE}:
 * <ul>
 * <li>Long jump: the arms swing up and over, the legs reach out ahead together, the body leaning into the leap.</li>
 * <li>Safety tap: a deep crouch on landing, knees taking it, arms out in front for balance.</li>
 * <li>Breach leap: out of the water head first, the water's clean dive ({@code DivePose}) tipped along the leap.</li>
 * <li>Sky dive: laid out flat, belly to the ground, arms and legs spread wide, head up to see where it's going.</li>
 * <li>Leap into prone: the body is already lying flat (the crawl's pose, set the moment of the dive); the arms reach out ahead, the legs trail together.</li>
 * <li>Bullet jump: a dart tipped along the launch, arms swept back flat to the sides, legs trailing together, the knees
 * tucking as it comes down.</li>
 * </ul>
 * Laid over the model after the fall's own flailing ({@code FreefallPose}) and before any power's pose, which wins.
 */
public final class RunMovesPose {
	// ===== the knobs ================================================================================================
	/** How long the safety tap's crouch shows (ticks). */
	static final int SAFETY_TICKS = 10;
	/** The safety tap: how far the body drops (blocks) and tips forward (degrees). */
	static final float SAFETY_DROP = 0.3F, SAFETY_LEAN = 25.0F;
	/** The long jump's lean into the leap (degrees). */
	static final float LONG_LEAN = 15.0F;
	/** The breach leap's tip forward from upright (degrees): 90 plus the look's pitch (negative looking up), kept between these. */
	static final float BREACH_TIP_MIN = 25.0F, BREACH_TIP_MAX = 80.0F;
	/** The bullet jump's tip forward from upright, as the breach's (degrees), and how far it turns about its length over the jump. */
	static final float BULLET_TIP_MIN = 20.0F, BULLET_TIP_MAX = 85.0F, BULLET_SPIN = 40.0F;
	/** The sky dive's tilt (degrees: 90 is flat) and how fast it eases in (share a tick). */
	static final float SKY_TILT = 82.0F, SKY_EASE = 0.15F;
	// ================================================================================================================

	public static final int SKY = 100;
	/** (Track 5) The knees and elbows: the long jump's tuck at its height, the safety tap's landing, the sky dive's arch (radians). */
	static final float LONG_JUMP_KNEE = 1.3F, SAFETY_KNEE = 1.1F, SKY_KNEE = 0.5F, SKY_ELBOW = 0.6F, BULLET_KNEE = 0.9F;

	/** {@code kind}: {@link RunMoves#LONG_JUMP}, {@link RunMoves#SAFETY_TAP} or {@link #SKY}; {@code e}: how far in (0-1). */
	public record Move(int kind, float age, float time, float e) {
	}

	public static final RenderStateDataKey<Move> KEY = RenderStateDataKey.create(() -> "jaymospowers:run_move");

	private RunMovesPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Move move = entity instanceof Player player ? move(player, partialTicks) : null;
		state.setData(KEY, move);
		if (move != null && move.kind() == SKY) {
			// spread out, not flailing (nor Leap of Faith's head-first dive)
			state.setData(com.jaymospowers.client.FreefallPose.KEY, null);
		}
	}

	private static @Nullable Move move(Player player, float partialTicks) {
		float time = player.tickCount + partialTicks;
		if (SkyDive.active(player)) {
			return new Move(SKY, 0.0F, time, 1.0F);
		}
		long[] pose = RunMoves.pose(player);
		if (pose == null) {
			return null;
		}
		float age = (float)(player.level().getGameTime() - pose[1]) + partialTicks;
		int kind = (int)pose[0];
		int length = kind == RunMoves.LONG_JUMP ? LongJump.POSE_TICKS : kind == RunMoves.SAFETY_TAP ? SAFETY_TICKS : kind == RunMoves.BREACH ? Breach.POSE_TICKS
			: kind == RunMoves.LEAP ? Leap.POSE_TICKS : kind == RunMoves.BULLET_JUMP ? BulletJump.POSE_TICKS : 0;
		if (age < 0.0F || age >= length || (kind == RunMoves.LEAP || kind == RunMoves.BULLET_JUMP) && player.onGround() && age > 2.0F) {
			return null;
		}
		if (kind == RunMoves.LEAP) {
			// held through the whole dive, in over two ticks, until the landing
			float in = Math.min(1.0F, age / 2.0F);
			return new Move(kind, age, time, in * in * (3.0F - 2.0F * in));
		}
		// in over two ticks, out over the last three
		float e = Math.min(1.0F, Math.min(age / 2.0F, (length - age) / 3.0F));
		return new Move(kind, age, time, e * e * (3.0F - 2.0F * e));
	}

	static @Nullable Move move(LivingEntityRenderState state) {
		return state.deathTime > 0.0F ? null : state.getData(KEY);
	}

	/** After the body faces its way: the lean, the crouch's drop, the dive laid flat. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Move m = move(state);
		if (m == null) {
			return;
		}
		float middle = state.boundingBoxHeight / Math.max(entityScale, 0.01F) * 0.5F;
		switch (m.kind()) {
			case SKY -> {
				poseStack.translate(0.0F, middle, 0.0F);
				// a negative turn about X tips the top forward
				poseStack.rotateDegrees(Axis.XP, -SKY_TILT + Mth.sin(m.time() * 0.2F) * 3.0F);
				poseStack.rotateDegrees(Axis.ZP, Mth.sin(m.time() * 0.13F) * 4.0F);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case RunMoves.SAFETY_TAP -> {
				poseStack.translate(0.0F, -SAFETY_DROP * m.e(), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -SAFETY_LEAN * m.e());
			}
			case RunMoves.BREACH -> {
				// the body along the leap: upright is 90 degrees up, so looking up 30 degrees past level is a 60 degree tip
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -Mth.clamp(90.0F + state.xRot, BREACH_TIP_MIN, BREACH_TIP_MAX) * m.e());
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case RunMoves.LONG_JUMP -> {
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -LONG_LEAN * m.e());
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case RunMoves.BULLET_JUMP -> {
				// along the launch, as the breach is along its leap, with a quarter turn about its length that eases out
				float share = Mth.clamp(m.age() / BulletJump.POSE_TICKS, 0.0F, 1.0F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -Mth.clamp(90.0F + state.xRot, BULLET_TIP_MIN, BULLET_TIP_MAX) * m.e());
				poseStack.rotateDegrees(Axis.YP, BULLET_SPIN * Mth.sin(share * Mth.HALF_PI) * m.e());
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			default -> {
			}
		}
	}

	/** After the model animates: the limbs of each move. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Move m = move(living);
		if (m == null) {
			return;
		}
		float e = m.e(), t = m.time();
		switch (m.kind()) {
			case SKY -> {
				// spread wide, the arms a little forward of the shoulders, fluttering in the wind
				float flutter = Mth.sin(t * 0.9F) * 0.06F;
				set(h.rightArm, -0.35F + flutter, 0.0F, 1.45F, e);
				set(h.leftArm, -0.35F - flutter, 0.0F, -1.45F, e);
				set(h.rightLeg, 0.3F, 0.0F, 0.4F + flutter, e);
				set(h.leftLeg, 0.3F, 0.0F, -0.4F - flutter, e);
				// laid flat: looking up from the body is looking ahead
				h.head.xRot = Mth.lerp(e, h.head.xRot, -1.2F);
			}
			case RunMoves.BREACH -> com.jaymospowers.client.water.DivePose.cleanDive(h, e);
			case RunMoves.SAFETY_TAP -> {
				set(h.rightArm, -1.0F, 0.0F, 0.3F, e);
				set(h.leftArm, -1.0F, 0.0F, -0.3F, e);
				set(h.rightLeg, -1.1F, 0.0F, 0.15F, e);
				set(h.leftLeg, -1.1F, 0.0F, -0.15F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, -0.2F);
			}
			case RunMoves.LEAP -> {
				// superman: the arms reach out ahead along the lying body, the legs trail together
				set(h.rightArm, -3.0F, 0.0F, 0.12F, e);
				set(h.leftArm, -3.0F, 0.0F, -0.12F, e);
				set(h.rightLeg, 0.1F, 0.0F, 0.03F, e);
				set(h.leftLeg, 0.1F, 0.0F, -0.03F, e);
			}
			case RunMoves.BULLET_JUMP -> {
				// a dart: arms swept back flat along the sides, legs together trailing, head up along the flight
				set(h.rightArm, 0.55F, 0.0F, 0.35F, e);
				set(h.leftArm, 0.55F, 0.0F, -0.35F, e);
				set(h.rightLeg, 0.2F, 0.0F, 0.02F, e);
				set(h.leftLeg, 0.2F, 0.0F, -0.02F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, -0.9F);
			}
			case RunMoves.LONG_JUMP -> {
				// the arms wheel up and over and back down; the legs come up together to reach for the far side
				float share = Mth.clamp(m.age() / LongJump.POSE_TICKS, 0.0F, 1.0F);
				float arm = -3.0F + share * 3.6F;
				set(h.rightArm, arm, 0.0F, 0.25F, e);
				set(h.leftArm, arm, 0.0F, -0.25F, e);
				float legs = -0.2F - Mth.sin(share * Mth.PI) * 1.1F;
				set(h.rightLeg, legs, 0.0F, 0.05F, e);
				set(h.leftLeg, legs, 0.0F, -0.05F, e);
			}
			default -> {
				return;
			}
		}
		h.hat.xRot = h.head.xRot;
	}

	/**
	 * (Parkour animations, track 5) Last thing before the model is drawn: the long jump's knees tucking in flight and
	 * reaching out again for the far side; the safety tap's knees bent as it lands low; the sky dive's arched spread,
	 * knees and elbows a little bent.
	 */
	public static void bendLimbs(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h) || living.deathTime > 0.0F) {
			return;
		}
		Move m = living.getData(KEY);
		if (m == null) {
			return;
		}
		float knee, elbow = 0.0F;
		switch (m.kind()) {
			case RunMoves.LONG_JUMP -> knee = LONG_JUMP_KNEE * Mth.sin(Mth.clamp(m.age() / LongJump.POSE_TICKS, 0.0F, 1.0F) * Mth.PI) * m.e();
			case RunMoves.SAFETY_TAP -> knee = SAFETY_KNEE * m.e();
			// straight in the dart, tucking over its last half to land on
			case RunMoves.BULLET_JUMP -> knee = BULLET_KNEE * Mth.clamp(m.age() / BulletJump.POSE_TICKS * 2.0F - 1.0F, 0.0F, 1.0F) * m.e();
			case SKY -> {
				knee = SKY_KNEE * m.e();
				elbow = SKY_ELBOW * m.e();
			}
			default -> {
				return;
			}
		}
		com.jaymospowers.client.KneeBend.bend(h.rightLeg, knee);
		com.jaymospowers.client.KneeBend.bend(h.leftLeg, knee);
		com.jaymospowers.client.KneeBend.bend(h.rightArm, -elbow, 4.0F, false);
		com.jaymospowers.client.KneeBend.bend(h.leftArm, -elbow, 4.0F, false);
	}

	private static void set(ModelPart part, float x, float y, float z, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, x);
		part.yRot = Mth.lerp(amount, part.yRot, y);
		part.zRot = Mth.lerp(amount, part.zRot, z);
	}
}
