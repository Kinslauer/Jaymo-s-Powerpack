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
}
