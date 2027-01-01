package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebBrute;
import com.jaymospowers.power.web.WebBruteArts;
import com.jaymospowers.power.web.WebHeldGrab;
import com.jaymospowers.power.web.WebPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The big body's own joints past the elbow and the knee (Andy: "the arms should be more posable so give them more joints
 * same with the legs"): each hand turns on a wrist and has four fingers and a thumb of two joints each, each foot turns on
 * an ankle and its toes bend ({@link WebHulkMesh}). They are set outright from the render state after the arms, legs,
 * elbows and knees are posed, so every move the body already had drives them:
 * <ul>
 * <li>standing, the hands hang loose and the fingers work slowly, one after another;
 * <li>walking, each foot stays flat while it carries, rolls up onto its toes behind and hangs as it swings through;
 * <li>running, the palms land flat in turn, claws ahead, the elbows folding so they meet the ground;
 * <li>striking, holding, tearing, climbing or roaring, the hands close, hook or splay as the move asks ({@link #grip});
 * <li>holding something in the grab, the hand goes to where the thing is ({@link #aim}).
 * </ul>
 * Small tendrils of its own sway off the shoulders and forearms, out while the big ones are.
 */
public final class WebHulkLimbs {
	// ===== the look: knobs to tweak ==================================================================================
	/** A hand's {@code grip} runs from -1 (splayed) through 0 (hanging loose) to 1 (a fist): each finger's knuckle and tip at each (radians). */
	static final float KNUCKLE_OPEN = -0.4F, KNUCKLE_LOOSE = 0.12F, KNUCKLE_FIST = 1.45F, TIP_OPEN = 0.2F, TIP_LOOSE = 0.5F, TIP_FIST = 1.55F;
	/** How far apart the fingers fan hanging loose and splayed (radians, finger to finger). */
	static final float FAN = 0.05F, FAN_OPEN = 0.2F;
	/** The thumb: forward and in across the palm, at rest and in a fist, and its tip. */
	static final float THUMB_AHEAD = -0.35F, THUMB_IN = 0.55F, THUMB_FIST = 0.75F, THUMB_TIP = 0.3F, THUMB_TIP_FIST = 1.0F;
	/** A hand changes its grip over this many ticks. */
	static final float GRIP_TICKS = 4.0F;
	/** Hanging loose, the fingers work this far (of the grip), this fast (radians a tick), each this far behind the one before. */
	static final float WORK = 0.16F, WORK_RATE = 0.07F, WORK_LAG = 0.7F;
	/** The wrist: how much of the arm's lean it takes back out (so a hand hangs down), and the furthest it turns back or forward (radians). */
	static final float WRIST_HANG = 0.4F, WRIST_BACK = 0.7F, WRIST_AHEAD = 1.75F;
	/** The elbow and wrist of an arm with something in its hand, crooked this much. */
	static final float HOLD_ELBOW = 0.35F, HOLD_WRIST = 0.15F;
	/** What's held is drawn this much bigger, to fit the hand. */
	static final float ITEM_SCALE = 1.3F;
	/** A palm flat on the ground: this far under the wrist (pixels). */
	static final float PALM_FLAT = 3.0F;
	/** The foot: how far it hangs in the air, how far the heel comes up behind, and the furthest the ankle turns either way (radians). */
	static final float FOOT_HANG = 0.4F, HEEL_UP = 0.75F, ANKLE_MAX = 0.95F;
	/** Its own small tendrils: how they curl from piece to piece, how far they sway and how fast; streaming back on the run they straighten. */
	static final float LASH_CURL = -0.3F, LASH_SWAY = 0.16F, LASH_RATE = 0.09F, LASH_DRAG = 0.6F, LASH_TICKS = 10.0F;
	// ================================================================================================================

	private static final WebEase GRIP_RIGHT = new WebEase(), GRIP_LEFT = new WebEase(), LASH = new WebEase();

	/** One arm's joints ({@code side}: 1 the left arm, whose x runs out from the body, -1 the right). */
	static final class Arm {
		final float side;
		final ModelPart shoulder, elbow, wrist, thumb, thumbTip;
		final ModelPart[] fingers = new ModelPart[WebHulkMesh.FINGERS], tips = new ModelPart[WebHulkMesh.FINGERS];
		final ModelPart[][] lashes = new ModelPart[WebHulkMesh.LASHES][WebHulkMesh.LASH_PIECES];

		Arm(ModelPart shoulder, float side) {
			this.side = side;
			this.shoulder = shoulder;
			this.elbow = shoulder.getChild("elbow");
			this.wrist = this.elbow.getChild("wrist");
			this.thumb = this.wrist.getChild("thumb");
			this.thumbTip = this.thumb.getChild("thumb_tip");
			for (int i = 0; i < this.fingers.length; i++) {
				this.fingers[i] = this.wrist.getChild("finger" + i);
				this.tips[i] = this.fingers[i].getChild("finger" + i + "_tip");
			}
			for (int i = 0; i < this.lashes.length; i++) {
				String name = "lash" + i;
				ModelPart piece = (shoulder.hasChild(name) ? shoulder : this.elbow).getChild(name);
				this.lashes[i][0] = piece;
				for (int k = 1; k < WebHulkMesh.LASH_PIECES; k++) {
					piece = piece.getChild("s" + k);
					this.lashes[i][k] = piece;
				}
			}
		}
	}

	/** One leg's joints. */
	static final class Leg {
		final ModelPart hip, knee, ankle, toes;

		Leg(ModelPart hip) {
			this.hip = hip;
			this.knee = hip.getChild("knee");
			this.ankle = this.knee.getChild("ankle");
			this.toes = this.ankle.getChild("toes");
		}
	}

	private WebHulkLimbs() {
	}

	/** Sets the hands and feet (and the elbows, where the hands have to be somewhere) of the big body, posed and in its frame. */
	static void pose(AvatarRenderState s, WebHulk.Model m, float k) {
		arm(s, m, m.armRight, GRIP_RIGHT, k);
		arm(s, m, m.armLeft, GRIP_LEFT, k);
		leg(s, m, m.legRight, true);
		leg(s, m, m.legLeft, false);
	}

	// ===== the arms ==================================================================================================

	private static void arm(AvatarRenderState s, WebHulk.Model m, Arm arm, WebEase ease, float k) {
		boolean right = arm.side < 0.0F;
		boolean weapon = weapon(s, right);
		arm.wrist.xRot = 0.0F;
		arm.wrist.yRot = 0.0F;
		arm.wrist.zRot = 0.0F;
		lashes(s, arm);
		// (the arm is the weapon: WebMorphLayer draws it straight down the arm's line, out of the hand, so the fingers sink away)
		for (ModelPart finger : arm.fingers) {
			finger.visible = !weapon;
		}
		arm.thumb.visible = !weapon;
		if (weapon) {
			arm.elbow.xRot = 0.0F;
			return;
		}
		float plant = 0.0F;
		if (holding(s, right)) {
			arm.elbow.xRot = -HOLD_ELBOW;
			arm.wrist.xRot = -HOLD_WRIST;
		} else {
			// crooked further in its crouch
			arm.elbow.xRot -= WebHulk.CROUCH_ELBOWS * k;
			plant = planted(s, arm);
			ground(m, arm, plant);
			float held = grab(s, m, arm, right);
			float pitch = arm.shoulder.xRot + arm.elbow.xRot;
			// hanging, the hand drops toward straight down; planted, the palm turns flat to the ground, claws ahead
			float hang = Mth.clamp(-pitch * WRIST_HANG, -WRIST_BACK, WRIST_BACK) * (1.0F - held);
			arm.wrist.xRot = Mth.clamp(plant > 0.0F ? Mth.lerp(plant, hang, flat(m, arm) - pitch) : hang, -WRIST_AHEAD, WRIST_BACK);
			// the hand squared up again under an arm held out wide
			arm.wrist.zRot = -arm.shoulder.zRot * 0.35F * (1.0F - held);
		}
		float grip = ease.to(s.id, 0.5F + 0.5F * Mth.lerp(plant, grip(s, right), -0.25F), GRIP_TICKS) * 2.0F - 1.0F;
		fingers(s, arm, grip, 1.0F - plant);
	}

	/** Lays the fingers and thumb at a grip (-1 splayed, 0 loose, 1 a fist), {@code working} (0-1) as they do hanging loose. */
	private static void fingers(AvatarRenderState s, Arm arm, float grip, float working) {
		float loose = working * (1.0F - Math.min(1.0F, Math.abs(grip) * 1.4F));
		float fan = Mth.lerp(Mth.clamp(-grip, 0.0F, 1.0F), FAN, FAN_OPEN) * (1.0F - Mth.clamp(grip, 0.0F, 1.0F));
		int n = arm.fingers.length;
		for (int i = 0; i < n; i++) {
			float g = Mth.clamp(grip + WORK * loose * Mth.sin(s.ageInTicks * WORK_RATE - i * WORK_LAG + arm.side), -1.0F, 1.0F);
			arm.fingers[i].xRot = between(g, KNUCKLE_OPEN, KNUCKLE_LOOSE, KNUCKLE_FIST);
			arm.fingers[i].zRot = -arm.side * (i - (n - 1) / 2.0F) * fan;
			arm.tips[i].xRot = between(g, TIP_OPEN, TIP_LOOSE, TIP_FIST);
		}
		float closed = Mth.clamp(grip, 0.0F, 1.0F);
		arm.thumb.xRot = Mth.lerp(closed, THUMB_AHEAD, THUMB_FIST);
		arm.thumb.zRot = arm.side * THUMB_IN * between(grip, -0.6F, 1.0F, -0.5F);
		arm.thumbTip.xRot = Mth.lerp(closed, THUMB_TIP, THUMB_TIP_FIST);
	}

	private static float between(float g, float open, float loose, float fist) {
		return g < 0.0F ? Mth.lerp(-g, loose, open) : Mth.lerp(g, loose, fist);
	}

	/** This hand's grip now: what the move under way asks of it. */
	private static float grip(AvatarRenderState s, boolean right) {
		if (s.getData(WebSymbioteClient.ROAR) != null) {
			return -1.0F;
		}
		WebBrutePose.Pose move = s.getData(WebBrutePose.KEY);
		if (move != null) {
			return brute(move, right);
		}
		WebExecutionPose.Run run = s.getData(WebExecutionPose.KEY);
		if (run != null) {
			// claws hooked over them, clenched as the teeth close
			return Mth.lerp(run.in(), 0.0F, 0.5F + 0.4F * run.key().mouth());
		}
		WebHeldGrabPose.Grab grab = s.getData(WebHeldGrabPose.KEY);
		if (grab != null) {
			boolean both = grab.mode() != WebHeldGrabPose.HAND || both(grab.attack());
			return Mth.lerp(grab.in(), 0.0F, !right || both ? 0.55F : grab.attack() == WebHeldGrab.STAB || grab.attack() == WebHeldGrab.WEAPON ? 0.9F : 0.1F);
		}
		if (s.getData(WebClimbPose.KEY) != null) {
			return 0.6F;
		}
		if (s.getData(WebSymbioteClient.SLAM) != null) {
			return 1.0F;
		}
		if (s.swingAnimation > 0.0F && (s.mainArm == HumanoidArm.RIGHT) == right) {
			// a rake of the claws: splayed going up, hooked as it comes through
			return Mth.lerp(Mth.clamp(s.swingAnimation * 2.0F, 0.0F, 1.0F), -0.7F, 0.45F);
		}
		if (s.getData(WebSymbioteClient.CHARGE) != null) {
			return -0.5F;
		}
		return 0.0F;
	}

	/** The grips of the ground-wrecking moves (WebBrutePose). */
	private static float brute(WebBrutePose.Pose move, boolean right) {
		float t = move.t();
		int kind = move.kind();
		if (WebPose.brute(kind)) {
			return switch (kind) {
				case WebPose.BRUTE_CLAP -> -0.7F;
				case WebPose.BRUTE_POUND, WebPose.BRUTE_RAMPAGE -> 1.0F;
				case WebPose.BRUTE_HOOK, WebPose.BRUTE_HOOK_LUNGE -> move.side() > 0 == right ? 1.0F : 0.7F;
				case WebPose.BRUTE_FLIP -> t < 14.0F ? 0.7F : -0.8F;
				// clenched as it builds, flung open as it bursts
				case WebPose.BRUTE_NOVA -> t < WebBruteArts.NOVA_WINDUP ? 1.0F : -1.0F;
				case WebPose.BRUTE_COIL, WebPose.BRUTE_LAND -> -0.4F;
				case WebPose.BRUTE_AIR, WebPose.BRUTE_WALL_LEAP -> -0.6F;
				case WebPose.BRUTE_STOMP -> 0.5F;
				// the rest are on a wall: hooked into it
				default -> 0.6F;
			};
		}
		if (kind == WebBrute.RIP) {
			return Mth.lerp(Mth.clamp(t / 6.0F, 0.0F, 1.0F), -0.5F, 0.7F);
		}
		if (kind == WebBrute.HOLD) {
			return 0.25F;
		}
		if (kind == WebBrute.THROW) {
			return t < 3.0F ? 0.25F : -0.8F;
		}
		return kind == WebBrute.STAGGER ? -0.7F : 1.0F;
	}

	/** This arm is the weapon now, or becoming it (WebMorphLayer). */
	static boolean weapon(AvatarRenderState s, boolean right) {
		WebMorphLayer.Strike strike = s.getData(WebMorphLayer.KEY);
		WebMorphLayer.Gather gather = s.getData(WebMorphLayer.GATHER);
		int side = strike != null && !strike.tendril() ? strike.side() : gather != null && !gather.tendril() ? gather.side() : 0;
		return right ? side > 0 : side < 0;
	}

	/** Something is in this hand. */
	private static boolean holding(AvatarRenderState s, boolean right) {
		return (right ? s.rightArmPose : s.leftArmPose) != HumanoidModel.ArmPose.EMPTY;
	}

	/** How far this hand is a front foot now (0-1): galloping, down while the arm pulls back; or landed on. */
	private static float planted(AvatarRenderState s, Arm arm) {
		WebBrutePose.Pose move = s.getData(WebBrutePose.KEY);
		if (move != null) {
			return move.kind() == WebPose.BRUTE_LAND ? 1.0F - Mth.clamp((move.t() - 6.0F) / 6.0F, 0.0F, 1.0F) : 0.0F;
		}
		if (s.getData(WebHeldGrabPose.KEY) != null || s.getData(WebExecutionPose.KEY) != null) {
			return 0.0F;
		}
		WebSymbioteClient.Tendrils tendrils = s.getData(WebSymbioteClient.TENDRILS);
		if (tendrils == null || !tendrils.armor() || s.isPassenger || s.isFallFlying || s.isCrouching || s.swimAmount > 0.0F
			|| s.getData(WebClimbPose.KEY) != null) {
			return 0.0F;
		}
		// running, its hands come down to the ground in turn, each while its arm pulls back (WebBrutePose.gait)
		WebBrutePose.Stride stride = WebBrutePose.stride(s);
		if (stride != null) {
			return !stride.run() || stride.air() ? 0.0F
				: WebEase.smooth((stride.speed() - 0.3F) / 0.5F) * WebEase.smooth(0.5F - arm.side * Mth.sin(stride.phase()) * 0.9F);
		}
		// (as WebFeral.pose gallops: both arms sin(gallop), pulling back while cos(gallop) > 0)
		float run = tendrils.run() * Mth.clamp(0.4F + s.walkAnimationSpeed, 0.0F, 1.0F) * (1.0F - WebFeral.uprightness(s));
		if (run <= 0.3F) {
			return 0.0F;
		}
		return WebEase.smooth((run - 0.3F) / 0.5F) * WebEase.smooth(0.55F + Mth.cos(s.walkAnimationPos * 0.45F) * 0.9F);
	}

	/**
	 * Keeps the hand out of the ground, and puts it on it ({@code plant}, 0-1): the elbow folds until the palm (flat) or the
	 * claws (hanging) just reach down to it. The ground is {@link WebSuitGrowth#FEET} down in the model.
	 */
	private static void ground(WebHulk.Model m, Arm arm, float plant) {
		float pitch = arm.shoulder.xRot, across = Mth.cos(arm.shoulder.zRot);
		float down = WebSuitGrowth.FEET - m.root().y - arm.shoulder.y;
		float upper = WebHulkMesh.ELBOW_Y * Mth.cos(pitch) * across;
		// from the wrist down: the palm flat, or the hand hanging
		float hand = Mth.lerp(plant, WebHulkMesh.ARM - WebHulkMesh.ELBOW_Y - WebHulkMesh.WRIST_Y, PALM_FLAT);
		float room = (down - hand - upper) / (WebHulkMesh.WRIST_Y * Math.max(across, 0.2F));
		float reach = Mth.cos(pitch + arm.elbow.xRot);
		if (down <= 0.0F || reach <= room && plant <= 0.0F) {
			return;
		}
		// the forearm's lean (forward, the way an elbow bends) that comes down just that far
		float fold = pitch + (float)Math.acos(Mth.clamp(room, -0.6F, 1.0F));
		float bend = Mth.clamp(fold, 0.05F, 2.3F);
		arm.elbow.xRot = reach > room ? -bend : Mth.lerp(plant, arm.elbow.xRot, -bend);
	}

	/** How a hand on the ground lies (its lean in the world, 0 straight down): flat, or tipped up on its claws where the arm can't reach. */
	private static float flat(WebHulk.Model m, Arm arm) {
		float pitch = arm.shoulder.xRot;
		float left = WebSuitGrowth.FEET - m.root().y - arm.shoulder.y - WebHulkMesh.ELBOW_Y * Mth.cos(pitch) * Mth.cos(arm.shoulder.zRot)
			- WebHulkMesh.WRIST_Y * Mth.cos(pitch + arm.elbow.xRot);
		return -(float)Math.acos(Mth.clamp(left / (WebHulkMesh.ARM - WebHulkMesh.ELBOW_Y - WebHulkMesh.WRIST_Y), 0.0F, 1.0F));
	}

	/** These attacks on what it holds take both hands (WebHeldGrabPose). */
	private static boolean both(int attack) {
		return attack == WebHeldGrab.SLAM || attack == WebHeldGrab.CRUSH || attack == WebHeldGrab.SWING || attack == WebHeldGrab.POUND;
	}

	/** Holding something: the hand goes to it. How far it's there (0-1). */
	private static float grab(AvatarRenderState s, WebHulk.Model m, Arm arm, boolean right) {
		WebHeldGrabPose.Grab grab = s.getData(WebHeldGrabPose.KEY);
		if (grab == null || grab.target() == null || grab.mode() != WebHeldGrabPose.HAND || s.getData(WebExecutionPose.KEY) != null) {
			return 0.0F;
		}
		float w = grab.in() * (!right ? 1.0F : both(grab.attack()) ? WebHeldGrabPose.grown(grab) : 0.0F);
		if (w > 0.01F) {
			Vec3 at = grab.target();
			aim(arm, new Vector3f((float)at.x, (float)at.y - m.root().y, (float)at.z), w);
		}
		return w;
	}

	/**
	 * Turns the shoulder and folds the elbow so the palm comes to {@code at} (the model's space, pixels), {@code w} of the way
	 * from where it was (out of reach, the arm points straight at it). The arm keeps its own roll.
	 */
	static void aim(Arm arm, Vector3f at, float w) {
		ModelPart shoulder = arm.shoulder;
		Vector3f to = at.sub(shoulder.x, shoulder.y, shoulder.z, new Vector3f());
		float px = arm.side * WebHulkMesh.WRIST_X, py = WebHulkMesh.WRIST_Y + WebHulkMesh.PALM_Y, pz = WebHulkMesh.WRIST_Z + WebHulkMesh.PALM_Z;
		float ex = arm.side * WebHulkMesh.ELBOW_X, ey = WebHulkMesh.ELBOW_Y, ez = WebHulkMesh.ELBOW_Z;
		float upper = Mth.sqrt(ey * ey + ez * ez), fore = Mth.sqrt(py * py + pz * pz);
		// (the sideways steps of the elbow and wrist don't turn with the elbow)
		float side = ex + px;
		float far = Mth.sqrt(Math.max(1.0F, to.lengthSquared() - side * side));
		far = Mth.clamp(far, Math.abs(upper - fore) + 1.0F, upper + fore - 0.05F);
		float open = (float)Math.acos(Mth.clamp((upper * upper + fore * fore - far * far) / (2.0F * upper * fore), -1.0F, 1.0F));
		// how far the elbow and palm already lean from each other, straight
		float lean = (float)(Math.atan2(ez, ey) - Math.atan2(pz, py));
		float bend = Mth.clamp(Mth.PI - open - lean, 0.0F, 2.6F);
		// where the palm is then, in the shoulder's own space
		float cos = Mth.cos(bend), sin = Mth.sin(bend);
		Vector3f palm = new Vector3f(side, ey + py * cos + pz * sin, ez - py * sin + pz * cos);
		Quaternionf was = new Quaternionf().rotationZYX(shoulder.zRot, shoulder.yRot, shoulder.xRot);
		Vector3f now = was.transform(new Vector3f(palm));
		if (now.lengthSquared() < 1.0E-4F || to.lengthSquared() < 1.0E-4F) {
			return;
		}
		Quaternionf turned = new Quaternionf().rotationTo(now.normalize(), to.normalize()).mul(was);
		Vector3f angles = was.slerp(turned, w).getEulerAnglesZYX(new Vector3f());
		shoulder.xRot = angles.x;
		shoulder.yRot = angles.y;
		shoulder.zRot = angles.z;
		arm.elbow.xRot = Mth.lerp(w, arm.elbow.xRot, -bend);
	}

	/**
	 * The game draws what a hand holds at the end of a player's arm: this carries it on down the big body's longer one, round
	 * the elbow and wrist, into its palm (the pose stack is on the shoulder, in its turn: PlayerModel.translateToHand).
	 */
	public static void toHand(AvatarRenderState s, HumanoidArm hand, PoseStack poseStack) {
		if (!WebSuitGrowth.bigBody(s) || WebSuitGrowth.slender(s)) {
			return;
		}
		float k = WebSuitGrowth.hulkness(s);
		if (k <= 0.0F) {
			return;
		}
		float side = hand == HumanoidArm.RIGHT ? -1.0F : 1.0F;
		poseStack.translate(side * WebHulkMesh.ELBOW_X * k / 16.0F, WebHulkMesh.ELBOW_Y * k / 16.0F, WebHulkMesh.ELBOW_Z * k / 16.0F);
		poseStack.rotate(Axis.XP.rotation(-HOLD_ELBOW * k));
		poseStack.translate(side * WebHulkMesh.WRIST_X * k / 16.0F, WebHulkMesh.WRIST_Y * k / 16.0F, WebHulkMesh.WRIST_Z * k / 16.0F);
		poseStack.rotate(Axis.XP.rotation(-HOLD_WRIST * k));
		float scale = Mth.lerp(k, 1.0F, ITEM_SCALE);
		// (the game's own hand is a pixel out and ten down from there)
		poseStack.translate(-side * k / 16.0F, WebHulkMesh.PALM_Y * k / 16.0F, WebHulkMesh.PALM_Z * k / 16.0F);
		poseStack.scale(scale, scale, scale);
		poseStack.translate(0.0F, -PLAYER_HAND * k / 16.0F, 0.0F);
	}

	/** How far down a player's arm the game draws what it holds (pixels). */
	private static final float PLAYER_HAND = 10.0F;

	/** An arm's own small tendrils, curling and swaying, out as far as the big ones are. */
	private static void lashes(AvatarRenderState s, Arm arm) {
		WebSymbioteClient.Tendrils tendrils = s.getData(WebSymbioteClient.TENDRILS);
		boolean built = WebSuitGrowth.hulkBuilt(s) > 0.85F && WebSuitGrowth.peeledHulk(s) > 0.95F;
		float out = WebEase.smooth(LASH.to(s.id, built && tendrils != null ? tendrils.growth() : 0.0F, LASH_TICKS));
		float drag = Mth.clamp(s.walkAnimationSpeed / 0.6F, 0.0F, 1.0F);
		for (int i = 0; i < arm.lashes.length; i++) {
			ModelPart root = arm.lashes[i][0];
			root.visible = out > 0.02F;
			if (!root.visible) {
				continue;
			}
			float phase = i * 1.9F + arm.side;
			float sway = LASH_SWAY * Mth.sin(s.ageInTicks * LASH_RATE + phase);
			root.xScale = Mth.lerp(out, 0.4F, 1.0F);
			root.yScale = root.xScale;
			root.zScale = out;
			root.xRot = WebHulkMesh.LASH_UP[i] * (1.0F - 0.4F * drag) + sway;
			root.yRot = arm.side * WebHulkMesh.LASH_OUT[i] * (1.0F - 0.3F * drag) + sway * 0.5F;
			for (int k = 1; k < arm.lashes[i].length; k++) {
				float wave = LASH_SWAY * Mth.sin(s.ageInTicks * (LASH_RATE + 0.1F * drag) * 1.6F + phase - k * 0.8F);
				arm.lashes[i][k].xRot = LASH_CURL * (1.0F - LASH_DRAG * drag) + wave;
				arm.lashes[i][k].yRot = wave * 0.6F;
			}
		}
	}

	// ===== the legs ==================================================================================================

	private static void leg(AvatarRenderState s, WebHulk.Model m, Leg leg, boolean right) {
		// how the shin leans now (back: +), all the way up from the hip
		float pitch = leg.hip.xRot + leg.knee.xRot;
		boolean hanging = s.isPassenger || s.isFallFlying || s.swimAmount > 0.0F || airborne(s);
		if (hanging) {
			leg.ankle.xRot = FOOT_HANG;
			leg.ankle.zRot = 0.0F;
			leg.toes.xRot = FOOT_HANG * 0.5F;
			return;
		}
		if (s.getData(WebClimbPose.KEY) != null) {
			// toes dug into the wall
			leg.ankle.xRot = Mth.clamp(-pitch * 0.5F, -ANKLE_MAX, ANKLE_MAX);
			leg.ankle.zRot = 0.0F;
			leg.toes.xRot = 0.5F;
			return;
		}
		WebBrutePose.Stride stride = WebBrutePose.stride(s);
		float speed = stride != null ? stride.speed() : Mth.clamp(s.walkAnimationSpeed, 0.0F, 1.0F);
		// the heel comes up as the leg goes back behind, the toes left on the ground; swinging through, the foot hangs
		float behind = Mth.clamp(leg.hip.xRot, 0.0F, 1.0F) * HEEL_UP * speed;
		float through = Mth.clamp((leg.knee.xRot - 0.6F) / 0.6F, 0.0F, 1.0F) * speed;
		leg.ankle.xRot = Mth.clamp(-pitch + behind, -ANKLE_MAX, ANKLE_MAX) + 0.25F * through;
		leg.ankle.zRot = -leg.hip.zRot * 0.8F;
		leg.toes.xRot = -behind * 0.9F + 0.2F * through;
	}

	/** Off the ground in a move of its own (a leap, a slam from the air): the feet hang. */
	private static boolean airborne(AvatarRenderState s) {
		if (s.getData(WebSymbioteClient.SLAM) != null) {
			return true;
		}
		WebBrutePose.Pose move = s.getData(WebBrutePose.KEY);
		WebBrutePose.Stride stride = WebBrutePose.stride(s);
		return stride != null && stride.air() || move != null && (move.kind() == WebPose.BRUTE_AIR || move.kind() == WebPose.BRUTE_WALL_LEAP);
	}
}
