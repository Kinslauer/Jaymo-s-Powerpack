package com.jaymoskingdoms.client.spirits;

import com.jaymoskingdoms.spirits.Staggered;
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
 * Down on one knee after Grimsby's Pale Glaive ({@link Staggered#KNEE}; docs/Crowd-Fights-Plan.md, step 10), drawn for everyone:
 * the left knee on the ground, the right foot planted ahead, a hand on that knee and the other hanging, bent forward and
 * heaving, head low. It drops in over {@link #DROP} ticks and rises over {@link #RISE} as it ends. Only on a humanoid model;
 * anything else just stays where it is, held by the slowness.
 */
public final class KneePose {
	/** This frame's {how far down (0-1), age in ticks} on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:spirit_knee");
	/** Ticks to drop and to rise; how far the body comes down (blocks, at scale 1); its lean forward (degrees). */
	static final float DROP = 3.0F, RISE = 4.0F, SINK = 0.4F, LEAN = 18.0F;
	/** The hips over the feet when standing (blocks, at scale 1). */
	static final float HIP = 0.75F;

	private KneePose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Long until = entity.getAttached(Staggered.KNEE);
		float left = until == null ? 0.0F : until - (entity.level().getGameTime() + partialTicks);
		if (left <= 0.0F && com.jaymoskingdoms.client.MobAnimations.rebuilt(entity) && com.jaymoskingdoms.client.MobAnimations.postureBroken(entity)) {
			// (2026-12-09) a broken posture on a rig Fresh Animations rebuilds (a pillager): its Fiery kneel is left to FA, so it
			// goes down on the knee here, the whole body, held while it lasts (Andy: "they must be visibly in that mode")
			left = RISE;
		}
		if (left <= 0.0F || entity.isPassenger()) {
			// (up again: the next kneel drops in from standing)
			DOWN_SINCE.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		// how long it's been down: the attachment says when it ends, so the drop is timed from its first frame seen
		float age = entity.tickCount + partialTicks;
		Float since = DOWN_SINCE.get(entity.getId());
		if (since == null || since > age) {
			DOWN_SINCE.put(entity.getId(), age);
			since = age;
		}
		float down = Math.min(Mth.clamp((age - since) / DROP, 0.0F, 1.0F), Mth.clamp(left / RISE, 0.0F, 1.0F));
		down = down * down * (3.0F - 2.0F * down);
		state.setData(KEY, new float[] {down, age});
		if (DOWN_SINCE.size() > 256) {
			DOWN_SINCE.clear();
		}
	}

	/** When each kneeler was first seen down (its age in ticks), so the drop eases in. */
	private static final java.util.Map<Integer, Float> DOWN_SINCE = new java.util.HashMap<>();

	/** (after {@code setupRotations}) Down onto the knee, bent forward from the hips. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] data = state.getData(KEY);
		if (data == null || state.deathTime > 0.0F) {
			return;
		}
		float down = data[0];
		poseStack.translate(0.0F, -SINK * down, 0.0F);
		float hips = HIP - SINK * down + 0.125F;
		poseStack.translate(0.0F, hips, 0.0F);
		// (negative about x: the top of the body forward), heaving a little
		poseStack.rotate(Axis.XP.rotationDegrees(-(LEAN + Mth.sin(data[1] * 0.35F) * 2.0F) * down));
		poseStack.translate(0.0F, -hips, 0.0F);
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m) || living.deathTime > 0.0F) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		float down = data[0];
		// the right foot planted ahead, the left knee on the ground under the hip
		lerp(m.rightLeg, -1.15F, 0.0F, 0.08F, down);
		lerp(m.leftLeg, 0.12F, 0.0F, -0.06F, down);
		// a hand on the forward knee, the other hanging down by the side
		lerp(m.rightArm, -0.9F, -0.15F, 0.05F, down);
		lerp(m.leftArm, -0.15F + Mth.sin(data[1] * 0.35F) * 0.05F, 0.0F, -0.12F, down);
		m.head.xRot = Mth.lerp(down, m.head.xRot, 0.45F);
	}

	private static void lerp(ModelPart part, float x, float y, float z, float k) {
		part.xRot = Mth.lerp(k, part.xRot, x);
		part.yRot = Mth.lerp(k, part.yRot, y);
		part.zRot = Mth.lerp(k, part.zRot, z);
	}
}
