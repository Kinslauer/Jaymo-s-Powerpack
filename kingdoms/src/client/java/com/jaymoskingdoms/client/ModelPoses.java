package com.jaymoskingdoms.client;

import com.jaymoskingdoms.McaCompat;
import net.minecraft.client.model.Model;

/**
 * (0.7.451) What's done to a model right after it's posed for drawing (the mixin on {@code ModelFeatureRenderer.prepareModel}),
 * in one place, so a model whose bones are read before it's drawn can be posed the same way first ({@link BioForms#submit}).
 */
public final class ModelPoses {
	private ModelPoses() {
	}

	/** After {@code model.setupAnim(state)}: the pulls, swings and reshapes over it, in order. */
	public static void after(Model<?> model, Object state) {
		GolemGearModel.pose(model, state);
		PullerPose.apply(model, state);
		PickpocketPose.apply(model, state);
		BioAbsorbPose.apply(model, state);
		TreePushPose.apply(model, state);
		LogCarryPose.apply(model, state);
		BloodGrabPose.apply(model, state);
		RubberEngulf.apply(model, state);
		// (0.7.457) Andy: "still having a problem with the way the character is drawn on the start path screen". A Bio-built's
		// hunch is added to the bones, and MCA's skin and clothes bodies take the pose it captured after the hunch was
		// already on: added again, the head sank into the chest and the arms pushed out
		if (!McaCompat.LOADED || !McaLookModels.posedByMca(model, state)) {
			BioForms.apply(model, state);
		}
		HandshakePose.apply(model, state);
		HandHoldPose.apply(model, state);
		CastPose.apply(model, state);
		GunAimPose.apply(model, state);
		com.jaymoskingdoms.client.scenes.ScenePose.apply(model, state);
		WallLeanPose.apply(model, state);
		TalkPose.apply(model, state);
		HangPose.apply(model, state);
		HordePoses.apply(model, state);
		FiresidePose.apply(model, state);
		TavernDancePose.apply(model, state);
		CaptivePose.apply(model, state);
		PastimePose.apply(model, state);
		com.jaymoskingdoms.client.sailing.DeckPose.apply(model, state);
		FeignPose.apply(model, state);
		WaryPose.apply(model, state);
		WatchPose.apply(model, state);
		CuddlePose.apply(model, state);
		com.jaymoskingdoms.client.spirits.KneePose.apply(model, state);
		// Andy (2026-11-13): "the villager's costume was clipping outside its body". A villager's Better Combat swing is added
		// to the bones it finds, and MCA's skin, clothes and hair bodies take the pose it captured with the swing already on:
		// added again, those arms swung twice as far while the clothes' sleeves (synced before this) stayed with the real arm
		if (!McaCompat.LOADED || !McaLookModels.posedByMca(model, state)) {
			MobAnimations.apply(model, state);
			// a pit fighter's boxing (Powers' poses add to the bones, so MCA's layers, which took the pose already, are left be)
			PitBoxerPose.apply(model, state);
		}
		HiddenBladeClient.pose(model, state);
		com.jaymoskingdoms.client.forms.LassoPose.apply(model, state);
		GoblinBody.apply(model, state);
		OcellanBody.apply(model, state);
		// an illager-born player's own body and MCA's left undrawn, armour fitted, folded arms shown
		IllagerPlayerBody.apply(model, state);
		// a body built by its Might: broader and thicker; MCA's layers take the pose with the arms and legs already moved out
		StrongBodyLook.apply(model, state, !McaCompat.LOADED || !McaLookModels.posedByMca(model, state));
		// the illager body takes the player's own pose from the layers, so what's held stays in its hand (after the reshapes,
		// which that pose already holds; before the lean, which it doesn't)
		IllagerPlayerBody.follow(model, state);
		// a leaning player's legs carrying the lean
		LeanClient.pose(model, state);
	}

	/** {@code model} posed now from {@code state}, exactly as it will be when drawn. */
	@SuppressWarnings("unchecked")
	public static void now(Model<?> model, Object state) {
		((Model<Object>)model).setupAnim(state);
		after(model, state);
	}
}
