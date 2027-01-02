package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.HiddenBladeClient;
import com.jaymoskingdoms.client.MobAnimations;
import com.jaymoskingdoms.client.PickpocketPose;
import com.jaymoskingdoms.client.PullerPose;
import com.jaymoskingdoms.client.VerdantLook;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mobs' Better Combat swings (see MobAnimations): the frame's animation goes on the render state, and onto the model as
 * it's posed for the layers (so held items and armour follow the arm).
 */
@Mixin(LivingEntityRenderer.class)
abstract class MobSwingLivingEntityRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$swingState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		MobAnimations.extract(entity, state, partialTicks);
		// a pit fighter boxing in his style (FightPit), drawn by Powers' boxing poses
		com.jaymoskingdoms.client.PitBoxerPose.extract(entity, state, partialTicks);
		// (fighting AI patch 7) a bandit or assassin rolling out of a blow
		com.jaymoskingdoms.client.NpcRollPose.extract(entity, state, partialTicks);
		PullerPose.extract(entity, state, partialTicks);
		// the lasso: whirled overhead, tying, or hogtied
		com.jaymoskingdoms.client.forms.LassoPose.extract(entity, state, partialTicks);
		PickpocketPose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.BioAbsorbPose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.TreePushPose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.LogCarryPose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.BloodGrabPose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.RubberEngulf.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.HandshakePose.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.CastPose.extract(entity, state, partialTicks);
		// (a gunner with his gun at his shoulder, GunAim)
		com.jaymoskingdoms.client.GunAimPose.extract(entity, state, partialTicks);
		// (leaning on a wall, a post or a rail, WallLean)
		com.jaymoskingdoms.client.WallLeanPose.extract(entity, state, partialTicks);
		// (talking: arms and head acting out the words, Chats)
		com.jaymoskingdoms.client.TalkPose.extract(entity, state, partialTicks);
		// (class trees) a Rider hanging off the side of the horse
		com.jaymoskingdoms.client.HangPose.extract(entity, state, partialTicks);
		// a horde's dead reaching, shouldering doors, staggering, lunging
		com.jaymoskingdoms.client.HordePoses.extract(entity, state, partialTicks);
		// one sitting at a camp's fire (Firesides)
		com.jaymoskingdoms.client.FiresidePose.extract(entity, state, partialTicks);
		// paired villagers dancing in a tavern (Bards)
		com.jaymoskingdoms.client.TavernDancePose.extract(entity, state, partialTicks);
		// one asleep at a camp's night, lying down or nodded off (CampNights)
		com.jaymoskingdoms.client.CampSleepPose.extract(entity, state, partialTicks);
		// two asleep in one bed (SharedBeds)
		com.jaymoskingdoms.client.CuddlePose.extract(entity, state, partialTicks);
		// a captive in chains sitting, kneeling, straining at the bonds or digging (CaptiveIdle)
		com.jaymoskingdoms.client.CaptivePose.extract(entity, state, partialTicks);
		// a wayfarer reading, sitting, squatting or playing at a landmark (WayfarerDays)
		com.jaymoskingdoms.client.PastimePose.extract(entity, state, partialTicks);
		// a ship's hand at her rail, her wheel, a meal, a brush, a rope (ShipLife)
		com.jaymoskingdoms.client.sailing.DeckPose.extract(entity, state, partialTicks);
		// a captive curled up faking sick, and the captor leaning over them (FeignSick)
		com.jaymoskingdoms.client.FeignPose.extract(entity, state, partialTicks);
		// a person who heard or half saw something, cocking their head or going to look (Wariness)
		com.jaymoskingdoms.client.WaryPose.extract(entity, state, partialTicks);
		// someone at a drink or a bite, and the arm coming down from it (DrinkArmMixin)
		com.jaymoskingdoms.client.DrinkPose.extract(entity, state, partialTicks);
		// a lazy one slouching and yawning, a watchful one scanning (Watchfulness)
		com.jaymoskingdoms.client.WatchPose.extract(entity, state, partialTicks);
		// down on one knee after Grimsby's glaive (Staggered)
		com.jaymoskingdoms.client.spirits.KneePose.extract(entity, state, partialTicks);
		// one acting in a cutscene: kneeling, falling, striking (SceneActs)
		com.jaymoskingdoms.client.scenes.ScenePose.extract(entity, state, partialTicks);
		VerdantLook.extract(entity, state);
		com.jaymoskingdoms.client.EmberLook.extract(entity, state);
		com.jaymoskingdoms.client.WrothLook.extract(entity, state);
		com.jaymoskingdoms.client.BlightLook.extract(entity, state);
		com.jaymoskingdoms.client.KarmaLook.extract(entity, state);
		// a hand held (HandInHand)
		com.jaymoskingdoms.client.HandHoldPose.extract(entity, state);
		com.jaymoskingdoms.client.ValorLook.extract(entity, state);
		com.jaymoskingdoms.client.ValorWingsLook.extract(entity, state);
		com.jaymoskingdoms.client.HeritageLooks.extract(entity, state);
		// (gb-capes) a realm cape's cloth
		com.jaymoskingdoms.client.CapeLayer.extract(entity, state, partialTicks);
		// (fighting AI patch 7) a shield or blade carried on the back
		com.jaymoskingdoms.client.BackGearLayer.extract(entity, state);
		com.jaymoskingdoms.client.GolemLiveryLayer.extract(entity, state);
		com.jaymoskingdoms.client.ShorePaint.extract(entity, state);
		com.jaymoskingdoms.client.GolemGearLayer.extract(entity, state);
		// and an NPC archer's quiver (Sidearms)
		com.jaymoskingdoms.client.QuiverLayer.extract(entity, state);
		// a skeleton with a body of its own (BoneBodies)
		com.jaymoskingdoms.client.BoneBodyLayer.extract(entity, state);
		// a drummer's drum (Drummers)
		com.jaymoskingdoms.client.WaistDrum.extract(entity, state);
		// (0.7.641) a stake in a vampire
		com.jaymoskingdoms.client.StakeLayer.extract(entity, state);
		// a soldier's rank on their helm (Ranks#CREST)
		com.jaymoskingdoms.client.RankCrests.extract(entity, state);
		// antlers on a helmet
		com.jaymoskingdoms.client.primal.HelmetAntlersLayer.extract(entity, state);
		// a raised eagle's leg band
		com.jaymoskingdoms.client.primal.EagleBandLayer.extract(entity, state);
		// a snake round its owner's neck
		com.jaymoskingdoms.client.primal.NeckSnakeLayer.extract(entity, state);
		com.jaymoskingdoms.client.StakeStruggle.extract(entity, state, partialTicks);
		com.jaymoskingdoms.client.BioForms.extract(entity, state);
		com.jaymoskingdoms.client.IllagerPlayerBody.extract(entity, state);
		com.jaymoskingdoms.client.ManaClient.extract(entity, state);
		// (0.7.479) a corpse's body, drawn outside the world: found again by its id (MCA's skin colour)
		com.jaymoskingdoms.client.DrawnBodies.drawn(entity);
		com.jaymoskingdoms.client.VillagerLooks.extract(entity, state);
		com.jaymoskingdoms.client.MutationLooks.extract(entity, state);
		com.jaymoskingdoms.client.WeltsLook.extract(entity, state);
		com.jaymoskingdoms.client.BrandLook.extract(entity, state);
		com.jaymoskingdoms.client.CrestLook.extract(entity, state);
		com.jaymoskingdoms.client.DarkEyes.extract(entity, state);
		com.jaymoskingdoms.client.CaptainMarks.extract(entity, state);
		com.jaymoskingdoms.client.StoryChains.extract(entity, state);
		com.jaymoskingdoms.client.BaneBrand.extract(entity, state);
		// (0.7.490) the Beastfolk's and the fae's ears, tails and wings: real model parts
		com.jaymoskingdoms.client.BeastParts.extract(entity, state);
		// what a Frostborn villager wears of their people's work: a scouter, a made limb
		com.jaymoskingdoms.client.FrostTechLayer.extract(entity, state);
		// (0.7.486) the sea-blooded Tideborn's fins, tentacles, shells and spines
		com.jaymoskingdoms.client.SeaParts.extract(entity, state);
		// the snouts, beaks, fangs and horns of the looks whose faces were only painted
		com.jaymoskingdoms.client.FaceParts.extract(entity, state);
		// a Stoneborn's stones, grown or trimmed
		com.jaymoskingdoms.client.StoneLook.extract(entity, state);
		com.jaymoskingdoms.client.HeritageFaces.extract(entity, state);
		com.jaymoskingdoms.client.HornkinPlayerLook.extract(entity, state);
		com.jaymoskingdoms.client.TinkererOutfit.extract(entity, state);
		// the raised pieces of a patrolman's uniform
		com.jaymoskingdoms.client.PatrolUniformLayer.extract(entity, state);
		// what they wear in the harness (HeraldryLayer, UnderArmourLayer)
		com.jaymoskingdoms.client.HeraldryLayer.extract(entity, state);
		com.jaymoskingdoms.client.bb.BbBodies.extract(entity, state, partialTicks);
		// taller with its Might (StrongBodies)
		com.jaymoskingdoms.client.StrongBodyLook.extract(entity, state, partialTicks);
		// (Andy 2026-12-20) what the look layers were handed for the life story's figure, into the log
		if (com.jaymoskingdoms.McaCompat.LOADED) {
			com.jaymoskingdoms.client.FigureDrawLog.extracted(entity, state);
		}
	}

	/** (fighting AI patch 7) A dodger's roll turns the whole body over (NpcRollPose). */
	@Inject(
		method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$rollOver(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		com.jaymoskingdoms.client.NpcRollPose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.CaptivePose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.PastimePose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.sailing.DeckPose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.spirits.KneePose.rotate(state, poseStack, entityScale);
		com.jaymoskingdoms.client.scenes.ScenePose.rotate(state, poseStack, entityScale);
		// a dog's trick: rolled over, on its side, a backflip, sat up begging (DogTricks)
		com.jaymoskingdoms.client.dog.DogTricksClient.rotate(state, poseStack, entityScale);
	}

	@Inject(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
	private void jaymoskingdoms$swingLayers(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
		CameraRenderState camera, CallbackInfo ci) {
		PullerPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		PickpocketPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.BioAbsorbPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.TreePushPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.LogCarryPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.BloodGrabPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.RubberEngulf.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.BioForms.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.HandshakePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.HandHoldPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.dog.DogTricksClient.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.CastPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.GunAimPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.scenes.ScenePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.TalkPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.HangPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.HordePoses.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.FiresidePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.TavernDancePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.CampSleepPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.CuddlePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.CaptivePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.PastimePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.sailing.DeckPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.FeignPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.WaryPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.WatchPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.spirits.KneePose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		// (0.7.641) a staked vampire struggling with the stake
		com.jaymoskingdoms.client.StakeStruggle.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		MobAnimations.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.PitBoxerPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		HiddenBladeClient.pose(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.NpcRollPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		com.jaymoskingdoms.client.forms.LassoPose.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		// (0.7.321) last: a goblin's body is the goblin's (so held items and the parts on it follow)
		com.jaymoskingdoms.client.GoblinBody.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state);
		// and broader with its Might, before MCA takes the pose for its layers (StrongBodyLook)
		com.jaymoskingdoms.client.StrongBodyLook.apply(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state, true);
	}
}
