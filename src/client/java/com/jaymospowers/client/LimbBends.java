package com.jaymospowers.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;

/** Every pose's folded elbows and knees ({@link KneeBend}), laid on a model right before it is drawn. */
public final class LimbBends {
	private LimbBends() {
	}

	/** Folds {@code model}'s limbs as {@code state} has them, until {@link KneeBend#restore}. */
	public static void lay(Model<?> model, Object state) {
		// a Rig leg's side kick or roundhouse: the chamber's knee (first, so the kick's bends win)
		com.jaymospowers.client.rig.RigPose.bendLimbs(model, state);
		CrouchPose.bendKnee(model, state);
		// and every other kneel's knees (tending, drinking, finishers, executions, Gravity's crush)
		KneelLegs.bend(model, state);
		// and the crawl's elbows and knees
		CrawlPose.bendLimbs(model, state);
		// and a sitter's knees
		MeditatePose.bendKnees(model, state);
		// and a climber's elbows and knees
		com.jaymospowers.client.power.web.WebParkourPose.bendLimbs(model, state);
		// and a wall runner's knees and elbows, along the wall and up it
		com.jaymospowers.client.power.web.WebWallRunPose.bendLimbs(model, state);
		com.jaymospowers.client.freerun.UpRunPose.bendLimbs(model, state);
		com.jaymospowers.client.freerun.WeaponStabPose.bendLimbs(model, state);
		// and a ladder climber's knees
		com.jaymospowers.client.body.BodyAnim.bendLimbs(model, state);
		// and a boxer's elbows
		com.jaymospowers.client.fight.SwingPose.bendLimbs(model, state);
		// and the elbows of a Better Combat swing (the longsword trial's)
		// and the dodge roll's tuck, knees to the chest (before the running knees: a roll's bends win)
		com.jaymospowers.client.fight.EvadePose.bendLimbs(model, state);
		// and a ledge hang's and climb's elbows and knees (the freerun clips)
		LedgePose.bendLimbs(model, state);
		// and a body hanging limp in the Octo arms (its knees and elbows give)
		com.jaymospowers.client.power.web.WebHangPose.bendLimbs(model, state);
		// and a bar swing's and a balance's (track 4)
		com.jaymospowers.client.freerun.BarHangPose.bendLimbs(model, state);
		com.jaymospowers.client.freerun.BalancePose.bendLimbs(model, state);
		// and the walk's knees giving under the weight, a landing's squash and a jump's tuck (the run's bend under them)
		com.jaymospowers.client.moving.BodyWeight.bendLimbs(model, state);
		// and running knees, slides, long jumps, safety taps and sky dives (track 5)
		com.jaymospowers.client.freerun.RunPose.bendLimbs(model, state);
		com.jaymospowers.client.freerun.moves.RunMovesPose.bendLimbs(model, state);
		// and what is left of the folds of the pose before, when one has just given way to another
		com.jaymospowers.client.fight.PoseGuard.bendLimbs(model, state);
	}

	/**
	 * How {@code state} folds each arm of {@code model}, for what is laid on the arms but isn't part of the model: the right
	 * arm's angle (radians), joint (pixels down it) and 1 if it folds sideways ({@link KneeBend#bend}), then the left's.
	 * Called by Jaymo's Kingdoms too (its raised plates).
	 */
	public static float[] arms(HumanoidModel<?> model, Object state) {
		float[] out = new float[6];
		try {
			lay(model, state);
			read(model.rightArm, out, 0);
			read(model.leftArm, out, 3);
		} finally {
			KneeBend.restore();
		}
		return out;
	}

	/** How {@code state} folds each leg of {@code model}, as {@link #arms}: the right, then the left. */
	public static float[] legs(HumanoidModel<?> model, Object state) {
		return legs(model, state, new float[6]);
	}

	/** The same into {@code out} (6 long), for what asks every frame. */
	public static float[] legs(HumanoidModel<?> model, Object state, float[] out) {
		java.util.Arrays.fill(out, 0.0F);
		try {
			lay(model, state);
			read(model.rightLeg, out, 0);
			read(model.leftLeg, out, 3);
		} finally {
			KneeBend.restore();
		}
		return out;
	}

	/**
	 * After {@code poses} has gone to {@code model}'s right or left arm ({@code ModelPart.translateAndRotate}): on to its forearm, as
	 * {@code state} has the elbow folded. For a piece worn past the elbow.
	 */
	public static void toForearm(com.mojang.blaze3d.vertex.PoseStack poses, HumanoidModel<?> model, Object state, boolean right) {
		float[] bends = arms(model, state);
		int of = right ? 0 : 3;
		if (bends[of] != 0.0F) {
			poses.translate(0.0F, bends[of + 1] / 16.0F, 0.0F);
			poses.rotate((bends[of + 2] != 0.0F ? com.mojang.math.Axis.ZP : com.mojang.math.Axis.XP).rotation(bends[of]));
			poses.translate(0.0F, -bends[of + 1] / 16.0F, 0.0F);
		}
	}

	private static void read(ModelPart arm, float[] out, int at) {
		KneeBend.read(arm, out, at);
	}
}
