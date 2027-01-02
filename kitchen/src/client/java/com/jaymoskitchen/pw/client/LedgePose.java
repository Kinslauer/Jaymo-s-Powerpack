package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Ledge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How a player on a ledge looks, for everyone: hanging, the body square to the wall with both arms up on the edge and
 * the legs dangling, swaying a little from the hands; climbing, the arms pull down and press on the top while the body
 * leans in over it, the right knee comes up onto the edge, then the left, and they stand. (0.15.42) Catching the edge
 * eases in ({@link PoseBlend}): the arms come up on springs, the body swings in under the hands from the catch and
 * settles into the hang, the legs swinging after it; letting go or standing eases back out.
 * <p>
 * (0.15.108) The prone climb into a low gap: the arms pull down and press on the top as the body comes up, then it tips
 * forward over the edge onto its belly, arms reaching ahead and legs straightening out behind, ending in vanilla's own
 * crawl tilt so the crawl ({@code CrawlPose}) takes over without a jump. The crawl's 0.6-high body is lifted at the start
 * (eyes kept level), so the model is let back down by as much until it has tipped over.
 * <p>
 * (Parkour animations, docs/CombatAnimations-Plan.md) The climb up over the edge is a keyed clip
 * ({@code player_freerun_ledge_mantle}, written by tools/gen_freerun_clips.py, opened in Blockbench like any of the pack's
 * animations): a pull-up with the elbows bending, the elbows over the edge into a straight-armed press, the right foot up
 * onto the edge and the left knee after it. Hanging and shimmying keep their own motion (the catch, the sway, the hands
 * off the edge in turn) with keyed elbow and knee folds over it ({@code player_freerun_ledge_hang},
 * {@code player_freerun_shimmy}), drawn by {@link #bendLimbs}. A clip that won't load leaves the hand-written pose.
 */
public final class LedgePose {
	/** The catch: the swing in under the hands (degrees), how fast it swings (radians a second) and dies away (per second). */
	static final float CATCH_SWING = 9.0F, CATCH_SWING_RATE = 7.0F, CATCH_SWING_DECAY = 2.6F;
	/** The legs swinging after the body on the catch (radians), and the arms taking the jolt (radians, bent a little more). */
	static final float CATCH_LEGS = 0.35F, CATCH_ARMS = 0.18F;
	/** How quick the hang comes on (the weight's spring, times its usual). */
	static final float ENTRY_SPEED = 1.4F;
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("ledge");
	/** Hanging: the sway from the hands (degrees, and radians a tick) and the legs' dangle (radians). */
	static final float SWAY_DEGREES = 3.0F, SWAY_SPEED = 0.07F, DANGLE = 0.14F;
	/** Climbing: how far the body leans in over the edge at the most (degrees). */
	static final float CLIMB_LEAN_DEGREES = 38.0F;
	/** Arms up on the edge (radians: straight up is -PI, a little forward toward the wall) and spread apart. */
	static final float ARM_UP = -2.85F, ARM_SPREAD = 0.2F;
	/** Hanging they go up beside the head, a little out from it (radians; an arm that's up goes out the other way round from one that's down). */
	static final float ARM_APART = 0.14F;
	/** Arms pressing down on the top during the climb, and the knee brought up onto the edge (radians). */
	static final float ARM_PRESS = -0.45F, KNEE_UP = -1.5F;
	/** The hands' height over the feet while hanging (blocks): the sway turns about them. */
	static final float HANDS = 2.05F;
	/**
	 * (0.13.25) First person, placed straight in the view (vanilla's own arm placement undone): the shoulder's
	 * {x, y, z} (blocks, x toward the arm's side) and how far the arm tips away from you and out to its side (degrees),
	 * hanging and at the end of the press. Hanging, the arms rise from below the view to the hands on the edge at its
	 * top; climbing, the edge sinks through the view and the hands with it, gone under it by {@link #FP_GONE_AT}.
	 */
	static final float[] FP_HANG = {-0.05F, -0.55F, -0.45F, 12.0F, 10.0F}, FP_PRESS = {-0.05F, -0.95F, -0.5F, 35.0F, 8.0F};
	static final float FP_PRESS_END = 0.55F, FP_GONE_FROM = 0.5F, FP_GONE_AT = 1.0F, FP_GONE_DROP = 0.6F;

	/** (0.15.108) The prone climb: done tipping onto the belly by this far through it; the arms reach ahead past the head (radians). */
	static final float PRONE_TIPPED = 0.85F, PRONE_REACH = -2.7F;

	/** (ParCool track A) The shimmy, hand over hand: radians a tick of the hands' turn, how far a hand comes off the edge and reaches along it, and the body's sway with it (radians, degrees). */
	static final float SHUFFLE_RATE = 0.5F, SHUFFLE_LIFT = 0.45F, SHUFFLE_REACH = 0.35F, SHUFFLE_SWAY = 4.0F;

	/**
	 * {@code climb}: 0-1 through the climb, or -1 while hanging; {@code time}: ticks, for the sway; {@code prone}: (0.15.108)
	 * the climb onto the belly; {@code shuffle}: (ParCool track A) shimmying along the edge, -1 (to the hanger's left) to 1
	 * (to their right), 0 still.
	 */
	public record State(float climb, float time, boolean prone, float shuffle) {
	}

	/** The keyed clips (null if one won't load: the hand-written pose stays). */
	private static final @Nullable KeyframeClip MANTLE = KeyframeClip.load(JaymosPowers.MOD_ID, "player_freerun_ledge_mantle",
		"player_freerun_ledge_mantle");
	private static final @Nullable KeyframeClip HANG = KeyframeClip.load(JaymosPowers.MOD_ID, "player_freerun_ledge_hang", "player_freerun_ledge_hang");
	private static final @Nullable KeyframeClip SHIMMY = KeyframeClip.load(JaymosPowers.MOD_ID, "player_freerun_shimmy", "player_freerun_shimmy");
	private static final String[] FOLDS = {"right_elbow", "left_elbow", "right_knee", "left_knee"};
	/** Where the elbow folds: this many pixels down the arm from the shoulder (as SwingElbows). */
	static final float ELBOW = 4.0F;

	public static final RenderStateDataKey<State> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:ledge");

	private LedgePose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		Ledge.Hold hold = entity instanceof Player player ? Ledge.hold(player) : null;
		if (hold == null) {
			state.setData(KEY, null);
			return;
		}
		Player player = (Player)entity;
		float climb;
		if (player == Minecraft.getInstance().player) {
			// your own hold is the client's (the server's copy trails it, and outlasts a finished climb a little)
			if (!LedgeClient.active()) {
				state.setData(KEY, null);
				return;
			}
			climb = LedgeClient.localProgress(partialTicks);
		} else {
			climb = hold.climbing() ? Mth.clamp((player.level().getGameTime() - hold.start() + partialTicks) / hold.climbTicks(), 0.0F, 1.0F) : -1.0F;
		}
		if (climb >= 1.0F) {
			state.setData(KEY, null);
			return;
		}
		// square to the wall, the head free to look about within reason
		float head = state.bodyRot + state.yRot;
		state.bodyRot = hold.direction().toYRot();
		state.yRot = Mth.clamp(Mth.wrapDegrees(head - state.bodyRot), -70.0F, 70.0F);
		state.walkAnimationSpeed = 0.0F;
		boolean prone = hold.prone() && climb >= 0.0F;
		if (prone) {
			// (0.15.108) the crawl has begun: the tip onto the belly here stands in for vanilla's swimming tilt
			state.isVisuallySwimming = false;
			state.swimAmount = 0.0F;
			state.isCrouching = false;
		}
		// (ParCool track A) moving along the wall: the shimmy (read from the body's own motion, so it shows for everyone)
		net.minecraft.core.Direction right = hold.direction().getClockWise();
		double moved = (player.getX() - player.xo) * right.getStepX() + (player.getZ() - player.zo) * right.getStepZ();
		float shuffle = climb < 0.0F ? Mth.clamp((float)(moved / Ledge.SHIMMY_SPEED), -1.0F, 1.0F) : 0.0F;
		state.setData(KEY, new State(climb, player.tickCount + partialTicks, prone, Math.abs(shuffle) < 0.15F ? 0.0F : shuffle));
	}

	/** After the body faces its way: hanging, a slow sway from the hands; climbing, the lean in over the edge. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		State ledge = state.getData(KEY);
		if (ledge == null) {
			return;
		}
		PoseBlend.Track track = BLEND.peek(state.id);
		if (ledge.climb() < 0.0F) {
			float amount = track == null ? 0.0F : track.amount();
			// the swing in from the catch, dying away
			float age = track == null ? 10.0F : track.age();
			float swing = catchSwing(age);
			poseStack.translate(0.0F, HANDS, 0.0F);
			poseStack.rotateDegrees(Axis.ZP, Mth.sin(ledge.time() * SWAY_SPEED) * SWAY_DEGREES * amount);
			poseStack.rotateDegrees(Axis.XP, (Mth.sin(ledge.time() * SWAY_SPEED * 0.7F + 1.3F) * SWAY_DEGREES * 0.4F + swing * CATCH_SWING) * amount);
			// (ParCool track A) the body rocks from hand to hand as it shimmies
			poseStack.rotateDegrees(Axis.ZP, Mth.sin(ledge.time() * SHUFFLE_RATE) * SHUFFLE_SWAY * Math.abs(ledge.shuffle()) * amount);
			poseStack.translate(0.0F, -HANDS, 0.0F);
			return;
		}
		if (ledge.prone()) {
			// (0.15.108) let down by the crawl's lift (gone once tipped over), tipped forward about the feet into vanilla's crawl tilt
			float tip = proneTip(ledge.climb());
			float lifted = ledge.climb() * Ledge.PRONE_CLIMB_TICKS >= 1.0F ? 1.0F : 0.0F;
			poseStack.translate(0.0F, (float)-Ledge.PRONE_EYE_KEEP * lifted * (1.0F - tip), 0.0F);
			poseStack.rotateDegrees(Axis.XP, -90.0F * tip);
			poseStack.translate(0.0F, -tip, 0.3F * tip);
			return;
		}
		// (a negative turn about X tips the top forward) leaning in most as the knee comes up, upright again to stand
		float lean = Mth.sin(Mth.PI * Math.min(1.0F, ledge.climb() / 0.9F));
		poseStack.translate(0.0F, 0.9F, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -CLIMB_LEAN_DEGREES * lean);
		poseStack.translate(0.0F, -0.9F, 0.0F);
	}

	/** The swing in under the hands after the catch, {@code age} seconds on (about -1 to 1, dying away). */
	private static float catchSwing(float age) {
		return (float)Math.exp(-age * CATCH_SWING_DECAY) * Mth.sin(age * CATCH_SWING_RATE);
	}

	/** Right after the model animates: the arms on the edge, the legs dangling or climbing, eased in and out. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		State ledge = state.getData(KEY);
		PoseBlend.Track track = BLEND.track(state.id, ledge != null, 0.0F, ENTRY_SPEED);
		if (track == null) {
			return;
		}
		if (ledge == null) {
			track.apply(h, null);
			return;
		}
		PoseBlend.Frame frame = new PoseBlend.Frame(h);
		pose(h, ledge, track.age());
		frame.take(h);
		track.apply(h, frame);
	}

	static void pose(HumanoidModel<?> h, State ledge, float age) {
		h.body.xRot = 0.0F;
		h.body.yRot = 0.0F;
		float p = ledge.climb();
		if (p >= 0.0F && ledge.prone()) {
			proneModel(h, p);
			return;
		}
		if (p < 0.0F) {
			float t = ledge.time();
			float give = Mth.sin(t * SWAY_SPEED * 1.3F) * 0.04F;
			// the catch: the arms take the jolt, the legs swing on after the body (a beat behind it)
			float jolt = (float)Math.exp(-age * CATCH_SWING_DECAY * 1.5F) * CATCH_ARMS;
			float legs = catchSwing(Math.max(0.0F, age - 0.12F)) * CATCH_LEGS;
			// (ParCool track A) shimmying: one hand off the edge and along it, then the other after it
			float hand = Mth.sin(t * SHUFFLE_RATE);
			float shuffle = ledge.shuffle();
			float rightOff = Math.abs(shuffle) * Math.max(0.0F, hand), leftOff = Math.abs(shuffle) * Math.max(0.0F, -hand);
			set(h.rightArm, ARM_UP + give + jolt + rightOff * SHUFFLE_LIFT, 0.0F, -ARM_APART - Math.signum(shuffle) * rightOff * SHUFFLE_REACH);
			set(h.leftArm, ARM_UP - give + jolt + leftOff * SHUFFLE_LIFT, 0.0F, ARM_APART - Math.signum(shuffle) * leftOff * SHUFFLE_REACH);
			set(h.rightLeg, DANGLE * Mth.sin(t * 0.09F) + 0.05F - legs, 0.0F, 0.05F);
			set(h.leftLeg, DANGLE * Mth.sin(t * 0.09F + 2.1F) - 0.03F - legs * 0.8F, 0.0F, -0.05F);
			return;
		}
		if (MANTLE != null) {
			// the keyed climb (the lean in over the edge stays rotate's)
			clip(MANTLE, h.head, "head", p);
			clip(MANTLE, h.rightArm, "right_arm", p);
			clip(MANTLE, h.leftArm, "left_arm", p);
			// (out from the head while they're up, as they are out from the sides once they're down)
			h.rightArm.zRot *= Mth.cos(h.rightArm.xRot);
			h.leftArm.zRot *= Mth.cos(h.leftArm.xRot);
			clip(MANTLE, h.rightLeg, "right_leg", p);
			clip(MANTLE, h.leftLeg, "left_leg", p);
			return;
		}
		// the arms: pull down from overhead, press on the top, then come down to the sides as you stand
		float pull = smooth(p / 0.55F);
		float stand = smooth((p - 0.8F) / 0.2F);
		float arm = Mth.lerp(stand, Mth.lerp(pull, ARM_UP, ARM_PRESS), 0.0F);
		float spread = Mth.lerp(stand, Mth.lerp(pull, -ARM_APART, ARM_SPREAD * 1.6F), 0.05F);
		set(h.rightArm, arm, 0.0F, spread);
		set(h.leftArm, arm, 0.0F, -spread);
		// the right knee up onto the edge, then the left after it, both down to stand
		float right = smooth((p - 0.35F) / 0.3F) * (1.0F - smooth((p - 0.75F) / 0.25F));
		float left = smooth((p - 0.55F) / 0.25F) * (1.0F - smooth((p - 0.82F) / 0.18F));
		set(h.rightLeg, KNEE_UP * right + 0.1F * (1.0F - pull), 0.0F, 0.04F);
		set(h.leftLeg, KNEE_UP * 0.6F * left - 0.1F * (1.0F - pull), 0.0F, -0.04F);
	}

	/** {@code part} as {@code clip} keys {@code bone} at {@code share} of it, if it does. */
	private static void clip(KeyframeClip clip, ModelPart part, String bone, float share) {
		if (clip.has(bone)) {
			set(part, clip.partX(bone, share), clip.partY(bone, share), clip.partZ(bone, share));
		}
	}

	/**
	 * Last thing before the model is drawn: the elbows and knees the clips fold, climbing (the mantle's) or hanging (the
	 * hang's, over to the shimmy's as they move along the edge), eased in and out with the rest of the pose.
	 */
	public static void bendLimbs(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		State ledge = state.getData(KEY);
		PoseBlend.Track track = BLEND.peek(state.id);
		if (ledge == null || track == null || ledge.prone() && ledge.climb() >= 0.0F) {
			return;
		}
		float amount = track.amount();
		float[] folds = new float[4];
		if (ledge.climb() >= 0.0F) {
			if (MANTLE == null) {
				return;
			}
			for (int i = 0; i < 4; i++) {
				folds[i] = MANTLE.partX(FOLDS[i], ledge.climb());
			}
		} else {
			// the hang's loop, over to the shimmy's hand-over-hand as they move (its cycle the shimmy's own, SHUFFLE_RATE)
			float moving = Math.abs(ledge.shuffle());
			float hangShare = HANG == null ? 0.0F : (ledge.time() / 20.0F / HANG.length()) % 1.0F;
			float shimmyShare = (ledge.time() * SHUFFLE_RATE / Mth.TWO_PI) % 1.0F;
			if (ledge.shuffle() < 0.0F) {
				// (to the left, the left hand leads: the cycle half a turn on)
				shimmyShare = (shimmyShare + 0.5F) % 1.0F;
			}
			for (int i = 0; i < 4; i++) {
				float hang = HANG == null ? 0.0F : HANG.partX(FOLDS[i], hangShare);
				float shimmy = SHIMMY == null ? hang : SHIMMY.partX(FOLDS[i], shimmyShare);
				folds[i] = Mth.lerp(moving, hang, shimmy);
			}
		}
		// (KneeBend's + swings the lower half back: a forearm comes forward on a -, a shin goes back on a +)
		KneeBend.bend(h.rightArm, -folds[0] * amount, ELBOW, false);
		KneeBend.bend(h.leftArm, -folds[1] * amount, ELBOW, false);
		KneeBend.bend(h.rightLeg, folds[2] * amount);
		KneeBend.bend(h.leftLeg, folds[3] * amount);
	}

	/** (0.15.108) How far the body has tipped onto its belly (0-1) at {@code p} through the prone climb. */
	private static float proneTip(float p) {
		return smooth((p - 0.15F) / (PRONE_TIPPED - 0.15F));
	}

	/**
	 * (0.15.108) The prone climb: the arms pull down and press on the top, then reach on ahead as the body tips over; a
	 * knee comes up to the edge, then the legs straighten out behind; the head lifts to look ahead as vanilla's crawl does.
	 */
	private static void proneModel(HumanoidModel<?> h, float p) {
		float pull = smooth(p / 0.4F);
		float reach = smooth((p - 0.45F) / 0.45F);
		float arm = Mth.lerp(reach, Mth.lerp(pull, ARM_UP, ARM_PRESS), PRONE_REACH);
		float spread = Mth.lerp(pull, -ARM_APART, ARM_SPREAD * 1.6F) * (1.0F - reach) + 0.25F * reach;
		set(h.rightArm, arm, 0.0F, spread);
		set(h.leftArm, arm, 0.0F, -spread);
		float knee = smooth((p - 0.2F) / 0.25F) * (1.0F - smooth((p - 0.5F) / 0.35F));
		float dangle = 1.0F - pull;
		set(h.rightLeg, KNEE_UP * 0.7F * knee + 0.1F * dangle, 0.0F, 0.04F);
		set(h.leftLeg, -0.1F * dangle, 0.0F, -0.04F);
		h.head.xRot = Mth.lerp(proneTip(p), h.head.xRot, -Mth.PI / 4.0F);
	}

	/**
	 * First person on a ledge: how one arm sits ({@code right}: the right arm), or false to leave it out. Hanging, both
	 * hands reach up to the edge at the top of the view, taking the weight in turn; climbing ({@code climb} 0-1), the
	 * edge sinks through the view and the hands go down with it, out of sight before you stand. {@code equip} is the
	 * arm height vanilla's renderPlayerArm is then called with: its placement is undone here, so the arm sits exactly
	 * where this puts it.
	 */
	public static boolean firstPersonArm(PoseStack poseStack, float climb, float time, boolean right, float equip) {
		float side = right ? 1.0F : -1.0F;
		float hang = climb < 0.0F ? 1.0F : 0.0F;
		float press = climb < 0.0F ? 0.0F : smooth(climb / FP_PRESS_END);
		float gone = climb < 0.0F ? 0.0F : smooth((climb - FP_GONE_FROM) / (FP_GONE_AT - FP_GONE_FROM));
		if (gone >= 1.0F) {
			return false;
		}
		// hanging, the hands shift their grip a little, one then the other
		float shift = hang * Mth.sin(time * SWAY_SPEED * 1.3F + (right ? 0.0F : Mth.PI)) * 0.02F;
		poseStack.translate(side * Mth.lerp(press, FP_HANG[0], FP_PRESS[0]), Mth.lerp(press, FP_HANG[1], FP_PRESS[1]) + shift - gone * FP_GONE_DROP,
			Mth.lerp(press, FP_HANG[2], FP_PRESS[2]));
		poseStack.rotateDegrees(Axis.XP, -Mth.lerp(press, FP_HANG[3], FP_PRESS[3]));
		// (model space faces the other way: the arm's own side is -x there)
		poseStack.rotateDegrees(Axis.YP, 180.0F);
		poseStack.rotateDegrees(Axis.ZP, -side * Mth.lerp(press, FP_HANG[4], FP_PRESS[4]));
		undoVanillaArm(poseStack, side, equip);
		return true;
	}

	/** The inverse of vanilla's first-person arm placement (FirstPersonHandsAndItemsRenderer#renderPlayerArm, no swing). */
	public static void undoVanillaArm(PoseStack poseStack, float side, float equip) {
		poseStack.translate(-side * 5.6F, 0.0F, 0.0F);
		poseStack.rotateDegrees(Axis.YP, side * 135.0F);
		poseStack.rotateDegrees(Axis.XP, -200.0F);
		poseStack.rotateDegrees(Axis.ZP, -side * 120.0F);
		poseStack.translate(side * 1.0F, -3.6F, -3.5F);
		poseStack.rotateDegrees(Axis.YP, -side * 45.0F);
		poseStack.translate(-side * 0.64000005F, 0.6F + equip * 0.6F, 0.71999997F);
	}

	private static float smooth(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
