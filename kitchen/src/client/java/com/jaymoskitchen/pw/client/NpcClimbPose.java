package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.freerun.moves.NpcClimb;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;

/**
 * An NPC getting up a wall ({@link NpcClimb}), for everyone: squared to the wall all the way. Pulling itself up over the
 * edge it leans in over it as a player's climb does, and on a body built like a player's ({@link HumanoidModel}: villagers
 * of Minecraft Comes Alive, zombies, skeletons, piglins) the player's own mantle clip plays on the arms and legs
 * ({@link LedgePose#pose}). Before that, on a higher wall: the arms thrown up for the edge in the jump, hand over hand up
 * the face with the knees stepping (the climb), and the player's hang from the edge (arms up on it, legs dangling) while
 * the hands take hold. Others (an illager's crossed-arm body) only lean in.
 */
public final class NpcClimbPose {
	/** How far the body leans in over the edge at the most (degrees), as the player's climb. */
	static final float LEAN_DEGREES = LedgePose.CLIMB_LEAN_DEGREES;
	/** Up the face: radians of the hands' turn per block climbed, how far a hand comes down off its hold, and the knee's step (radians). */
	static final float CLIMB_STRIDE = 4.5F, HAND_DROP = 0.9F, KNEE_STEP = -0.9F;

	/** What part of the climb a body is in, and how far through it (0-1), with its age (ticks) for the sway. */
	record Climb(Part part, float progress, float time) {
	}

	enum Part {
		JUMP, FACE, HANG, PULL
	}

	private static final RenderStateDataKey<Climb> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:npc_climb");

	/** Whether this render state is in an NPC wall climb. */
	public static boolean active(LivingEntityRenderState state) {
		return state.getData(KEY) != null;
	}

	private NpcClimbPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (entity instanceof Avatar) {
			return;
		}
		NpcClimb.Pull pull = entity.getAttached(NpcClimb.PULL);
		if (pull == null) {
			state.setData(KEY, null);
			return;
		}
		float t = entity.level().getGameTime() - pull.start() + partialTicks;
		Climb climb;
		if (t < pull.jump()) {
			climb = new Climb(Part.JUMP, t / Math.max(1, pull.jump()), t);
		} else if (t < pull.jump() + pull.wall()) {
			climb = new Climb(Part.FACE, (t - pull.jump()) / Math.max(1, pull.wall()), t);
		} else if (t < pull.before()) {
			climb = new Climb(Part.HANG, (t - pull.jump() - pull.wall()) / Math.max(1, pull.hang()), t);
		} else {
			climb = new Climb(Part.PULL, com.jaymoskitchen.KMth.clamp((t - pull.before()) / Math.max(1, pull.ticks()), 0.0F, 1.0F), t);
		}
		float head = state.bodyRot + state.yRot;
		state.bodyRot = pull.direction().toYRot();
		state.yRot = com.jaymoskitchen.KMth.clamp(Mth.wrapDegrees(head - state.bodyRot), -70.0F, 70.0F);
		state.walkAnimationSpeed = 0.0F;
		state.setData(KEY, climb);
	}

	/** After the body faces its way: pulling up, the lean in over the edge, most as the knee comes up, upright again to stand. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		if (state instanceof AvatarRenderState) {
			return;
		}
		Climb climb = state.getData(KEY);
		if (climb == null || climb.part() != Part.PULL) {
			return;
		}
		float lean = Mth.sin(Mth.PI * Math.min(1.0F, climb.progress() / 0.9F));
		poseStack.translate(0.0F, 0.9F, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -LEAN_DEGREES * lean);
		poseStack.translate(0.0F, -0.9F, 0.0F);
	}

	/** Right after the model animates: the arms and legs for the part of the climb it's in. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (renderState instanceof AvatarRenderState || !(renderState instanceof LivingEntityRenderState state)
			|| !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Climb climb = state.getData(KEY);
		if (climb == null) {
			return;
		}
		switch (climb.part()) {
			case PULL -> LedgePose.pose(h, new LedgePose.State(climb.progress(), climb.time(), false, 0.0F), 1.0F);
			case HANG -> LedgePose.pose(h, new LedgePose.State(-1.0F, climb.time(), false, 0.0F), climb.progress() * 0.2F);
			case JUMP -> {
				// the arms thrown up for the edge as the body leaves the ground
				float up = climb.progress();
				h.body.xRot = 0.0F;
				set(h.rightArm, LedgePose.ARM_UP * up, 0.0F, LedgePose.ARM_SPREAD);
				set(h.leftArm, LedgePose.ARM_UP * up, 0.0F, -LedgePose.ARM_SPREAD);
				set(h.rightLeg, 0.3F * up, 0.0F, 0.04F);
				set(h.leftLeg, -0.2F * up, 0.0F, -0.04F);
			}
			case FACE -> {
				// hand over hand: one hand reaches for the next hold as the other pulls down, the opposite knee steps up
				float phase = climb.time() * (float)NpcClimb.speedOf() * CLIMB_STRIDE;
				float right = Mth.sin(phase), left = -right;
				h.body.xRot = 0.0F;
				set(h.rightArm, LedgePose.ARM_UP + HAND_DROP * Math.max(0.0F, right), 0.0F, LedgePose.ARM_SPREAD);
				set(h.leftArm, LedgePose.ARM_UP + HAND_DROP * Math.max(0.0F, left), 0.0F, -LedgePose.ARM_SPREAD);
				set(h.rightLeg, KNEE_STEP * Math.max(0.0F, left), 0.0F, 0.04F);
				set(h.leftLeg, KNEE_STEP * Math.max(0.0F, right), 0.0F, -0.04F);
			}
		}
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
