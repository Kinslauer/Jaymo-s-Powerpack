package com.jaymoskingdoms.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;

/**
 * Two asleep in one bed ({@link CuddleClient}), after Cuddle Together's pose: the one who lay down first lies on their back
 * to one side of the bed, an arm round the other; the one who joined lies on their side facing them, head on their shoulder,
 * the top arm over them. Both breathe slowly and the one on the shoulder nuzzles in now and then. Two who'd burn each other
 * (an Emberborn and someone not safe from fire, {@link com.jaymoskingdoms.EmberHugs}) lie back to back instead. Sizes come
 * from each one's own box, so a tall one and a small one still meet at the shoulder. Laid out on the pose stack after the
 * body is turned to the bed ({@code LassoLyingMixin}); the limbs go over the model right after it's posed.
 */
public final class CuddlePose {
	/** This frame's {first (1) or joined (0), age in ticks, back to back (1) or alone on the floor (2), own height, partner's height, entity id}. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:cuddle");
	/** How far (blocks) each lies from the bed's middle, across it; how high one on their side lies off the mattress. */
	static final float ACROSS = 0.2F, SIDE_LIFT = 0.125F;
	/** The shoulder: this share of the partner's height down from their head, less this share of one's own (to the head's middle). */
	static final float SHOULDER = 0.25F, OWN_HEAD = 0.12F;
	/** The nuzzle: degrees the head dips, and how often (ticks) and for how long it comes. */
	static final float NUZZLE_DEG = 10.0F;
	static final int NUZZLE_EVERY = 128, NUZZLE_TICKS = 24;

	private CuddlePose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		CuddleClient.Mate m = CuddleClient.mate(entity);
		LivingEntity other = m == null ? null : CuddleClient.partner(entity);
		if (other == null && com.jaymoskingdoms.FloorSleep.onFloor(entity)) {
			// (alone on the floor: on their side, as at a camp, FloorSleep)
			state.setData(KEY, new float[] {0.0F, entity.tickCount + partialTicks, 2.0F, 0.0F, 0.0F, entity.getId()});
			return;
		}
		state.setData(KEY, other == null ? null : new float[] {m.first() ? 1.0F : 0.0F, entity.tickCount + partialTicks, m.apart() ? 1.0F : 0.0F,
			entity.getBbHeight() > 0.3F ? entity.getDimensions(Pose.STANDING).height() : 1.8F, other.getDimensions(Pose.STANDING).height(), entity.getId()});
	}

	/** After the body's been laid in the bed: +Y runs to the pillow, -Z up off the mattress, X across the bed. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] d = state.getData(KEY);
		if (d == null || state.deathTime > 0.0F) {
			return;
		}
		float scale = Math.max(entityScale, 0.01F);
		boolean first = d[0] > 0.0F, apart = d[2] > 0.0F;
		if (d[2] > 1.0F) {
			// alone on the floor, on their side
			poseStack.translate(0.0F, 0.0F, -SIDE_LIFT / scale);
			poseStack.rotate(Axis.YP.rotationDegrees(90.0F));
			return;
		}
		if (apart) {
			// back to back: each on their side, facing out
			poseStack.translate((first ? -ACROSS : ACROSS) / scale, 0.0F, -SIDE_LIFT / scale);
			poseStack.rotate(Axis.YP.rotationDegrees(first ? 90.0F : -90.0F));
			return;
		}
		if (first) {
			// on their back, to one side, making room
			poseStack.translate(-ACROSS / scale, 0.0F, 0.0F);
			return;
		}
		// on their side facing the other, head on their shoulder
		float down = SHOULDER * d[4] - OWN_HEAD * d[3];
		poseStack.translate(ACROSS / scale, -Math.max(0.0F, down) / scale, -SIDE_LIFT / scale);
		poseStack.rotate(Axis.YP.rotationDegrees(90.0F));
	}

	/** Right after a model was posed for this state. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m) || living.deathTime > 0.0F) {
			return;
		}
		float[] d = living.getData(KEY);
		if (d == null) {
			return;
		}
		float age = d[1];
		float breath = Mth.sin(age * 0.08F + d[5]) * 0.03F;
		boolean first = d[0] > 0.0F;
		if (d[2] > 0.0F) {
			// back to back, or alone on the floor: curled a little, an arm under the head
			set(m.rightLeg, -0.35F, 0.0F, 0.02F);
			set(m.leftLeg, -0.5F, 0.0F, -0.02F);
			set(m.rightArm, -2.6F, 0.0F, 0.15F);
			set(m.leftArm, -0.55F + breath, 0.45F, 0.0F);
			set(m.head, 0.1F, 0.0F, 0.0F);
			return;
		}
		if (first) {
			// on the back: the near arm out under the other's shoulders, the far one on the chest, the head turned to them
			set(m.rightArm, -0.35F, 0.0F, 1.35F + breath);
			set(m.leftArm, -0.4F + breath, 0.0F, 0.35F);
			set(m.rightLeg, 0.0F, 0.0F, 0.04F);
			set(m.leftLeg, 0.0F, 0.0F, -0.04F);
			set(m.head, 0.0F, 0.3F, 0.0F);
			m.body.xRot = breath * 0.5F;
			return;
		}
		// on the side: the top arm over them, the bottom one tucked in, knees a little bent; now and then a nuzzle
		float cycle = age % NUZZLE_EVERY;
		float nuzzle = cycle < NUZZLE_TICKS ? Mth.sin(cycle / NUZZLE_TICKS * Mth.PI) * NUZZLE_DEG * Mth.DEG_TO_RAD : 0.0F;
		set(m.rightArm, -1.2F + breath, 0.0F, -0.1F);
		set(m.leftArm, -0.9F, 0.0F, 0.2F);
		set(m.rightLeg, -0.35F, 0.0F, 0.02F);
		set(m.leftLeg, -0.15F, 0.0F, -0.02F);
		set(m.head, 0.1F + nuzzle, 0.0F, 0.0F);
		m.body.xRot = breath * 0.5F;
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
