package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CampNights;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * How a camp's people sleep at night ({@link CampNights#ASLEEP}): lying on their side on the ground, knees drawn up a little,
 * an arm under the head, breathing slow ({@link CampNights#LIE}); or nodded off where they sit, head on the chest, hands
 * slack in the lap ({@link CampNights#DOZE}). The lying is turned on the pose stack ({@code LassoLyingMixin}); the limbs are
 * laid over the model right after it's posed, like the other poses here.
 */
public final class CampSleepPose {
	/** This frame's {kind, age in ticks, entity id} for a sleeper, on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:camp_sleep");
	/** Lying on its side: lifted this share of its width off the ground, so it doesn't sink in; dropped this much off a seat. */
	static final float LIE_LIFT = 0.45F, SEAT_DROP = 0.25F;

	private CampSleepPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer kind = entity.getAttached(CampNights.ASLEEP);
		state.setData(KEY, kind == null || kind <= 0 ? null : new float[] {kind, entity.tickCount + partialTicks, entity.getId(), entity.isPassenger() ? 1.0F : 0.0F});
	}

	/** After the body's been turned to face its way: a sleeper lying down is laid on their side. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] data = state.getData(KEY);
		if (data == null || (int)data[0] != CampNights.LIE || state.deathTime > 0.0F) {
			return;
		}
		float height = state.boundingBoxHeight / Math.max(entityScale, 0.01F);
		float width = state.boundingBoxWidth / Math.max(entityScale, 0.01F);
		float side = ((int)data[2] & 1) == 0 ? 1.0F : -1.0F;
		poseStack.translate(side * height * 0.5F, width * LIE_LIFT - (data[3] > 0.0F ? SEAT_DROP : 0.0F), 0.0F);
		poseStack.rotate(Axis.ZP.rotationDegrees(side * 90.0F));
	}

	/** Right after a model was posed for this state. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m) || living.deathTime > 0.0F) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		float age = data[1];
		float breath = Mth.sin(age * 0.08F + data[2]) * 0.03F;
		if ((int)data[0] == CampNights.LIE) {
			// curled a little on the side, an arm under the head, the other slack across the body
			set(m.rightLeg, -0.35F, 0.0F, 0.02F);
			set(m.leftLeg, -0.5F, 0.0F, -0.02F);
			set(m.rightArm, -2.6F, 0.0F, 0.15F);
			set(m.leftArm, -0.55F + breath, 0.45F, 0.0F);
			m.head.xRot = 0.1F;
			m.head.yRot = 0.0F;
			m.head.zRot = 0.0F;
			m.body.xRot = breath * 0.5F;
		} else {
			// nodded off sitting: legs out, hands slack in the lap, head down on the chest, a slow nod
			set(m.rightLeg, -1.45F, 0.1F, 0.0F);
			set(m.leftLeg, -1.45F, -0.1F, 0.0F);
			set(m.rightArm, -0.5F + breath, -0.25F, 0.0F);
			set(m.leftArm, -0.5F + breath, 0.25F, 0.0F);
			m.head.xRot = 0.75F + breath * 3.0F;
			m.head.yRot = 0.0F;
			m.head.zRot = 0.08F;
		}
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
