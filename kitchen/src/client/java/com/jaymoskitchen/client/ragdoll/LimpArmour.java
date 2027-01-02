package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.pw.client.DrawnPoses;
import java.util.Arrays;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * GeckoLib's armour (Fantasy Armor's sets) on a body that catches its balance, lies limp or gets up. It takes its pose from a plain model that is
 * animated just for it, and that model stood while the one in the armour lay: that gets the body's pose too. A sleeve or a leg of it is one
 * piece, so on a bent limb it points from the shoulder or the hip to the hand or the foot; its boots go with the shins.
 * <p>
 * The render thread's own; drawing only.
 */
public final class LimpArmour {
	/** How long a limb is over its joint and under it (pixels from its pivot): an arm, a leg. */
	private static final float[][] HALVES = {{4.0F, 6.0F}, {6.0F, 6.0F}};
	private static final float LEAST = 0.01F;
	/** How far each limb is folded, arms and then legs, the right one first (radians). */
	private static final float[] FOLDS = new float[4];
	private static final float[] READ = new float[3], LEGS = new float[6];
	private static final Quaternionf TURN = new Quaternionf();
	private static final Vector3f MOVED = new Vector3f(), ANGLES = new Vector3f();

	private LimpArmour() {
	}

	/** {@code model}, just animated for the piece in {@code slot}, posed as the body of {@code state} is; whether that is any of these poses. */
	public static boolean pose(HumanoidModel<?> model, HumanoidRenderState state, @Nullable EquipmentSlot slot) {
		int used = Scratch.open();
		try {
			return posed(model, state, slot);
		} finally {
			Scratch.close(used);
		}
	}

	private static boolean posed(HumanoidModel<?> model, HumanoidRenderState state, @Nullable EquipmentSlot slot) {
		RagdollPose limp = state.getData(RagdollPose.KEY);
		boolean rises = state.getData(RisePose.KEY) != null;
		if (limp == null && !rises && state.getData(BalanceDraw.KEY) == null) {
			return false;
		}
		// (without Powers that model already has every pose of the body: DrawnPoses)
		if (!KitchenFreerun.enabled()) {
			RagdollPose.apply(model, state);
			BalanceDraw.apply(model, state);
			RisePose.apply(model, state);
		}
		Arrays.fill(FOLDS, 0.0F);
		if (limp != null && !rises) {
			for (int i = 0; i < 4; i++) {
				FOLDS[i] = limp.fold(i + 1);
				// (a limb that model has nothing of points straight at its hand or foot already: as its upper half, like the others)
				ModelPart limb = limb(model, i);
				TURN.rotationZYX(limb.zRot, limb.yRot, limb.xRot);
				if (Math.abs(FOLDS[i]) > LEAST && 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(TURN.dot(limp.turn(i + 1))))) > Math.abs(FOLDS[i]) * 0.25F) {
					BalanceDraw.turn(limb, TURN.rotateX(-FOLDS[i] * 0.5F));
				}
			}
			LimbSplitter.rest(model.root());
		} else if (KitchenFreerun.enabled()) {
			DrawnPoses.legs(model, state, LEGS);
			FOLDS[2] = LEGS[2] != 0.0F ? 0.0F : LEGS[0];
			FOLDS[3] = LEGS[5] != 0.0F ? 0.0F : LEGS[3];
		} else {
			try {
				BalanceDraw.fold(model, state);
				RisePose.fold(model, state);
				for (int i = 0; i < 4; i++) {
					FOLDS[i] = fold(limb(model, i));
				}
			} finally {
				LimbFolds.restore();
			}
		}
		if (slot != EquipmentSlot.FEET) {
			for (int i = 0; i < 4; i++) {
				if (Math.abs(FOLDS[i]) > LEAST) {
					float[] half = HALVES[i / 2];
					ModelPart limb = limb(model, i);
					BalanceDraw.turn(limb, TURN.rotationZYX(limb.zRot, limb.yRot, limb.xRot)
						.rotateX((float) Mth.atan2(half[1] * Mth.sin(FOLDS[i]), half[0] + half[1] * Mth.cos(FOLDS[i]))));
				}
			}
		}
		return true;
	}

	private static ModelPart limb(HumanoidModel<?> model, int i) {
		return i == 0 ? model.rightArm : i == 1 ? model.leftArm : i == 2 ? model.rightLeg : model.leftLeg;
	}

	private static float fold(ModelPart limb) {
		Arrays.fill(READ, 0.0F);
		LimbFolds.read(limb, READ, 0);
		return READ[2] != 0.0F ? 0.0F : READ[0];
	}

	/**
	 * After {@link #pose} for the boots: how the one on that leg of {@code model} is turned ({@link #turned}) and how far it's moved ({@link #moved},
	 * pixels) to go with the shin; false if it goes with the whole leg.
	 */
	public static boolean boot(HumanoidModel<?> model, HumanoidRenderState state, boolean right) {
		// (without Powers a boot already goes with a knee that isn't limp)
		float fold = FOLDS[right ? 2 : 3];
		if (Math.abs(fold) <= LEAST || KitchenFreerun.enabled() && (state.getData(RagdollPose.KEY) == null || state.getData(RisePose.KEY) != null)) {
			return false;
		}
		ModelPart leg = right ? model.rightLeg : model.leftLeg;
		float knee = LimbFolds.KNEE;
		TURN.rotationZYX(leg.zRot, leg.yRot, leg.xRot);
		// (the knee stays where the thigh has it)
		TURN.transform(MOVED.set(0.0F, knee - knee * Mth.cos(fold), -knee * Mth.sin(fold)));
		TURN.rotateX(fold).getEulerAnglesZYX(ANGLES);
		return true;
	}

	public static Vector3f turned() {
		return ANGLES;
	}

	public static Vector3f moved() {
		return MOVED;
	}
}
