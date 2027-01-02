package com.jaymoskitchen.pw.client.combat;

import net.minecraft.client.model.Model;

/**
 * The combat's body poses laid over a model that has just animated: the grapple's reaching hands (GrapplePose), a
 * finisher's arms, legs and head (FinisherPose), a weapon's guard on its line, else the armed stance (ParryPose,
 * ArmedPose), standing to attention (AttentionPose), and over a stance a blow's flinch (HitReactionsClient#applyOverStance).
 *
 * <p>Laid twice a frame, as in Reason (Powers' ModelPoses): when the model is finally drawn
 * ({@code ArmedModelFeatureRendererMixin}), and when the renderer animates the model for its render layers
 * ({@code PoseLayersLivingEntityRendererMixin}). The held item is placed by a layer from the arm as it stands then, so
 * without the second pass an execution raised an empty hand while the weapon stayed where the plain standing arm holds
 * it, down by the hip (Andy's clip, Vanilla+, an iron axe). The poses blend by time, so laying them twice changes nothing
 * else.
 */
public final class CombatPoses {
	private CombatPoses() {
	}

	public static void apply(Model<?> model, Object state) {
		GrapplePose.applyModel(model, state);
		com.jaymoskitchen.pw.client.finisher.FinisherPose.applyModel(model, state);
		ParryPose.applyModel(model, state);
		ArmedPose.applyModel(model, state);
		AttentionPose.applyModel(model, state);
		com.jaymoskitchen.pw.client.HitReactionsClient.applyOverStance(model, state);
	}

	/**
	 * What comes over the stances, in both passes too: the change from one pose to the next eased (PoseEase), the flinch of the part just struck and the stance
	 * of a hurt body (HitReactionsClient), a stagger's reel (StaggerPose), a shove, bash or kick (BashPose), a beast's moments,
	 * and last the arms kept out of the chest and the head (ArmClear).
	 */
	public static void over(Model<?> model, Object state, boolean layers) {
		PoseEase.apply(model, state, layers);
		com.jaymoskitchen.pw.client.HitReactionsClient.applyModel(model, state);
		StaggerPose.applyModel(model, state);
		BashPose.applyModel(model, state);
		BeastMomentsClient.applyModel(model, state);
		ArmClear.apply(model, state);
	}
}
