package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.balance.BalancePose;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Some people are drawn wider than they are tall: MCA's, by their build and their age. The balance measures its steps by
 * the height alone, so a foot it holds to the ground went along with the body by as much as the two differ. Here the legs of such a body are set once more, after the balance, so that each sole is drawn where the balance
 * has it: the hip as it is, the knee folded for it.
 * <p>
 * How much wider is read off the stack the body is drawn with, so nobody needs to be known by name. The render thread's
 * own; a body no wider than it is tall ends at the first look. A narrow one is left as it is: its feet would have to reach
 * further than its legs are long, and the knees snap straight for it.
 */
public final class WideLegs {
	/** Under this much of a difference nothing shows. */
	private static final float LEAST = 0.02F;
	/** Thigh and shin (pixels), cut where {@link LimbFolds#KNEE} is. */
	private static final float HALF = LimbFolds.KNEE;

	/** The knees of each frame's body (the right, the left; radians) as they come out here, for the folds of all that's drawn of it. */
	private static final Map<BalanceDraw.Frame, float[]> KNEES = new WeakHashMap<>();

	private WideLegs() {
	}

	private static BalanceDraw.Frame frame(Object state) {
		BalanceDraw.Frame frame = state instanceof EntityRenderState render ? render.getData(BalanceDraw.KEY) : null;
		return frame == null || frame.share <= 0.0F ? null : frame;
	}

	/** Once the balance has posed {@code model}: its legs, as it's drawn on {@code pose}. One that took its pose over from another already has them. */
	public static void fit(Object model, Object state, PoseStack.Pose pose) {
		BalanceDraw.Frame frame = frame(state);
		if (frame == null || !(model instanceof HumanoidModel<?> body) || PosedAlready.of(body)) {
			return;
		}
		int used = Scratch.open();
		try {
			Vector3f size = pose.pose().getScale(Scratch.vec());
			float wide = Math.max(1.0F, size.x / size.y), deep = Math.max(1.0F, size.z / size.y);
			if (!differs(wide, deep)) {
				return;
			}
			float[] knees = KNEES.get(frame);
			if (knees == null) {
				KNEES.put(frame, knees = new float[2]);
			}
			knees[0] = leg(body.rightLeg, frame.pose.bend[BalancePose.R_KNEE] * frame.share, wide, deep, frame.share);
			knees[1] = leg(body.leftLeg, frame.pose.bend[BalancePose.L_KNEE] * frame.share, wide, deep, frame.share);
		} finally {
			Scratch.close(used);
		}
	}

	private static boolean differs(float wide, float deep) {
		return wide < 10.0F && deep < 10.0F && wide + deep - 2.0F > LEAST;
	}

	/** Right before {@code model} is drawn, ahead of the balance's own folds (the first to fold a limb has it): its knees. */
	public static void fold(Object model, Object state, PoseStack.Pose pose) {
		BalanceDraw.Frame frame = frame(state);
		float[] knees = frame == null || !(model instanceof HumanoidModel<?>) ? null : KNEES.get(frame);
		if (knees == null) {
			return;
		}
		int used = Scratch.open();
		try {
			Vector3f size = pose.pose().getScale(Scratch.vec());
			if (differs(Math.max(1.0F, size.x / size.y), Math.max(1.0F, size.z / size.y))) {
				HumanoidModel<?> body = (HumanoidModel<?>) model;
				LimbFolds.knee(body.rightLeg, knees[0]);
				LimbFolds.knee(body.leftLeg, knees[1]);
			}
		} finally {
			Scratch.close(used);
		}
	}

	/**
	 * {@code leg}, its knee folded by {@code bend}, set so that its sole comes out where it would on a body {@code wide}
	 * and {@code deep} 1; {@code share} of the way. Returns the knee's new fold.
	 */
	static float leg(ModelPart leg, float bend, float wide, float deep, float share) {
		PartPose rest = leg.getInitialPose();
		Quaternionf turn = BalanceDraw.turn(leg);
		Vector3f sole = turn.transform(Scratch.vec(0.0F, HALF + HALF * Mth.cos(bend), HALF * Mth.sin(bend)));
		sole.set(sole.x / wide, sole.y, sole.z / deep);
		float reach = Math.min(2.0F * HALF, sole.length());
		if (reach < 1.0F) {
			return bend;
		}
		float knee = 2.0F * (float) Math.acos(reach / (2.0F * HALF));
		Vector3f now = turn.transform(Scratch.vec(0.0F, HALF + HALF * Mth.cos(knee), HALF * Mth.sin(knee)));
		Quaternionf there = Scratch.turn().rotationTo(now, sole).mul(turn);
		// (all but how wide it stands anyway, which goes with its hips)
		leg.x = Mth.lerp(share, leg.x, rest.x() + (leg.x - rest.x()) / wide);
		leg.z = Mth.lerp(share, leg.z, rest.z() + (leg.z - rest.z()) / deep);
		BalanceDraw.turn(leg, turn.slerp(there, share));
		return Mth.lerp(share, bend, knee);
	}
}
