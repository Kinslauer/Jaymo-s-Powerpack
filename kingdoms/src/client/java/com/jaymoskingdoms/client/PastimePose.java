package com.jaymoskingdoms.client;

import com.jaymoskingdoms.WayfarerDays;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * A wayfarer at their pastime ({@link WayfarerDays#DOING}), drawn like {@link CaptivePose}:
 * <ul>
 * <li>{@link WayfarerDays#READ}: sat (on a ground seat), legs out together, the book held up in both hands, head bent to it.</li>
 * <li>{@link WayfarerDays#SIT}: sat, legs out, hands back on the ground behind, head turning as they look about.</li>
 * <li>{@link WayfarerDays#SQUAT}: down and up on the spot, the body dropping as the thighs come forward, arms held out.</li>
 * <li>{@link WayfarerDays#PLAY}: standing with the lute across them, one hand up its neck, the other strumming.</li>
 * </ul>
 * A jog is the walk at a run, drawn as it is. Arm turns are the model's (radians): x forward and up from hanging
 * (negative), y in across the chest (right arm: negative), z out to the side (right arm: positive).
 */
public final class PastimePose {
	/** This frame's {doing, age in ticks}, on the render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:pastime_pose");
	/** How far down a squat goes (blocks, at scale 1), and how fast (radians a tick). */
	static final float SQUAT_DROP = 0.4F, SQUAT_SPEED = 0.16F;
	/** Legs out in front, sitting. */
	static final float LEGS_OUT = -1.45F;

	private PastimePose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer doing = entity.getAttached(WayfarerDays.DOING);
		if (doing != null && doing != WayfarerDays.NONE && doing != WayfarerDays.JOG) {
			state.setData(KEY, new float[] {doing, entity.tickCount + partialTicks + (entity.getId() % 37)});
		}
	}

	/** How far into a squat (0 standing, 1 all the way down). */
	private static float squat(float age) {
		return (1.0F - Mth.cos(age * SQUAT_SPEED)) * 0.5F;
	}

	/** (after {@code setupRotations}) Down into the squat. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] data = state.getData(KEY);
		if (data != null && (int)data[0] == WayfarerDays.SQUAT) {
			poseStack.translate(0.0F, -SQUAT_DROP * squat(data[1]), 0.0F);
		}
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		float age = data[1];
		switch ((int)data[0]) {
			case WayfarerDays.READ -> {
				set(m.rightLeg, LEGS_OUT, 0.08F, 0.03F);
				set(m.leftLeg, LEGS_OUT, -0.08F, -0.03F);
				// the book held up before them, a small shift as a page is read across
				float shift = Mth.sin(age * 0.04F) * 0.04F;
				set(m.rightArm, -1.05F + shift, -0.38F, 0.0F);
				set(m.leftArm, -1.05F - shift, 0.38F, 0.0F);
				m.head.xRot = 0.45F;
				m.head.yRot = Mth.sin(age * 0.04F) * 0.12F;
			}
			case WayfarerDays.SIT -> {
				set(m.rightLeg, LEGS_OUT, 0.15F, 0.05F);
				set(m.leftLeg, LEGS_OUT, -0.15F, -0.05F);
				// leaning back on their hands
				set(m.rightArm, 0.45F, 0.0F, 0.25F);
				set(m.leftArm, 0.45F, 0.0F, -0.25F);
			}
			case WayfarerDays.SQUAT -> {
				float s = squat(age);
				set(m.rightLeg, -1.2F * s, 0.0F, 0.12F * s);
				set(m.leftLeg, -1.2F * s, 0.0F, -0.12F * s);
				set(m.rightArm, -1.5F * s, -0.1F, 0.0F);
				set(m.leftArm, -1.5F * s, 0.1F, 0.0F);
			}
			case WayfarerDays.PLAY -> {
				// the left hand up the lute's neck, the right strumming across the body
				float strum = Mth.sin(age * 0.6F) * 0.18F;
				set(m.leftArm, -0.95F, 0.55F, 0.0F);
				set(m.rightArm, -0.55F + strum, -0.6F, 0.0F);
				m.head.xRot = 0.3F;
				m.head.zRot = Mth.sin(age * 0.1F) * 0.08F;
			}
			default -> {
			}
		}
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
