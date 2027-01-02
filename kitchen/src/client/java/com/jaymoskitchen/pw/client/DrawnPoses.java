package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.client.climate.ShiverPose;
import com.jaymoskitchen.client.corpse.CarryPose;
import com.jaymoskitchen.client.corpse.CrawlPose;
import com.jaymoskitchen.client.corpse.DragPose;
import com.jaymoskitchen.client.corpse.GnawPose;
import com.jaymoskitchen.client.corpse.Limp;
import com.jaymoskitchen.client.corpse.ReanimatePose;
import com.jaymoskitchen.client.corpse.ZombiePlayerRenderer;
import com.jaymoskitchen.client.handicap.HopPose;
import com.jaymoskitchen.client.ragdoll.BalanceDraw;
import com.jaymoskitchen.client.ragdoll.RagdollPose;
import com.jaymoskitchen.client.ragdoll.RisePose;
import com.jaymoskitchen.client.rest.CuddlePose;
import com.jaymoskitchen.client.spit.TearPose;
import com.jaymoskitchen.pw.client.combat.BashPose;
import com.jaymoskitchen.pw.client.combat.CombatPoses;
import com.jaymoskitchen.pw.client.combat.LeadFoot;
import com.jaymoskitchen.pw.client.combat.StepStance;
import com.jaymoskitchen.pw.client.finisher.FinisherPose;
import com.jaymoskitchen.pw.client.freerun.BalancePose;
import com.jaymoskitchen.pw.client.freerun.BarHangPose;
import com.jaymoskitchen.pw.client.freerun.RunPose;
import com.jaymoskitchen.pw.client.freerun.UpRunPose;
import com.jaymoskitchen.pw.client.freerun.WeaponStabPose;
import com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose;
import com.jaymoskitchen.pw.client.power.web.WebParkourPose;
import com.jaymoskitchen.pw.client.power.web.WebWallRunPose;
import com.jaymoskitchen.pw.client.stamina.EvadePose;
import java.util.Arrays;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;

/**
 * Every pose of ours on a model that has just animated but isn't drawn as the game draws one (GeckoLib's armour), and every fold of its knees:
 * the same, and in the same order, as the mixins on {@code ModelFeatureRenderer.prepareModel} lay them. A pose that's added there goes here too.
 * Only without Jaymo's Powers, whose own fuller list ({@code ModelPoses}) does this then.
 */
public final class DrawnPoses {
	private DrawnPoses() {
	}

	/** All of them. */
	public static void apply(Model<?> model, Object state) {
		CuddlePose.apply(model, state);
		seated(model, state);
		CombatPoses.apply(model, state);
		CombatPoses.over(model, state, false);
		StepStance.draw(model, state);
		moving(model, state);
		ZombiePlayerRenderer.armsOut(model, state);
		Limp.apply(model, state);
		CarryPose.apply(model, state);
		DragPose.apply(model, state);
		CrawlPose.apply(model, state);
		ReanimatePose.apply(model, state);
		GnawPose.apply(model, state);
		TearPose.apply(model, state);
		ShiverPose.apply(model, state);
		HopPose.apply(model, state);
		HitStopClient.applyModel(model, state);
		RagdollPose.apply(model, state);
		BalanceDraw.apply(model, state);
		RisePose.apply(model, state);
	}

	/** A sitter, a shadowboxer, an emote: before the fight's. */
	public static void seated(Model<?> model, Object state) {
		MeditatePose.applyModel(model, state);
		ShadowArtsPose.applyModel(model, state);
		EmotePose.applyModel(model, state);
	}

	/** Running, rolling, climbing and hanging: after the fight's. */
	public static void moving(Model<?> model, Object state) {
		LeadFoot.applyModel(model, state);
		BalancePose.applyModel(model, state);
		RunPose.applyModel(model, state);
		UpRunPose.applyModel(model, state);
		RunMovesPose.applyModel(model, state);
		WebWallRunPose.applyModel(model, state);
		WebParkourPose.applyModel(model, state);
		EvadePose.applyModel(model, state);
		WeaponStabPose.applyModel(model, state);
		LedgePose.applyModel(model, state);
		NpcClimbPose.applyModel(model, state);
		BarHangPose.applyModel(model, state);
		MountClimbPose.applyModel(model, state);
	}

	/** Each leg's fold as it's drawn, the right's and then the left's, into {@code out} (6 long): the angle, how far down the leg, and 1 if it's sideways. */
	public static float[] legs(HumanoidModel<?> model, Object state, float[] out) {
		Arrays.fill(out, 0.0F);
		try {
			// (the first to fold a limb has it)
			BalanceDraw.fold(model, state);
			RisePose.fold(model, state);
			MeditatePose.bendKnees(model, state);
			StepStance.fold(model, state);
			BashPose.fold(model, state);
			FinisherPose.fold(model, state);
			WebParkourPose.bendLimbs(model, state);
			WebWallRunPose.bendLimbs(model, state);
			UpRunPose.bendLimbs(model, state);
			WeaponStabPose.bendLimbs(model, state);
			EvadePose.bendLimbs(model, state);
			LedgePose.bendLimbs(model, state);
			BarHangPose.bendLimbs(model, state);
			BalancePose.bendLimbs(model, state);
			RunPose.bendLimbs(model, state);
			RunMovesPose.bendLimbs(model, state);
			KneeBend.read(model.rightLeg, out, 0);
			KneeBend.read(model.leftLeg, out, 3);
		} finally {
			KneeBend.restore();
		}
		return out;
	}
}
