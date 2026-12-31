package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.woodland.LogCarry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * Holding a log ({@link LogCarry#HOLDING}): on the shoulder, both hands up holding it there; across the arms, both forearms
 * under it at the waist, leaning back against its weight; dragging it walking backwards, both hands on its end, leaning back
 * as they haul; dragging it over the shoulder, both hands up on it and leaning into the pull. A swing turns both arms with
 * the log. Laid over the model right after it's posed, as {@link TreePushPose} is; in first person your bare hands are
 * where they hold it ({@link #firstPerson}).
 */
public final class LogCarryPose {
	/** How long the hands take to get to it (ticks). */
	static final float REACH_TICKS = 6.0F;
	/** The body's lean each hold (radians, forward positive): in the arms, dragged backwards, dragged over the shoulder. */
	static final float ARMS_LEAN = -0.08F, DRAG_BACK_LEAN = -0.18F, DRAG_OVER_LEAN = 0.32F;

	/** This frame's {hold, weight, swing (degrees, NaN none), age} for someone holding a log, on their render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:log_carry");

	/** Entity id -> the age (ticks) they took hold. */
	private static final Map<Integer, Float> STARTED = new HashMap<>();

	private LogCarryPose() {
	}

	/** Render-state extraction: a carrier's hold for this frame. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		state.setData(KEY, pose(entity, state.ageInTicks, partialTicks));
	}

	private static float[] pose(LivingEntity entity, float age, float partialTicks) {
		LogCarry.Holding holding = entity.getAttached(LogCarry.HOLDING);
		if (holding == null) {
			STARTED.remove(entity.getId());
			return null;
		}
		if (STARTED.size() > 256) {
			// (carriers that went out of sight holding one: forgotten)
			STARTED.clear();
		}
		float started = STARTED.computeIfAbsent(entity.getId(), k -> age);
		float weight = Mth.clamp((age - started) / REACH_TICKS, 0.0F, 1.0F);
		return new float[] {holding.hold(), weight * weight * (3.0F - 2.0F * weight), swing(entity, holding, partialTicks), age};
	}

	/** Where a swing has the log (degrees to the right of ahead) and how far into it (0 out of it), as {@link LogCarry} does. */
	static float swing(LivingEntity entity, LogCarry.Holding holding, float partialTicks) {
		if (holding.swingAt() <= 0L) {
			return Float.NaN;
		}
		double k = entity.level().getGameTime() + partialTicks - holding.swingAt();
		if (k < LogCarry.SWING_WIND) {
			return LogCarry.SWING_ARC * (float)(k / LogCarry.SWING_WIND);
		}
		if (k < LogCarry.SWING_WIND + LogCarry.SWING_SWEEP) {
			double f = (k - LogCarry.SWING_WIND) / LogCarry.SWING_SWEEP;
			return (float)Mth.lerp(f * f * (3.0 - 2.0 * f), LogCarry.SWING_ARC, -LogCarry.SWING_ARC);
		}
		return holding.giant() && k < LogCarry.SWING_WIND + LogCarry.SWING_SWEEP + LogCarry.SWING_BACK ? -LogCarry.SWING_ARC : Float.NaN;
	}

	/** Right after a model was posed for this state: the arms where they hold the log. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		float w = pose[1];
		float rx, ry, rz, lx, ly, lz, lean;
		if (!Float.isNaN(pose[2])) {
			// swinging: both arms out ahead with its foot in the hands, turned with it
			float turn = pose[2] * Mth.DEG_TO_RAD;
			rx = lx = -1.35F;
			ry = turn - 0.2F;
			ly = turn + 0.2F;
			rz = lz = 0.0F;
			lean = 0.1F;
			m.body.yRot = Mth.lerp(w, m.body.yRot, turn * 0.35F);
		} else {
			switch ((byte)pose[0]) {
				case LogCarry.SHOULDER -> {
					// both hands up on it, on the right shoulder: the right up beside the head, the left across to it
					rx = -2.85F;
					ry = 0.0F;
					rz = -0.1F;
					lx = -2.6F;
					ly = 0.0F;
					lz = -0.55F;
					lean = 0.0F;
				}
				case LogCarry.ARMS -> {
					// both forearms under it at the waist
					rx = lx = -0.95F;
					ry = -0.3F;
					ly = 0.3F;
					rz = lz = 0.0F;
					lean = ARMS_LEAN;
				}
				case LogCarry.DRAG_BACK -> {
					// both hands on its end, facing it, hauling
					rx = lx = -1.05F;
					ry = -0.18F;
					ly = 0.18F;
					rz = lz = 0.0F;
					lean = DRAG_BACK_LEAN;
				}
				default -> {
					// its end over the shoulder, both hands up on it, leaning into the pull
					rx = -2.7F;
					ry = 0.0F;
					rz = -0.15F;
					lx = -2.45F;
					ly = 0.0F;
					lz = -0.6F;
					lean = DRAG_OVER_LEAN;
				}
			}
		}
		m.rightArm.xRot = Mth.lerp(w, m.rightArm.xRot, rx);
		m.rightArm.yRot = Mth.lerp(w, m.rightArm.yRot, ry);
		m.rightArm.zRot = Mth.lerp(w, m.rightArm.zRot, rz);
		m.leftArm.xRot = Mth.lerp(w, m.leftArm.xRot, lx);
		m.leftArm.yRot = Mth.lerp(w, m.leftArm.yRot, ly);
		m.leftArm.zRot = Mth.lerp(w, m.leftArm.zRot, lz);
		m.body.xRot += lean * w;
	}

	/**
	 * First person, while you hold a log: how far your hands are on it (0 not holding), with {@code poseStack} moved for the
	 * {@code arm} about to be drawn: up by the log on your shoulder, low and in under it in your arms, out on its end dragging.
	 */
	public static float firstPerson(PoseStack poseStack, HumanoidArm arm, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return 0.0F;
		}
		float age = minecraft.player.tickCount + partialTicks;
		float[] pose = pose(minecraft.player, age, partialTicks);
		if (pose == null) {
			return 0.0F;
		}
		float w = pose[1], side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		if (!Float.isNaN(pose[2])) {
			poseStack.translate(-side * 0.14F * w, 0.08F * w, -0.25F * w);
			poseStack.rotate(Axis.YP.rotationDegrees(-pose[2] * 0.6F * w));
			return w;
		}
		switch ((byte)pose[0]) {
			// (right of the screen, both hands raised to the log by your head)
			case LogCarry.SHOULDER -> {
				poseStack.translate((side > 0.0F ? 0.04F : 0.5F) * w, 0.42F * w, 0.05F * w);
				poseStack.rotate(Axis.XP.rotationDegrees(-25.0F * w));
			}
			case LogCarry.ARMS -> {
				poseStack.translate(-side * 0.12F * w, -0.08F * w, -0.12F * w);
				poseStack.rotate(Axis.XP.rotationDegrees(18.0F * w));
			}
			case LogCarry.DRAG_BACK -> {
				poseStack.translate(-side * 0.15F * w, 0.02F * w, -0.22F * w);
				poseStack.rotate(Axis.XP.rotationDegrees(10.0F * w));
			}
			default -> {
				poseStack.translate((side > 0.0F ? 0.06F : 0.45F) * w, 0.36F * w, 0.12F * w);
				poseStack.rotate(Axis.XP.rotationDegrees(-30.0F * w));
			}
		}
		return w;
	}
}
