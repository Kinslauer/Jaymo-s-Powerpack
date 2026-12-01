package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebPose;
import com.jaymospowers.power.web.WebPower;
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
 * A web slinger's whole-body moves ({@link WebPower#POSE}), drawn for everyone: Spider-Sense's dodges (a spinning
 * sidestep, a backflip into a crouch, a duck and roll, a weave), the limp sprawl after a slingshot's floor gives
 * way, and the swing tricks (front flip, corkscrew, cartwheel, twirl, giant swing, superhero landing, landing roll,
 * the wings' flare and spin). Your own tricks don't show in first person: the camera would turn with them. The body turns about its middle ({@link #rotate}); the limbs tuck and reach to match ({@link #applyModel}).
 */
public final class WebBodyPose {
	/** The move, which way it goes, and how far through it (0-1). */
	public record Pose(int kind, int side, float p, float time) {
	}

	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:web_body_pose");

	/** Ticks it takes to turn over, and per hanging entity when it began. */
	static final float UPSIDE_TURN = 8.0F;
	private static final java.util.Map<Integer, Float> UPSIDE_SINCE = new java.util.HashMap<>();

	/** Ticks it takes to settle into a perch, and per perched entity when it began. */
	static final float PERCH_SETTLE = 6.0F;
	private static final java.util.Map<Integer, Float> PERCH_SINCE = new java.util.HashMap<>();

	/** Per entity riding a webline, when it began. */
	private static final java.util.Map<Integer, Float> RIDE_SINCE = new java.util.HashMap<>();

	private WebBodyPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (entity.getAttached(WebPower.UPSIDE) != null) {
			// hanging head down: eased over for as long as it lasts
			float now = entity.level().getGameTime() + partialTicks;
			float began = UPSIDE_SINCE.computeIfAbsent(entity.getId(), id -> now);
			if (UPSIDE_SINCE.size() > 64) {
				UPSIDE_SINCE.keySet().removeIf(id -> id != entity.getId() && entity.level().getEntity(id) == null);
			}
			state.setData(KEY, new Pose(WebPose.UPSIDE, 0, Mth.clamp((now - began) / UPSIDE_TURN, 0.0F, 1.0F), now));
			return;
		}
		UPSIDE_SINCE.remove(entity.getId());
		if (entity.getAttached(WebPower.PERCH) != null) {
			float now = entity.level().getGameTime() + partialTicks;
			float began = PERCH_SINCE.computeIfAbsent(entity.getId(), id -> now);
			if (PERCH_SINCE.size() > 64) {
				PERCH_SINCE.keySet().removeIf(id -> id != entity.getId() && entity.level().getEntity(id) == null);
			}
			state.setData(KEY, new Pose(WebPose.PERCH, 0, Mth.clamp((now - began) / PERCH_SETTLE, 0.0F, 1.0F), now));
			return;
		}
		PERCH_SINCE.remove(entity.getId());
		Integer ride = entity.getAttached(com.jaymospowers.power.web.WebLineRide.RIDE);
		if (ride != null) {
			// on a webline: stood on it (the balanced crouch) or hanging under it by the hands
			float now = entity.level().getGameTime() + partialTicks;
			float began = RIDE_SINCE.computeIfAbsent(entity.getId(), id -> now);
			if (RIDE_SINCE.size() > 64) {
				RIDE_SINCE.keySet().removeIf(id -> id != entity.getId() && entity.level().getEntity(id) == null);
			}
			int kind = ride == com.jaymospowers.power.web.WebLineRide.HANG ? WebPose.LINE_HANG : WebPose.PERCH;
			state.setData(KEY, new Pose(kind, 0, Mth.clamp((now - began) / PERCH_SETTLE, 0.0F, 1.0F), now));
			return;
		}
		RIDE_SINCE.remove(entity.getId());
		if (entity instanceof net.minecraft.world.entity.player.Player stilted && com.jaymospowers.power.web.WebStilts.up(stilted)) {
			// up on two tendrils: the legs hang (p is how high)
			state.setData(KEY, new Pose(WebPose.STILTS, 0, com.jaymospowers.power.web.WebStilts.height(stilted), entity.level().getGameTime() + partialTicks));
			return;
		}
		WebPose pose = entity.getAttached(WebPower.POSE);
		if (pose == null) {
			state.setData(KEY, null);
			return;
		}
		float time = entity.level().getGameTime() + partialTicks;
		float p = pose.progress(time - com.jaymospowers.combat.HeavyHold.delay(entity, pose.start(), partialTicks));
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		boolean ownView = entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
		boolean show = p >= 0.0F && p < 1.0F && !(ownView && WebPose.trick(pose.kind()));
		if (show && entity instanceof net.minecraft.world.entity.player.Player player
			&& (com.jaymospowers.client.freerun.CoreMotionClient.playing(player, "flip")
				|| pose.kind() == WebPose.HERO_LAND && com.jaymospowers.client.freerun.CoreMotionClient.playing(player, "motion"))) {
			show = false;
		}
		if (show && WebPose.acro(pose.kind()) && entity.onGround() && p > (pose.kind() == WebPose.STAND_BACKFLIP ? 0.3F : 0.15F)) {
			// Acrobatics: down on the feet before it was done, the body stops turning there and then
			show = false;
		}
		state.setData(KEY, show ? new Pose(pose.kind(), pose.side(), p, time) : null);
	}

	/** Eased 0-1-0 over the move: in fast, out slower. */
	private static float swell(float p) {
		float e = p < 0.3F ? p / 0.3F : 1.0F - (p - 0.3F) / 0.7F;
		return e * e * (3.0F - 2.0F * e);
	}

	/** The superhero landing eases down into its pose over this share of it (it used to snap down in a tenth). */
	static final float HERO_IN = 0.3F;

	/** Smoothstep of {@code x} clamped to 0-1. */
	private static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** 0 → 1 over {@code in}, held, then 1 → 0 from {@code out} to the end (eased). */
	private static float hold(float p, float in, float out) {
		return p < in ? ease(p / in) : p > out ? ease(1.0F - (p - out) / (1.0F - out)) : 1.0F;
	}

	/** After the body faces its way: the whole body spins, flips, rolls or sways about its middle. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Pose pose = state.getData(KEY);
		if (pose == null || state.deathTime > 0.0F) {
			return;
		}
		float middle = state.boundingBoxHeight / Math.max(entityScale, 0.01F) * 0.5F;
		float p = pose.p();
		float turn = p * p * (3.0F - 2.0F * p);
		switch (pose.kind()) {
			case WebPose.SPIN -> {
				// a full pirouette, leaning out of it
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 15.0F * swell(p));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.BACKFLIP -> {
				// over backwards, landing low
				float flip = Math.min(1.0F, p / 0.8F);
				flip = flip * flip * (3.0F - 2.0F * flip);
				poseStack.translate(0.0F, middle + 0.6F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, 360.0F * flip);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.ROLL -> {
				// ducked, then tumbling over a shoulder along the ground
				float roll = Mth.clamp((p - 0.15F) / 0.7F, 0.0F, 1.0F);
				roll = roll * roll * (3.0F - 2.0F * roll);
				float low = swell(p);
				poseStack.translate(0.0F, middle * (1.0F - 0.55F * low), 0.0F);
				poseStack.rotateDegrees(Axis.ZP, -pose.side() * 360.0F * roll);
				poseStack.rotateDegrees(Axis.XP, -35.0F * low);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.WEAVE -> {
				// a quick bob and weave: down and to one side, back through to the other
				float s = Mth.sin(p * Mth.TWO_PI);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 30.0F * s);
				poseStack.rotateDegrees(Axis.XP, -20.0F * swell(p));
				poseStack.translate(0.0F, -middle - 0.25F * swell(p), 0.0F);
			}
			case WebPose.FRONT_FLIP -> {
				// tucked, over forwards, popping up a little off the release
				poseStack.translate(0.0F, middle + 0.3F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * ease(p / 0.85F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.BACK_FLIP -> {
				// tucked, over backwards in the air (Motion patch 0's air flip)
				poseStack.translate(0.0F, middle + 0.3F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, 360.0F * ease(p / 0.85F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.CORKSCREW -> {
				// laid out flat ahead like a dive, twisting a full turn along the body
				float lay = Mth.sin(p * Mth.PI);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -70.0F * lay);
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.CARTWHEEL -> {
				// an aerial cartwheel: over sideways, arms and legs spread like a star
				poseStack.translate(0.0F, middle + 0.2F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 360.0F * ease(p / 0.9F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.TWIRL -> {
				// still on the web: a full turn around the line, hanging from the hand
				float hand = middle * 1.9F;
				poseStack.translate(0.0F, hand, 0.0F);
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 12.0F * swell(p));
				poseStack.translate(0.0F, -hand, 0.0F);
			}
			case WebPose.GIANT -> {
				// a gymnast's giant swing: the body goes right round over the hand on the web
				float hand = middle * 2.2F;
				poseStack.translate(0.0F, hand, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * turn);
				poseStack.translate(0.0F, -hand, 0.0F);
			}
			case WebPose.HERO_LAND -> {
				// slammed down onto one knee and a fist, head bowed, then up
				float low = hold(p, HERO_IN, 0.72F);
				float hips = middle * 0.85F;
				poseStack.translate(0.0F, -0.55F * low, 0.0F);
				poseStack.translate(0.0F, hips, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -28.0F * low);
				poseStack.translate(0.0F, -hips, 0.0F);
			}
			case WebPose.LAND_ROLL -> {
				// carried straight on into a forward roll along the ground, up at the end of it
				float low = swell(p);
				poseStack.translate(0.0F, middle * (1.0F - 0.55F * low), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * ease((p - 0.1F) / 0.75F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.WINGS_LAND -> {
				// the wings flare (leaning back to brake), then a spin down into a crouch as they fold
				float flare = p < 0.3F ? ease(p / 0.15F) : ease(1.0F - (p - 0.3F) / 0.2F);
				float crouch = hold(p, 0.45F, 0.8F) * ease((p - 0.25F) / 0.2F);
				poseStack.translate(0.0F, -0.35F * crouch, 0.0F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * ease((p - 0.2F) / 0.5F));
				poseStack.rotateDegrees(Axis.XP, 30.0F * flare - 15.0F * crouch);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.UPSIDE -> {
				// turned over about the middle, head down, with a slow sway
				float turn2 = ease(pose.p());
				float sway = Mth.sin(pose.time() * 0.09F) * 4.0F * turn2;
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, 180.0F * turn2);
				poseStack.rotateDegrees(Axis.ZP, sway);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.PERCH -> {
				// sunk into a crouch, leaning a little forward over the feet
				float e2 = ease(pose.p());
				poseStack.translate(0.0F, -0.28F * e2, 0.0F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, 10.0F * e2);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.GLIDE_KICK -> {
				// laid back with the feet thrown out ahead, held, then folding away
				float kick = hold(pose.p(), 0.2F, 0.6F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -35.0F * kick);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.RISING_BLOW -> {
				// thrown up and back off the blow, the body arching away
				float up = hold(pose.p(), 0.2F, 0.6F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, 25.0F * up);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.DIVE_KICK -> {
				// laid back, both feet driven down and ahead
				float dive = hold(pose.p(), 0.1F, 0.9F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -55.0F * dive);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.SPIN_STRIKE -> {
				// a full turn about the upright, the body leaning into it
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 12.0F * swell(p));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.ROAR -> {
				// hunched over and shuddering while it builds, then reared back as it roars, then upright again
				float p2 = pose.p();
				float hunch = roarHunch(p2), rear = roarRear(p2);
				float shudder = Mth.sin(pose.time() * 2.9F) * 2.5F * hunch;
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -22.0F * hunch + 18.0F * rear);
				poseStack.rotateDegrees(Axis.ZP, shudder);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.SPIKES -> {
				// the surge: dropped into a crouch, curled over, trembling as it gathers; then thrown open, chest out, leaning back
				float gather = spikeGather(p), burst = spikeBurst(p);
				float shudder = Mth.sin(pose.time() * 3.7F) * 2.0F * gather;
				poseStack.translate(0.0F, -0.3F * gather + 0.06F * burst, 0.0F);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -26.0F * gather + 14.0F * burst);
				poseStack.rotateDegrees(Axis.ZP, shudder);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.STAND_BACKFLIP -> {
				// Acrobatics: a lean back off the arm swing, then heels over head about the middle, out of it onto the feet
				float flip = ease((p - 0.12F) / 0.72F);
				float lean = ease(p / 0.12F) * (1.0F - ease((p - 0.12F) / 0.2F));
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, 360.0F * flip + 12.0F * lean);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.SIDE_FLIP -> {
				// a tucked side flip: over sideways with no hands, knees in
				poseStack.translate(0.0F, middle + 0.25F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 360.0F * ease(p / 0.85F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.AIR_SPIN -> {
				// a tornado spin: a full turn about the upright, leaning into it
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 10.0F * swell(p));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.TOE_TOUCH -> {
				// a toe touch: piked forward a little as the legs come up
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -18.0F * swell(p));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.SWAN -> {
				// a swan: arched back, chest to the sky, held and let go
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, 28.0F * hold(p, 0.25F, 0.7F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.LAYOUT_TWIST -> {
				// a straight back flip with a full twist along the body on the way round
				poseStack.translate(0.0F, middle + 0.2F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, 360.0F * ease(p / 0.88F));
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * ease((p - 0.2F) / 0.55F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.DOUBLE_FRONT -> {
				// tucked tight, over forwards twice
				poseStack.translate(0.0F, middle + 0.3F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -720.0F * ease(p / 0.88F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.DOUBLE_BACK -> {
				// tucked tight, over backwards twice
				poseStack.translate(0.0F, middle + 0.3F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, 720.0F * ease(p / 0.88F));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.BUTTERFLY -> {
				// a butterfly twist: laid out near flat, face down, spun a full turn about the upright
				float lay = Mth.sin(Mth.clamp(p, 0.0F, 1.0F) * Mth.PI);
				poseStack.rotateDegrees(Axis.YP, pose.side() * 360.0F * turn);
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -75.0F * lay);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.SWAN_DIVE -> {
				// thrown out of the release and laid out flat ahead, back arched, then folding back upright
				float lay = hold(p, 0.3F, 0.65F);
				poseStack.translate(0.0F, middle + 0.25F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -80.0F * lay);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.PIKE_FLIP -> {
				// over forwards folded at the hips, so the turn is about the hips and quicker for it
				float hips = middle * 0.85F;
				poseStack.translate(0.0F, hips + 0.35F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * ease(p / 0.8F));
				poseStack.translate(0.0F, -hips, 0.0F);
			}
			case WebPose.SIDE_ROLL -> {
				// a tucked aerial roll over a shoulder, sideways, the head leading it round
				poseStack.translate(0.0F, middle + 0.3F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.ZP, pose.side() * 360.0F * ease(p / 0.85F));
				poseStack.rotateDegrees(Axis.XP, -15.0F * swell(p));
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.TWIST_FLIP -> {
				// over backwards with a half twist, so it comes out facing the other way round
				poseStack.translate(0.0F, middle + 0.4F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, 360.0F * ease(p / 0.8F));
				poseStack.rotateDegrees(Axis.YP, pose.side() * 180.0F * turn);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.HANDSPRING -> {
				// over forwards about the hands, which reach the ground (the air) a body's length below the hips
				float hands = middle * 0.45F;
				poseStack.translate(0.0F, hands + 0.55F * swell(p), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * ease(p / 0.85F));
				poseStack.translate(0.0F, -hands, 0.0F);
			}
			case WebPose.DIVE_ROLL -> {
				// laid out along the dive and rolling about its own length; a roll that carries on (side 2) is already laid out
				float lay = Math.abs(pose.side()) >= 2 ? 1.0F : ease(p / 0.2F);
				float roll = (pose.side() < 0 ? -1.0F : 1.0F) * 360.0F * p;
				poseStack.translate(0.0F, middle, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -75.0F * lay);
				poseStack.rotateDegrees(Axis.YP, roll);
				poseStack.translate(0.0F, -middle, 0.0F);
			}
			case WebPose.LOOP_FLIP -> {
				// the whole body going round over the anchor, slowly at the top: the hand is the middle of the turn
				float hand = middle * 2.0F;
				poseStack.translate(0.0F, hand, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -360.0F * turn);
				poseStack.translate(0.0F, -hand, 0.0F);
			}
			case WebPose.RAGDOLL -> {
				// flat on the back, a little twitch to it
				float fall = Math.min(1.0F, p * 6.0F);
				float twitch = Mth.sin(pose.time() * 0.8F) * 4.0F * (1.0F - p);
				poseStack.translate(0.0F, 0.2F * fall, 0.0F);
				poseStack.rotateDegrees(Axis.XP, -90.0F * fall);
				poseStack.rotateDegrees(Axis.ZP, twitch);
			}
			default -> {
				WebAttackPoses.rotate(pose, poseStack, middle);
				WebSuitPoses.rotate(pose, poseStack, middle);
			}
		}
	}

	/** After the model animates: tucked for a flip or roll, arms out for the spin, limp for the ragdoll. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Pose pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		float e = swell(pose.p());
		switch (pose.kind()) {
			case WebPose.SPIN -> {
				set(h.rightArm, -0.3F, 0.0F, 1.3F, e);
				set(h.leftArm, -0.3F, 0.0F, -1.3F, e);
			}
			case WebPose.BACKFLIP, WebPose.ROLL -> {
				// knees to chest, arms hugging them
				set(h.rightLeg, -1.9F, 0.0F, 0.1F, e);
				set(h.leftLeg, -1.9F, 0.0F, -0.1F, e);
				set(h.rightArm, -1.6F, -0.3F, 0.2F, e);
				set(h.leftArm, -1.6F, 0.3F, -0.2F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, 0.6F);
			}
			case WebPose.WEAVE -> {
				// guard up
				set(h.rightArm, -1.4F, -0.4F, 0.2F, e);
				set(h.leftArm, -1.4F, 0.4F, -0.2F, e);
				set(h.rightLeg, -0.4F, 0.0F, 0.1F, e);
			}
			case WebPose.FRONT_FLIP, WebPose.BACK_FLIP, WebPose.LAND_ROLL -> {
				set(h.rightLeg, -1.9F, 0.0F, 0.1F, e);
				set(h.leftLeg, -1.9F, 0.0F, -0.1F, e);
				set(h.rightArm, -1.6F, -0.3F, 0.2F, e);
				set(h.leftArm, -1.6F, 0.3F, -0.2F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, 0.6F);
			}
			case WebPose.CORKSCREW -> {
				// arms crossed tight on the chest, legs straight together: the twist goes faster for it
				set(h.rightArm, -1.3F, -0.9F, 0.0F, e);
				set(h.leftArm, -1.3F, 0.9F, 0.0F, e);
				set(h.rightLeg, 0.1F, 0.0F, 0.02F, e);
				set(h.leftLeg, 0.1F, 0.0F, -0.02F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, -0.4F);
			}
			case WebPose.CARTWHEEL -> {
				// a star: arms up and out, legs split
				set(h.rightArm, 0.0F, 0.0F, 2.5F, e);
				set(h.leftArm, 0.0F, 0.0F, -2.5F, e);
				set(h.rightLeg, 0.0F, 0.0F, 0.7F, e);
				set(h.leftLeg, 0.0F, 0.0F, -0.7F, e);
			}
			case WebPose.TWIRL -> {
				// one knee drawn up, the other leg pointed (the arms stay on the web)
				set(h.rightLeg, -1.2F, 0.0F, 0.15F, e);
				set(h.leftLeg, 0.2F, 0.0F, -0.05F, e);
			}
			case WebPose.GIANT -> {
				// straight through the bottom, tucked over the top
				float tuck = Mth.sin(pose.p() * Mth.PI);
				set(h.rightLeg, -1.6F * tuck, 0.0F, 0.05F, e);
				set(h.leftLeg, -1.6F * tuck, 0.0F, -0.05F, e);
			}
			case WebPose.HERO_LAND -> {
				float low = hold(pose.p(), HERO_IN, 0.72F);
				// right knee down behind, left foot planted ahead
				set(h.rightLeg, 1.35F, 0.0F, 0.1F, low);
				set(h.leftLeg, -1.35F, 0.0F, -0.15F, low);
				// right fist on the ground, left arm out behind for balance
				set(h.rightArm, -0.25F, 0.0F, 0.15F, low);
				set(h.leftArm, 0.7F, 0.0F, -0.6F, low);
				// head bowed at the impact, looking up before rising
				h.head.xRot = Mth.lerp(low, h.head.xRot, pose.p() < 0.45F ? 0.7F : -0.2F);
			}
			case WebPose.WINGS_LAND -> {
				float p = pose.p();
				float flare = p < 0.3F ? ease(p / 0.15F) : ease(1.0F - (p - 0.3F) / 0.2F);
				float crouch = hold(p, 0.45F, 0.8F) * ease((p - 0.25F) / 0.2F);
				// wings thrown up and wide to catch the air, then wrapped down and in as you spin
				set(h.rightArm, 0.2F, 0.0F, 2.3F, flare);
				set(h.leftArm, 0.2F, 0.0F, -2.3F, flare);
				set(h.rightArm, 0.5F, 0.0F, 0.9F, crouch * (1.0F - flare));
				set(h.leftArm, 0.5F, 0.0F, -0.9F, crouch * (1.0F - flare));
				set(h.rightLeg, -1.1F, 0.0F, 0.2F, crouch);
				set(h.leftLeg, 0.6F, 0.0F, -0.2F, crouch);
			}
			case WebPose.UPSIDE -> {
				// the arms hang loose toward the ground (up the body, turned over), the legs together
				float e2 = ease(pose.p());
				if (living.getData(WebArms.KEY) == null) {
					float drift = Mth.sin(pose.time() * 0.11F) * 0.12F;
					set(h.rightArm, 3.0F + drift, 0.0F, 0.25F, e2);
					set(h.leftArm, 3.0F - drift, 0.0F, -0.25F, e2);
				}
				set(h.rightLeg, 0.0F, 0.0F, 0.05F, e2);
				set(h.leftLeg, 0.0F, 0.0F, -0.05F, e2);
			}
			case WebPose.PERCH -> {
				// feet together, knees out, arms held wide for balance, a slight sway
				float e2 = ease(pose.p());
				float sway = Mth.sin(pose.time() * 0.07F) * 0.05F;
				set(h.rightLeg, -0.9F, 0.0F, 0.2F, e2);
				set(h.leftLeg, -0.9F, 0.0F, -0.2F, e2);
				set(h.rightArm, 0.1F, 0.0F, 1.25F + sway, e2);
				set(h.leftArm, 0.1F, 0.0F, -1.25F - sway, e2);
			}
			case WebPose.GLIDE_KICK -> {
				float kick = hold(pose.p(), 0.2F, 0.6F);
				// both feet together out in front, arms swept back for balance
				set(h.rightLeg, -1.55F, 0.0F, 0.05F, kick);
				set(h.leftLeg, -1.55F, 0.0F, -0.05F, kick);
				set(h.rightArm, 0.9F, 0.0F, 0.5F, kick);
				set(h.leftArm, 0.9F, 0.0F, -0.5F, kick);
				h.head.xRot = Mth.lerp(kick, h.head.xRot, -0.2F);
			}
			case WebPose.RISING_BLOW -> {
				// the right fist driven up, the left guarding, one knee lifted
				float up = hold(pose.p(), 0.2F, 0.6F);
				set(h.rightArm, -3.0F, 0.0F, 0.2F, up);
				set(h.leftArm, -1.3F, 0.4F, -0.3F, up);
				set(h.rightLeg, -1.2F, 0.0F, 0.1F, up);
				set(h.leftLeg, 0.2F, 0.0F, -0.1F, up);
			}
			case WebPose.DIVE_KICK -> {
				// both feet together out in front, arms swept back
				float dive = hold(pose.p(), 0.1F, 0.9F);
				set(h.rightLeg, -1.55F, 0.0F, 0.05F, dive);
				set(h.leftLeg, -1.55F, 0.0F, -0.05F, dive);
				set(h.rightArm, 0.9F, 0.0F, 0.5F, dive);
				set(h.leftArm, 0.9F, 0.0F, -0.5F, dive);
			}
			case WebPose.SPIN_STRIKE -> {
				// arms flung wide, one leg out for the sweep
				set(h.rightArm, -0.3F, 0.0F, 1.5F, e);
				set(h.leftArm, -0.3F, 0.0F, -1.5F, e);
				set(h.rightLeg, -1.0F, 0.0F, 0.5F, e);
				set(h.leftLeg, 0.1F, 0.0F, -0.1F, e);
			}
			case WebPose.ROAR -> {
				float p = pose.p();
				float hunch = roarHunch(p), rear = roarRear(p);
				float t = pose.time();
				// clutching in, trembling, as the suit crawls over you
				float tremble = Mth.sin(t * 3.1F) * 0.12F;
				set(h.rightArm, -0.9F + tremble, -0.5F, 0.35F, hunch);
				set(h.leftArm, -0.9F - tremble, 0.5F, -0.35F, hunch);
				h.head.xRot = Mth.lerp(hunch, h.head.xRot, 0.55F);
				// then flung wide and back, head thrown back, legs braced
				set(h.rightArm, 0.45F, 0.0F, 1.7F, rear);
				set(h.leftArm, 0.45F, 0.0F, -1.7F, rear);
				set(h.rightLeg, 0.0F, 0.0F, 0.32F, Math.max(hunch * 0.5F, rear));
				set(h.leftLeg, 0.0F, 0.0F, -0.32F, Math.max(hunch * 0.5F, rear));
				h.head.xRot = Mth.lerp(rear, h.head.xRot, -0.75F);
			}
			case WebPose.SPIKES -> {
				// gathering: arms crossed tight over the chest, knees bent, head down, trembling;
				// the burst: arms flung out wide and up, legs braced apart, head thrown back
				float gather = spikeGather(pose.p()), burst = spikeBurst(pose.p());
				float tremble = Mth.sin(pose.time() * 3.3F) * 0.1F * gather;
				set(h.rightArm, -1.5F + tremble, -0.9F, 0.2F, gather);
				set(h.leftArm, -1.5F - tremble, 0.9F, -0.2F, gather);
				set(h.rightLeg, -0.7F, 0.0F, 0.15F, gather);
				set(h.leftLeg, -0.7F, 0.0F, -0.15F, gather);
				h.head.xRot = Mth.lerp(gather, h.head.xRot, 0.6F);
				set(h.rightArm, -0.5F, 0.0F, 1.9F, burst);
				set(h.leftArm, -0.5F, 0.0F, -1.9F, burst);
				set(h.rightLeg, 0.0F, 0.0F, 0.35F, burst);
				set(h.leftLeg, 0.0F, 0.0F, -0.35F, burst);
				h.head.xRot = Mth.lerp(burst, h.head.xRot, -0.6F);
			}
			case WebPose.STAND_BACKFLIP -> {
				// arms swung up overhead to throw it, then knees to chest over the top, opening out to land
				float p = pose.p();
				float up = ease(p / 0.12F) * (1.0F - ease((p - 0.3F) / 0.15F));
				float tuck = ease((p - 0.28F) / 0.15F) * (1.0F - ease((p - 0.7F) / 0.15F));
				set(h.rightArm, -2.8F, 0.0F, 0.2F, up);
				set(h.leftArm, -2.8F, 0.0F, -0.2F, up);
				set(h.rightLeg, -1.8F, 0.0F, 0.1F, tuck);
				set(h.leftLeg, -1.8F, 0.0F, -0.1F, tuck);
				set(h.rightArm, -1.5F, -0.3F, 0.2F, tuck);
				set(h.leftArm, -1.5F, 0.3F, -0.2F, tuck);
				h.head.xRot = Mth.lerp(tuck, h.head.xRot, 0.5F);
			}
			case WebPose.SIDE_FLIP, WebPose.DOUBLE_FRONT, WebPose.DOUBLE_BACK -> {
				// knees to chest, arms hugging them
				set(h.rightLeg, -1.9F, 0.0F, 0.1F, e);
				set(h.leftLeg, -1.9F, 0.0F, -0.1F, e);
				set(h.rightArm, -1.6F, -0.3F, 0.2F, e);
				set(h.leftArm, -1.6F, 0.3F, -0.2F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, 0.6F);
			}
			case WebPose.AIR_SPIN -> {
				// one knee drawn up, the other leg straight, arms wrapped across the chest
				set(h.rightLeg, -1.4F, 0.0F, 0.1F, e);
				set(h.leftLeg, 0.1F, 0.0F, -0.05F, e);
				set(h.rightArm, -1.3F, -0.9F, 0.0F, e);
				set(h.leftArm, -1.3F, 0.9F, 0.0F, e);
			}
			case WebPose.TOE_TOUCH -> {
				// legs straddled out level, hands reaching for the toes
				set(h.rightLeg, -1.45F, 0.0F, 0.9F, e);
				set(h.leftLeg, -1.45F, 0.0F, -0.9F, e);
				set(h.rightArm, -1.5F, 0.0F, 0.75F, e);
				set(h.leftArm, -1.5F, 0.0F, -0.75F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, 0.35F);
			}
			case WebPose.SWAN -> {
				// arms spread wide like wings, legs together and bent back at the knee, head back
				float arch = hold(pose.p(), 0.25F, 0.7F);
				set(h.rightArm, 0.3F, 0.0F, 1.6F, arch);
				set(h.leftArm, 0.3F, 0.0F, -1.6F, arch);
				set(h.rightLeg, 0.45F, 0.0F, 0.02F, arch);
				set(h.leftLeg, 0.45F, 0.0F, -0.02F, arch);
				h.head.xRot = Mth.lerp(arch, h.head.xRot, -0.5F);
			}
			case WebPose.LAYOUT_TWIST -> {
				// straight as a board: arms crossed tight on the chest, legs together, so the twist goes fast
				set(h.rightArm, -1.3F, -0.9F, 0.0F, e);
				set(h.leftArm, -1.3F, 0.9F, 0.0F, e);
				set(h.rightLeg, 0.05F, 0.0F, 0.02F, e);
				set(h.leftLeg, 0.05F, 0.0F, -0.02F, e);
			}
			case WebPose.BUTTERFLY -> {
				// arms flung out wide, legs scissored apart behind
				set(h.rightArm, -0.2F, 0.0F, 1.4F, e);
				set(h.leftArm, -0.2F, 0.0F, -1.4F, e);
				set(h.rightLeg, 0.7F, 0.0F, 0.15F, e);
				set(h.leftLeg, -0.5F, 0.0F, -0.15F, e);
			}
			case WebPose.SWAN_DIVE -> {
				// arms spread wide like wings, legs together and straight, head up
				float arch = hold(pose.p(), 0.3F, 0.65F);
				set(h.rightArm, 0.4F, 0.0F, 1.7F, arch);
				set(h.leftArm, 0.4F, 0.0F, -1.7F, arch);
				set(h.rightLeg, 0.35F, 0.0F, 0.05F, arch);
				set(h.leftLeg, 0.35F, 0.0F, -0.05F, arch);
				h.head.xRot = Mth.lerp(arch, h.head.xRot, -0.7F);
			}
			case WebPose.PIKE_FLIP -> {
				// legs straight out in front, hands reaching for the toes
				float pike = hold(pose.p(), 0.2F, 0.75F);
				set(h.rightLeg, -1.55F, 0.0F, 0.05F, pike);
				set(h.leftLeg, -1.55F, 0.0F, -0.05F, pike);
				set(h.rightArm, -1.5F, -0.1F, 0.1F, pike);
				set(h.leftArm, -1.5F, 0.1F, -0.1F, pike);
				h.head.xRot = Mth.lerp(pike, h.head.xRot, 0.45F);
			}
			case WebPose.SIDE_ROLL -> {
				// knees up, one arm across the chest and the other out for the turn
				set(h.rightLeg, -1.7F, 0.0F, 0.2F, e);
				set(h.leftLeg, -1.5F, 0.0F, -0.15F, e);
				set(h.rightArm, -1.4F, -0.8F, 0.0F, e);
				set(h.leftArm, -0.4F, 0.0F, -1.6F, e);
				h.head.xRot = Mth.lerp(e, h.head.xRot, 0.4F);
			}
			case WebPose.TWIST_FLIP -> {
				// tucked going over, then the arms thrown wide and the legs together to open out of the twist
				float p = pose.p();
				float tuck = ease((p - 0.05F) / 0.2F) * (1.0F - ease((p - 0.55F) / 0.15F));
				float open = ease((p - 0.55F) / 0.2F);
				set(h.rightLeg, -1.8F, 0.0F, 0.1F, tuck);
				set(h.leftLeg, -1.8F, 0.0F, -0.1F, tuck);
				set(h.rightArm, -1.5F, -0.3F, 0.2F, tuck);
				set(h.leftArm, -1.5F, 0.3F, -0.2F, tuck);
				set(h.rightArm, -0.3F, 0.0F, 1.6F, open);
				set(h.leftArm, -0.3F, 0.0F, -1.6F, open);
				set(h.rightLeg, 0.1F, 0.0F, 0.15F, open);
				set(h.leftLeg, 0.1F, 0.0F, -0.15F, open);
			}
			case WebPose.HANDSPRING -> {
				// arms straight out ahead (to the ground), the legs split wide as it goes over
				float p = pose.p();
				float reach = ease(p / 0.15F) * (1.0F - ease((p - 0.7F) / 0.2F));
				float split = hold(p, 0.3F, 0.65F);
				set(h.rightArm, -3.0F, 0.0F, 0.15F, reach);
				set(h.leftArm, -3.0F, 0.0F, -0.15F, reach);
				set(h.rightLeg, -0.3F, 0.0F, 0.75F, split);
				set(h.leftLeg, -0.3F, 0.0F, -0.75F, split);
				h.head.xRot = Mth.lerp(reach, h.head.xRot, 0.5F);
			}
			case WebPose.DIVE_ROLL -> {
				// arms swept back along the body and the legs together, so the roll is a clean one
				float dive = Math.abs(pose.side()) >= 2 ? 1.0F : ease(pose.p() / 0.2F);
				set(h.rightArm, 0.1F, 0.0F, 0.25F, dive);
				set(h.leftArm, 0.1F, 0.0F, -0.25F, dive);
				set(h.rightLeg, 0.05F, 0.0F, 0.04F, dive);
				set(h.leftLeg, 0.05F, 0.0F, -0.04F, dive);
				h.head.xRot = Mth.lerp(dive, h.head.xRot, -0.5F);
			}
			case WebPose.LOOP_FLIP -> {
				// the hands stay on the web: the legs tuck going over the top
				float tuck = Mth.sin(pose.p() * Mth.PI);
				set(h.rightLeg, -1.7F * tuck, 0.0F, 0.05F, e);
				set(h.leftLeg, -1.7F * tuck, 0.0F, -0.05F, e);
			}
			case WebPose.LINE_HANG -> {
				// hanging by both hands from the line above: arms straight up, legs loose and swaying a little
				float e2 = ease(pose.p());
				float sway = Mth.sin(pose.time() * 0.12F) * 0.12F;
				set(h.rightArm, -3.05F, 0.0F, 0.14F, e2);
				set(h.leftArm, -3.05F, 0.0F, -0.14F, e2);
				set(h.rightLeg, 0.1F + sway, 0.0F, 0.07F, e2);
				set(h.leftLeg, 0.1F - sway, 0.0F, -0.07F, e2);
				h.head.xRot = Mth.lerp(e2, h.head.xRot, -0.3F);
			}
			case WebPose.RAGDOLL -> {
				float t = pose.time();
				float give = 1.0F - pose.p() * 0.7F;
				h.rightArm.xRot = -0.4F + Mth.sin(t * 0.9F) * 0.5F * give;
				h.rightArm.zRot = 1.0F;
				h.leftArm.xRot = -0.3F + Mth.sin(t * 0.9F + 2.0F) * 0.5F * give;
				h.leftArm.zRot = -1.0F;
				h.rightLeg.xRot = 0.1F + Mth.sin(t * 0.7F + 1.0F) * 0.3F * give;
				h.rightLeg.zRot = 0.3F;
				h.leftLeg.xRot = 0.1F + Mth.sin(t * 0.7F + 3.0F) * 0.3F * give;
				h.leftLeg.zRot = -0.3F;
				h.head.xRot = 0.3F;
			}
			default -> {
				WebAttackPoses.applyModel(h, pose);
				WebSuitPoses.applyModel(h, pose);
			}
		}
	}

	/** Spike Burst's gather (curled in until it bursts) and burst (thrown open, easing back by the end). */
	private static float spikeGather(float p) {
		float g = com.jaymospowers.power.web.WebSymbiote.SPIKE_GATHER_TICKS / (float)com.jaymospowers.power.web.WebSymbiote.SPIKE_POSE_TICKS;
		return p < g ? ease(p / g) : 1.0F - ease((p - g) / 0.05F);
	}

	private static float spikeBurst(float p) {
		float g = com.jaymospowers.power.web.WebSymbiote.SPIKE_GATHER_TICKS / (float)com.jaymospowers.power.web.WebSymbiote.SPIKE_POSE_TICKS;
		return p < g ? 0.0F : hold((p - g) / (1.0F - g), 0.06F, 0.6F);
	}

	/** A roar's two halves: hunched while it builds (to just before it roars), and reared back through the roar. */
	private static float roarHunch(float p) {
		float blast = com.jaymospowers.power.web.WebSymbiote.ROAR_BLAST_AT / (float)com.jaymospowers.power.web.WebSymbiote.ROAR_TICKS;
		return p < blast - 0.06F ? ease(p / 0.15F) : ease(1.0F - (p - blast + 0.06F) / 0.06F);
	}

	private static float roarRear(float p) {
		float blast = com.jaymospowers.power.web.WebSymbiote.ROAR_BLAST_AT / (float)com.jaymospowers.power.web.WebSymbiote.ROAR_TICKS;
		return p < blast - 0.06F ? 0.0F : p < 0.85F ? ease((p - blast + 0.06F) / 0.06F) : ease((1.0F - p) / 0.15F);
	}

	private static void set(ModelPart part, float x, float y, float z, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, x);
		part.yRot = Mth.lerp(amount, part.yRot, y);
		part.zRot = Mth.lerp(amount, part.zRot, z);
	}
}
