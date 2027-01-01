package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import com.jaymospowers.power.web.WebPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

/**
 * The big body, a towering brute of symbiote goo congealed over the wearer like muscle ({@link WebHulkMesh},
 * {@code tools/gen_web_hulk.py}; the look Andy picked, "The Wound" reworked: "use the existing big suit head on the wound,
 * and instead of the bone white spines incorporate the tendrils and no open chest"): about five blocks of black muscle,
 * a closed chest of broad pecs, boulder shoulders, forearms heavier than the thighs, hands and feet that bend
 * ({@link WebHulkLimbs}), small tendrils of its own off the arms, lit veins that beat with its heart ({@link #GLOW}),
 * and the head up over the shoulders with big angular eyes, a heavy muzzle and a hinged jaw lined with fangs. It's put on the
 * way the film's symbiote takes its host ({@link Model#build}): the goo bursts over the chest and arms, streams over the
 * shoulders and down the legs and swallows the head last, hugging the body, then every mass swells out into the brute
 * while the wearer grows inside it. The jaw hangs open
 * and breathes, now and then drawing back in a snarl; a long red tongue stays in the mouth and flicks out quickly every
 * {@code TONGUE_EVERY} ticks, and once just after a meal ({@link WebBigHead}'s tongue; the maw's own tongue lashes out for
 * the last bite, WebMouthLayer). The forearms and shins hang off elbows and knees of their own ({@link Model#limbs}):
 * they bend with the stride, the forearms trailing the swing, the knees folding as each leg comes through, and sway a
 * little standing. Everything keeps the player model's pivots, so every pose drives it; on top of them the
 * arms sit wider, the legs further apart and the head higher and further forward ({@link #shift}), over every model
 * drawn for that body (the wearer's own, the suits, armour), so they all line up.
 */
public final class WebHulk {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/web_symbiote_hulk.png");
	/** Its lit veins (Andy: "Build it with veins"), drawn over it at full brightness: violet on the black strain, pale gold on the white. */
	static final Identifier GLOW = JaymosPowers.id("textures/entity/web_symbiote_hulk_glow.png");
	/**
	 * They beat like a heart: two thumps every {@code BEAT_TICKS}, sinking to {@code BEAT_LOW} of their light between, faster
	 * ({@code BEAT_FAST} times) while it roars or eats. They light up over the last of the growth, once the body is full.
	 */
	static final float BEAT_TICKS = 34.0F, BEAT_LOW = 0.45F, BEAT_FAST = 2.0F, GLOW_FROM = 0.8F;
	/**
	 * How far the arms sit out, the legs apart, and the head sinks (negative: rises) and juts forward on the big body
	 * (pixels). The head's offset is in the torso's own frame (it rides the hunch, the breathing and the lean, Andy: "the
	 * head clips and animates separately it looks like"), forward of the traps, between the shoulders. The frame itself
	 * (the hips {@code WebHulkMesh.LEG_LIFT} up, the neck {@code WebHulkMesh.BODY_LIFT} up along the torso, Andy: "he
	 * looks short and stocky like a gremlin rather than a behemoth") is the mesh's.
	 */
	static final float ARM_OUT = WebHulkMesh.ARM_OUT, LEG_OUT = WebHulkMesh.LEG_OUT, HEAD_DOWN = -3.4F, HEAD_FORWARD = 6.6F;
	/**
	 * The head on its neck: turned at most {@code HEAD_YAW_MAX} either way and rolled {@code HEAD_ROLL_MAX} (radians);
	 * tipped back from the torso at most {@code HEAD_BACK_MAX} (further, the back of the skull sinks into the traps; in
	 * the gallop it looks down along the charge) and forward {@code HEAD_FORWARD_MAX}; it takes {@code HEAD_FOLLOW} of the
	 * torso's own pitch (its breathing and lean).
	 */
	static final float HEAD_YAW_MAX = 0.45F, HEAD_ROLL_MAX = 0.12F, HEAD_BACK_MAX = 0.4F, HEAD_FORWARD_MAX = 0.5F, HEAD_FOLLOW = 0.3F;
	/**
	 * The suit and the goo under the big body (as it's built or peeled) stretch to its frame: the torso by
	 * {@code TORSO / 12}, the legs by {@code LEG / 12} (the player model's are 12 long).
	 */
	static final float TORSO_STRETCH = WebHulkMesh.TORSO / 12.0F, LEG_STRETCH = WebHulkMesh.LEG / 12.0F;
	/**
	 * Its tendrils (Andy, after the red body's: "black should get a similar treatment"): the slender body's crown off the
	 * back and shoulders ({@link WebSlender#TENDRIL_REST}, its strands too), grown to this frame: the roots
	 * {@code TENDRIL_WIDE} times as far out and {@code TENDRIL_DEEP} pixels further back, each tendril {@code TENDRIL_THICK}
	 * times as thick and {@code TENDRIL_LONG} times as long.
	 */
	static final float TENDRIL_WIDE = 2.0F, TENDRIL_DEEP = 6.4F, TENDRIL_THICK = 1.57F, TENDRIL_LONG = 1.4F;
	static final float[][] TENDRIL_REST = WebSlender.grown(WebSlender.TENDRIL_REST, TENDRIL_WIDE, TENDRIL_DEEP, TENDRIL_THICK, TENDRIL_LONG);
	static final float[][] STRANDS = WebSlender.grown(WebSlender.STRANDS, TENDRIL_WIDE, TENDRIL_DEEP, TENDRIL_THICK, TENDRIL_LONG);
	/**
	 * Its stance (Andy's still of it in the second film: crouched wide and low, the arms hanging, the claws near the ground):
	 * bent {@code CROUCH} from the hips standing ({@code CROUCH_WORKING} with its tendrils at work, {@code CROUCH_MOVING} of
	 * that on the move), the head craned back up {@code CROUCH_HEAD_UP} of it, the arms let hang {@code CROUCH_ARMS} forward,
	 * the thighs raised {@code CROUCH_THIGHS} and spread {@code CROUCH_APART} (radians), sunk {@code CROUCH_DROP} pixels on its
	 * knees, the elbows crooked {@code CROUCH_ELBOWS} more (WebSlender#hunch).
	 */
	static final float CROUCH = 0.35F, CROUCH_WORKING = 0.5F, CROUCH_MOVING = 0.6F, CROUCH_HEAD_UP = 0.9F, CROUCH_ARMS = 0.1F, CROUCH_THIGHS = 0.5F,
		CROUCH_APART = 0.18F, CROUCH_DROP = 1.5F, CROUCH_ELBOWS = 0.3F;
	static final WebSlender.Stance STANCE = new WebSlender.Stance(CROUCH, CROUCH_WORKING, CROUCH_MOVING, CROUCH_HEAD_UP, CROUCH_ARMS, CROUCH_THIGHS,
		CROUCH_DROP, CROUCH_ELBOWS, CROUCH_APART);
	/** The jaw: how far it hangs open at rest (radians), how much it breathes, and a snarl's gape. */
	static final float JAW_REST = 0.22F, JAW_BREATH = 0.08F, JAW_SNARL = 0.5F;
	/** How it moves: drooping this much more each piece, rippling this hard, swaying, and its tip fluttering in a flick. */
	static final float TONGUE_DROOP = 0.1F, TONGUE_RIPPLE = 0.28F, TONGUE_SWAY = 0.22F, TONGUE_FLUTTER = 0.35F;
	/**
	 * It stays in the mouth: a quick flick out and back once every {@code TONGUE_EVERY} ticks (each player on their own
	 * beat), and once just after a meal, each taking {@code FLICK_TICKS}; out by {@code FLICK_OUT} of the flick, back in from
	 * {@code FLICK_BACK}. The jaw opens {@code JAW_FLICK} wider for it.
	 */
	static final float TONGUE_EVERY = 140.0F, FLICK_TICKS = 12.0F, FLICK_OUT = 0.3F, FLICK_BACK = 0.6F, JAW_FLICK = 0.18F;
	/**
	 * Its teeth stay in the gums (Andy: "the teeth should bare idly like the tongue does, and they should only show then,
	 * or when he opens his mouth either to eat or flick the tongue"): they slide out once every {@code TEETH_EVERY} ticks
	 * (each player on their own beat, not the tongue's) for {@code TEETH_BARE_TICKS}, and whenever the mouth opens (a
	 * flick of the tongue, a snarl, the maw out to eat, stare, roar or counter), every time easing out and back in over
	 * {@code TEETH_EASE} ticks ({@link #teeth}). The lower fangs root {@code JAW_FANG_ROOT} pixels down in the jaw.
	 */
	static final float TEETH_EVERY = 95.0F, TEETH_BARE_TICKS = 30.0F, TEETH_EASE = 6.0F, JAW_FANG_ROOT = 0.5F;
	/**
	 * After a meal (a corpse eaten, in the big body or the plain suit) it licks its chops: {@code MEAL_FLICKS} flicks,
	 * one every {@code MEAL_FLICK_GAP} ticks, starting {@code MEAL_FLICK_DELAY} ticks after the maw lets go (so the maw
	 * has sunk back first and the flicks are seen).
	 */
	static final int MEAL_FLICKS = 3;
	static final float MEAL_FLICK_DELAY = 10.0F, MEAL_FLICK_GAP = 16.0F;
	/** The plain suit's tongue (only after a meal): smaller, from the mouth at the front of the head. */
	static final int SUIT_TONGUE_PIECES = 9;
	static final float SUIT_TONGUE_PIECE = 1.3F, SUIT_TONGUE_WIDTH = 1.2F, SUIT_TONGUE_THICK = 0.4F;
	/**
	 * Put on by hand (Living Armor from the menu; {@link com.jaymospowers.power.web.WebSymbiote#DONNED}), the big body
	 * lashes its tongue once {@code DON_LASH_AT} ticks after, as the head finishes forming, the lash taking
	 * {@code DON_LASH_TICKS}. The plain suit has no tongue (Andy: "I'd also like the tounge to be kept to the large
	 * suit"); only Consume's maw shows one on it, while it eats.
	 */
	static final float DON_LASH_AT = 20.0F, DON_LASH_TICKS = 22.0F;
	/**
	 * The elbows: bent {@code ELBOW_REST} hanging, up to {@code ELBOW_SWING} more as the arm comes forward in a full stride
	 * (the forearm trailing the swing by {@code ELBOW_LAG} of the cycle), breathing {@code ELBOW_IDLE} standing; an arm
	 * holding something or striking keeps {@code ELBOW_HOLDING} of it (so the hand stays where the item is drawn).
	 * The big body's long arms take {@code LONG_ARMS} of the swing's share, so its hands don't come up in front of its face.
	 */
	static final float ELBOW_REST = 0.25F, ELBOW_SWING = 0.75F, ELBOW_LAG = 0.6F, ELBOW_IDLE = 0.08F, ELBOW_HOLDING = 0.25F, LONG_ARMS = 0.45F;
	/**
	 * The knees: bent {@code KNEE_WALK} walking, folding up to {@code KNEE_SWING} as each leg swings through (peaking
	 * {@code KNEE_LEAD} of the cycle early, just after the foot leaves the ground). A thigh raised forward (a crouch, the
	 * leap's coil, knees drawn up) folds the shin back {@code KNEE_CROUCH} times as far (2 keeps the foot under the hip),
	 * sitting {@code KNEE_SIT} (shins hanging straight down); never past {@code KNEE_MAX}.
	 */
	static final float KNEE_WALK = 0.15F, KNEE_SWING = 1.1F, KNEE_LEAD = 0.4F, KNEE_CROUCH = 2.0F, KNEE_SIT = 1.0F, KNEE_MAX = 2.3F;
	/** Standing, the arms rock {@code IDLE_SWAY} (radians) at {@code IDLE_RATE} (radians a tick). */
	static final float IDLE_SWAY = 0.05F, IDLE_RATE = 0.06F;
	/**
	 * Building it (share of the change, see WebSuitGrowth.BULK_TICKS): the goo flows over the body from {@code FLOW_FROM}
	 * to {@code FLOW_TO}, muscle by muscle in {@code WebHulkMesh.ORDER} (the chest and arms first, the head last; Andy's
	 * clip of the film), each taking {@code FLOW_EACH} to run from where it grows (down a limb from its top, out from the
	 * spine) to its end. It hugs the body as it flows, {@code THIN} of its full thickness ({@code HEAD_THIN} on the head,
	 * so it covers the wearer's own), then from {@code SWELL_FROM} every mass swells out to its full size (each starting
	 * up to {@code SWELL_STAGGER} later than the one before it in the order; every one of them full exactly as the change
	 * ends, Andy: "the bulk grows too quickly, it should be more gradual and complete when the form is full"), gradually,
	 * overshooting by {@code SWELL_OVER} and settling, heaving {@code HEAVE} as it does at {@code HEAVE_RATE} (radians a
	 * tick), while the body inside it grows to the big body's frame (WebSuitGrowth.hulkness). The head's masses swell
	 * without overshoot and all in step, or its rows of fangs drift apart and show doubled for a moment.
	 */
	static final float FLOW_FROM = 0.06F, FLOW_TO = 0.62F, FLOW_EACH = 0.18F;
	static final float THIN = 0.45F, HEAD_THIN = 0.68F, SWELL_FROM = 0.4F, SWELL_STAGGER = 0.22F, SWELL_OVER = 0.05F, HEAVE = 0.05F, HEAVE_RATE = 0.9F;
	/**
	 * Until it has grown to its frame, the big body is drawn squashed to the wearer's: the torso and legs to the player
	 * model's 12 pixels, the arms to {@code ARM_HUG} of their length (so the fists hang where the wearer's hands are).
	 */
	static final float ARM_HUG = 0.36F;
	/**
	 * Fighting a takeover's hold, the goo draws back off you in the reverse of its order (the head first, then the legs,
	 * the shoulders...): at a full struggle bar it covers only what it had flowed over {@code PEEL_KEEP} of the way through.
	 */
	static final float PEEL_KEEP = 0.35F;

	/** The big body's model: the player model's parts, each muscle a child part (grown on one at a time). */
	static final class Model extends PlayerModel {
		final ModelPart[] muscles;
		final int[] order;
		/** Which muscles are the head's (they hug it closer: {@code HEAD_THIN}), and the first of them (they all heave on its beat). */
		final boolean[] onHead;
		final int firstOnHead;
		/** Which muscles are the upper fangs (slid out of the gums as the teeth bare, see {@code TEETH_EVERY}). */
		final boolean[] fang;
		final ModelPart jaw;
		/** The lower fangs, in the jaw (slid up out of the chin as the teeth bare). */
		final ModelPart[] jawFangs;
		final ModelPart elbowRight, elbowLeft, kneeRight, kneeLeft;
		/** The arms' and legs' joints all the way down (WebHulkLimbs). */
		final WebHulkLimbs.Arm armRight, armLeft;
		final WebHulkLimbs.Leg legRight, legLeft;

		Model() {
			super(WebHulkMesh.create().bakeRoot(), false);
			ModelPart root = this.root();
			this.muscles = new ModelPart[WebHulkMesh.PARTS.length];
			this.order = WebHulkMesh.ORDER;
			this.onHead = new boolean[this.muscles.length];
			this.fang = new boolean[this.muscles.length];
			int firstHead = 0;
			for (int i = 0; i < this.muscles.length; i++) {
				// down its path of parts (the forearms' and shins' muscles hang off the elbows and knees)
				ModelPart part = root;
				for (String name : WebHulkMesh.PARTS[i]) {
					part = part.getChild(name);
				}
				this.muscles[i] = part;
				this.onHead[i] = "head".equals(WebHulkMesh.PARTS[i][0]);
				this.fang[i] = WebHulkMesh.PARTS[i][WebHulkMesh.PARTS[i].length - 1].startsWith("fangs");
				if (this.onHead[i] && firstHead == 0) {
					firstHead = i;
				}
			}
			this.firstOnHead = firstHead;
			this.jaw = this.head.getChild("jaw");
			this.jawFangs = new ModelPart[] {this.jaw.getChild("jaw_fangs"), this.jaw.getChild("jaw_fangs_r"), this.jaw.getChild("jaw_fangs_l")};
			this.elbowRight = this.rightArm.getChild("elbow");
			this.elbowLeft = this.leftArm.getChild("elbow");
			this.kneeRight = this.rightLeg.getChild("knee");
			this.kneeLeft = this.leftLeg.getChild("knee");
			this.armRight = new WebHulkLimbs.Arm(this.rightArm, -1.0F);
			this.armLeft = new WebHulkLimbs.Arm(this.leftArm, 1.0F);
			this.legRight = new WebHulkLimbs.Leg(this.rightLeg);
			this.legLeft = new WebHulkLimbs.Leg(this.leftLeg);
		}

		/**
		 * Lays the goo on: {@code g}, how far it's been built (0 nothing, 1 all of it; taking it off runs it backward, the
		 * masses sinking back first, then the goo drawing off the head, the legs, the shoulders, the arms and the chest);
		 * {@code hold}, how much of it still holds you as you fight a takeover's hold (WebSuitGrowth.peeledHulk, 1 all of
		 * it); {@code k}, how far the body is spread to the big body's frame (WebSuitGrowth.hulkness); {@code bare}, how
		 * far the teeth are out of the gums ({@link #teeth}). Each muscle flows on in its turn, hugging the body, then
		 * swells out (see {@code FLOW_FROM}).
		 */
		void build(float g, float hold, float k, float age, float bare) {
			float flowed = flowed(g, hold);
			for (int i = 0; i < this.muscles.length; i++) {
				float flow = flow(this.order[i], flowed);
				// (in step and never past full: the head's masses heave together, the fang rows with them)
				float thick = thick(this.order[i], this.onHead[i], this.onHead[i] ? this.firstOnHead : i, g, age, flow);
				ModelPart part = this.muscles[i];
				part.xScale = thick;
				part.yScale = this.fang[i] ? flow * bare : flow;
				part.zScale = thick;
				// (the head's masses stay hidden: WebBigHead draws the head)
				part.visible = flow > 0.02F && !this.onHead[i] && (!this.fang[i] || bare > 0.02F);
			}
			// the lower fangs slide up out of the chin (shrunk toward their root in it)
			for (ModelPart fang : this.jawFangs) {
				fang.y = JAW_FANG_ROOT * (1.0F - bare);
				fang.yScale = bare;
				fang.visible = bare > 0.02F;
			}
			// squashed to the wearer's frame until it has grown to its own
			this.body.yScale = Mth.lerp(k, 12.0F / WebHulkMesh.TORSO, 1.0F);
			this.rightLeg.yScale = Mth.lerp(k, 12.0F / WebHulkMesh.LEG, 1.0F);
			this.leftLeg.yScale = this.rightLeg.yScale;
			this.rightArm.yScale = Mth.lerp(k, ARM_HUG, 1.0F);
			this.leftArm.yScale = this.rightArm.yScale;
		}

		/** The jaw hangs open, breathing, and draws back in a snarl now and then (and opens for the tongue's flicks). */
		void breathe(AvatarRenderState state) {
			this.jaw.xRot = jaw(state);
		}

		/**
		 * The elbows and knees, set outright from the render state after the limbs are posed (so twice changes nothing):
		 * walking, each forearm trails its arm's swing, bending most just after the arm comes forward, and each knee
		 * folds as its leg swings through and straightens to land; galloping, they work with the arms and legs together;
		 * standing, the elbows hang a little bent and breathe while the arms rock. A raised thigh folds its shin back.
		 */
		void limbs(AvatarRenderState s) {
			WebHulk.limbs(s, this, this.elbowRight, this.elbowLeft, this.kneeRight, this.kneeLeft);
		}

		/** The same once every other pose is done (WebSuitGrowth.settle): the arms keep the rock they have. */
		void limbsAgain(AvatarRenderState s) {
			WebHulk.limbs(s, this, this.elbowRight, this.elbowLeft, this.kneeRight, this.kneeLeft, false);
		}
	}

	/**
	 * The elbows and knees of a body whose forearms and shins hang off their own parts ({@link Model#limbs}; the slender
	 * body's too, {@link WebSlender}): set outright from the render state after {@code m}'s limbs are posed.
	 */
	static void limbs(AvatarRenderState s, HumanoidModel<?> m, ModelPart elbowRight, ModelPart elbowLeft, ModelPart kneeRight, ModelPart kneeLeft) {
		limbs(s, m, elbowRight, elbowLeft, kneeRight, kneeLeft, true);
	}

	/** {@code rock}: the arms rock standing (added to how they're posed, so only once a pose). */
	private static void limbs(AvatarRenderState s, HumanoidModel<?> m, ModelPart elbowRight, ModelPart elbowLeft, ModelPart kneeRight, ModelPart kneeLeft,
		boolean rock) {
		float pos = s.walkAnimationPos;
		float speed = Mth.clamp(s.walkAnimationSpeed, 0.0F, 1.0F);
		float age = s.ageInTicks;
		float idle = 1.0F - speed;
		// the beast's own walk (WebFeral) swings each arm with the leg on its side, the game's with the other one; worn
		// alone (its tendrils drawn in) it walks upright, the game's way, with a stride of its own (WebFeral.brute)
		// (eased between the two as the tendrils draw in or come out, WebFeral.uprightness)
		float up = WebFeral.uprightness(s);
		boolean still = s.isCrouching || s.isPassenger || s.isFallFlying || s.swimAmount > 0.0F;
		float beast = still ? 0.0F : 1.0F - up;
		float legSwing = Mth.lerp(up, 1.4F, WebFeral.stride(s));
		WebSymbioteClient.Tendrils tendrils = s.getData(WebSymbioteClient.TENDRILS);
		float run = beast > 0.0F && tendrils != null && tendrils.armor() ? beast * tendrils.run() * Mth.clamp(0.4F + speed, 0.0F, 1.0F) : 0.0F;
		float walk = pos * 0.6662F, gallop = pos * 0.45F;
		WebBrutePose.Pose art = s.getData(WebBrutePose.KEY);
		// (a player's big body has a stride of its own: WebBrutePose)
		WebBrutePose.Stride own = WebBrutePose.stride(s);
		if (own != null) {
			walk = own.phase();
			speed = own.air() ? 0.0F : own.speed();
			idle = 1.0F - speed;
			beast = 0.0F;
			run = 0.0F;
			legSwing = own.swing();
		}
		boolean bruteArt = art != null && WebPose.brute(art.kind());
		for (int side = 0; side < 2; side++) {
			boolean right = side == 0;
			ModelPart arm = right ? m.rightArm : m.leftArm;
			// where the arm is in its swing (cos 1 at the back of it): the forearm bends most a little after the front
			float armPhase = walk + (right ? 0.0F : Mth.PI);
			float stride = Mth.lerp(beast, 0.5F - 0.5F * Mth.cos(armPhase + Mth.PI - ELBOW_LAG), 0.5F - 0.5F * Mth.cos(armPhase - ELBOW_LAG));
			float galloping = 0.5F - 0.5F * Mth.cos(gallop - Mth.HALF_PI - ELBOW_LAG);
			float bend = ELBOW_REST + ELBOW_SWING * (m instanceof Model ? LONG_ARMS : 1.0F) * speed * Mth.lerp(run, stride, galloping)
				+ ELBOW_IDLE * idle * (0.5F + 0.5F * Mth.sin(age * IDLE_RATE * 1.3F + side * 1.7F));
			if (bruteArt) {
				bend = switch (art.kind()) {
					case WebPose.BRUTE_CLAP -> Mth.lerp(Mth.clamp((art.t() - 20) / 8, 0, 1), 0.72F, 0.14F);
					case WebPose.BRUTE_HOOK, WebPose.BRUTE_HOOK_LUNGE -> ((art.side() > 0) == right)
						? 0.85F - 0.56F * Mth.clamp(art.t() / 5, 0, 1) : 0.7F;
					case WebPose.BRUTE_COIL, WebPose.BRUTE_LAND -> 0.62F;
					default -> 0.28F;
				};
			} else if (busy(s, right)) {
				bend *= ELBOW_HOLDING;
			} else if (rock) {
				arm.xRot += IDLE_SWAY * idle * Mth.sin(age * IDLE_RATE + side * 2.1F);
			}
			// forward (and up): the forearm's bottom swings ahead
			(right ? elbowRight : elbowLeft).xRot = -bend;

			ModelPart leg = right ? m.rightLeg : m.leftLeg;
			// the game's walk: each leg cos(phase), back at 1, swinging forward while sin(phase) > 0
			float legPhase = walk + (right ? 0.0F : Mth.PI);
			float through = (float)Math.pow(Math.max(0.0F, Mth.sin(legPhase + KNEE_LEAD)), 1.5);
			// the gallop drives both legs together, -sin(gallop): forward while cos(gallop) > 0
			float gallopThrough = (float)Math.pow(Math.max(0.0F, Mth.cos(gallop + KNEE_LEAD)), 1.5);
			float knee = speed * (KNEE_WALK + KNEE_SWING * Mth.lerp(run, through, gallopThrough));
			// how far the thigh is raised forward beyond its stride: a crouch, the coil, knees drawn up, a seat
			float swing = Mth.lerp(run, Mth.cos(legPhase) * legSwing * speed, -Mth.sin(gallop) * 0.95F * speed + 0.2F);
			float raised = Math.max(0.0F, swing - leg.xRot);
			knee = Math.max(knee, raised * (s.isPassenger ? KNEE_SIT : KNEE_CROUCH));
			// back: the shin's bottom swings behind
			(right ? kneeRight : kneeLeft).xRot = Math.min(knee, KNEE_MAX);
		}
	}

	/** This arm is holding something, punching or forming a weapon: it keeps its elbow nearly straight. */
	private static boolean busy(AvatarRenderState s, boolean right) {
		boolean main = (s.mainArm == HumanoidArm.RIGHT) == right;
		if (main && s.swingAnimation > 0.0F) {
			return true;
		}
		if ((right ? s.rightArmPose : s.leftArmPose) != HumanoidModel.ArmPose.EMPTY) {
			return true;
		}
		WebMorphLayer.Strike strike = s.getData(WebMorphLayer.KEY);
		WebMorphLayer.Gather gather = s.getData(WebMorphLayer.GATHER);
		int side = strike != null && !strike.tendril() ? strike.side() : gather != null && !gather.tendril() ? gather.side() : 0;
		return side != 0 && side > 0 == right;
	}

	private WebHulk() {
	}

	/** 0 → 1, gradually, overshooting a little on the way: a muscle swelling out and settling, full at 1. */
	private static float swell(float g) {
		return ease(g) + Mth.sin(g * Mth.PI) * SWELL_OVER;
	}

	/** Entity id → the eased weight of its mouth being held open by the maw (eating, staring, roaring, a counter). */
	private static final WebEase MOUTH = new WebEase();

	/**
	 * How far the big body's teeth are out of the gums (0 hidden, 1 bared): on their idle beat ({@code TEETH_EVERY}),
	 * and whenever the mouth opens (a flick of the tongue, a snarl, the maw out), easing out and back in.
	 */
	static float teeth(AvatarRenderState state) {
		float age = state.ageInTicks;
		// on their own idle beat (not the tongue's), eased out and back in
		float cycle = (age + (state.id & 0xFFFF) * 53.0F) % TEETH_EVERY;
		float bare = cycle < TEETH_BARE_TICKS ? Math.min(ease(cycle / TEETH_EASE), ease((TEETH_BARE_TICKS - cycle) / TEETH_EASE)) : 0.0F;
		// the tongue flicked out between them
		float flick = flick(state);
		if (flick >= 0.0F) {
			bare = Math.max(bare, Math.min(ease(flick * FLICK_TICKS / TEETH_EASE), ease((1.0F - flick) * FLICK_TICKS / TEETH_EASE)));
		}
		// a snarl draws the lips back off them
		bare = Math.max(bare, ease(snarl(age) / 0.3F));
		// the maw out (eating, staring at a meal, roaring, a counter): the mouth is open the whole time
		boolean open = state.getData(WebSymbioteClient.EATING) != null || state.getData(WebSymbioteClient.STARE) != null
			|| state.getData(WebSymbioteClient.ROAR) != null || state.getData(WebSymbioteClient.COUNTER_MAW) != null
			|| WebHeldGrabPose.biting(state) || WebExecutionPose.biting(state) || WebMeetingClient.baring(state.id);
		bare = Math.max(bare, ease(MOUTH.to(state.id, open ? 1.0F : 0.0F, TEETH_EASE)));
		return bare;
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** How far the goo has flowed over the body when it's been built {@code g} of the way and {@code hold} of it still holds. */
	static float flowed(float g, float hold) {
		float cover = Mth.clamp((hold - (1.0F - WebSuitGrowth.HULK_PEEL)) / WebSuitGrowth.HULK_PEEL, 0.0F, 1.0F);
		return Math.min(g, Mth.lerp(Mth.lerp(cover, PEEL_KEEP, 1.0F), FLOW_FROM, FLOW_TO));
	}

	/** How far the muscle that flows on at {@code order} has flowed on (0-1), flowing over the body from where it grows. */
	static float flow(int order, float flowed) {
		float share = order / (float)WebHulkMesh.LAST_ORDER;
		return ease((flowed - FLOW_FROM - (FLOW_TO - FLOW_EACH - FLOW_FROM) * share) / FLOW_EACH);
	}

	/**
	 * How thick a muscle is (its scale across), swelling out into the brute gradually, heaving as it goes: every mass full as
	 * the change ends. {@code phase} is where it is in the heave (the head's masses share one).
	 */
	static float thick(int order, boolean head, int phase, float g, float age, float flow) {
		float share = order / (float)WebHulkMesh.LAST_ORDER;
		float from = SWELL_FROM + SWELL_STAGGER * share;
		float s = Mth.clamp((g - from) / (1.0F - from), 0.0F, 1.0F);
		float swollen;
		if (s >= 1.0F) {
			swollen = 1.0F;
		} else if (head) {
			// (in step and never past full: the fang rows must stay together)
			swollen = ease(s) + Mth.sin(age * HEAVE_RATE + phase * 1.7F) * HEAVE * Mth.sin(s * Mth.PI) * (1.0F - s);
		} else {
			swollen = swell(s) + Mth.sin(age * HEAVE_RATE + phase * 1.7F) * HEAVE * Mth.sin(s * Mth.PI);
		}
		return Mth.lerp(swollen, head ? HEAD_THIN : THIN, 1.0F) * (0.35F + 0.65F * flow);
	}

	/** How far the body inside is spread to the big body's frame (0-1) when it's been built {@code g} of the way: it grows as the goo swells. */
	static float frame(float g) {
		return ease((g - SWELL_FROM) / (1.0F - SWELL_FROM));
	}

	static float jaw(AvatarRenderState state) {
		float age = state.ageInTicks;
		float breath = Mth.sin(age * 0.11F) * JAW_BREATH;
		float snarl = snarl(age) * JAW_SNARL;
		float flick = flick(state);
		return JAW_REST + breath + snarl + (flick < 0.0F ? 0.0F : Mth.sin(flick * Mth.PI) * JAW_FLICK);
	}

	/** How far into a snarl it is (0-1): now and then, drawn back and let go. */
	static float snarl(float age) {
		return (float)Math.pow(Math.max(0.0F, Mth.sin(age * 0.045F)), 16.0);
	}

	/** Entity id → {1 while it's eating (0 after), the age it finished at}: for the flick just after a meal. */
	private static final Map<Integer, float[]> MEALS = new HashMap<>();

	/** Notes whether this player is eating (call it every frame the big body is drawn, eating or not). */
	static void noteMeal(AvatarRenderState state) {
		boolean eating = state.getData(WebSymbioteClient.EATING) != null;
		float[] meal = MEALS.get(state.id);
		if (eating) {
			if (meal == null) {
				MEALS.put(state.id, new float[] {1.0F, 0.0F});
			} else {
				meal[0] = 1.0F;
			}
		} else if (meal != null) {
			if (meal[0] > 0.0F) {
				meal[0] = 0.0F;
				meal[1] = state.ageInTicks;
			} else if (state.ageInTicks - meal[1] > MEAL_FLICK_DELAY + MEAL_FLICKS * MEAL_FLICK_GAP || state.ageInTicks < meal[1]) {
				MEALS.remove(state.id);
			}
		}
		if (MEALS.size() > 256) {
			MEALS.clear();
		}
	}

	/** How far through a flick of the tongue it is (0-1), or -1 if it's in the mouth. */
	static float flick(AvatarRenderState state) {
		float age = state.ageInTicks;
		float don = donLash(state);
		if (don >= 0.0F) {
			return don;
		}
		float meal = mealFlick(state);
		if (meal != -2.0F) {
			// licking its chops, just after a meal (and no idle flick over it)
			return meal;
		}
		float cycle = (age + (state.id & 0xFFFF) * 37.0F) % TONGUE_EVERY;
		return cycle < FLICK_TICKS ? cycle / FLICK_TICKS : -1.0F;
	}

	/**
	 * How far through one of the flicks just after a meal it is (0-1), -1 between them, or -2 when no meal was just
	 * eaten.
	 */
	static float mealFlick(AvatarRenderState state) {
		float[] meal = MEALS.get(state.id);
		if (meal == null || meal[0] != 0.0F) {
			return -2.0F;
		}
		float since = state.ageInTicks - meal[1] - MEAL_FLICK_DELAY;
		if (since < 0.0F) {
			return -1.0F;
		}
		if (since >= MEAL_FLICKS * MEAL_FLICK_GAP) {
			return -2.0F;
		}
		float in = since % MEAL_FLICK_GAP;
		return in < FLICK_TICKS ? in / FLICK_TICKS : -1.0F;
	}

	/** How far through the lash it gives when put on by hand (0-1), or -1 if not now. */
	static float donLash(AvatarRenderState state) {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		if (minecraft.level == null || !(minecraft.level.getEntity(state.id) instanceof net.minecraft.world.entity.player.Player player)) {
			return -1.0F;
		}
		Long donned = player.getAttached(com.jaymospowers.power.web.WebSymbiote.DONNED);
		if (donned == null) {
			return -1.0F;
		}
		float since = minecraft.level.getGameTime() - donned - DON_LASH_AT;
		return since >= 0.0F && since < DON_LASH_TICKS ? since / DON_LASH_TICKS : -1.0F;
	}

	/** How far out the tongue is in a flick {@code f} through (0-1): shot out fast, held a moment, drawn back in. */
	static float flickOut(float f) {
		if (f < 0.0F) {
			return 0.0F;
		}
		float out = f < FLICK_OUT ? f / FLICK_OUT : f > FLICK_BACK ? 1.0F - (f - FLICK_BACK) / (1.0F - FLICK_BACK) : 1.0F;
		out = Mth.clamp(out, 0.0F, 1.0F);
		return out * out * (3.0F - 2.0F * out);
	}

	/** What the big body's pieces were last moved to (so moving them twice in one frame moves them once). */
	private static final Map<ModelPart, float[]> MOVED = new WeakHashMap<>();

	/**
	 * Spreads a model out to the big body's frame, {@code k} of the way (0 none): the hips up {@code LEG_LIFT} and apart,
	 * the neck up along the torso (however it's bent) so the torso is {@code TORSO} long, the shoulders out with it, and
	 * the head forward of the traps in the torso's frame, its turn held in on the neck ({@link #neck}). Safe to call more
	 * than once a frame.
	 */
	static void shift(HumanoidModel<?> h, float k) {
		if (k <= 0.0F) {
			return;
		}
		// the torso's frame: lifting the neck along it keeps the shoulders and head on a bent torso
		org.joml.Quaternionf torso = new org.joml.Quaternionf().rotationZYX(h.body.zRot, h.body.yRot, h.body.xRot);
		org.joml.Vector3f along = torso.transform(new org.joml.Vector3f(0.0F, -(WebHulkMesh.BODY_LIFT - WebHulkMesh.LEG_LIFT), 0.0F));
		float nx = along.x * k, ny = (along.y - WebHulkMesh.LEG_LIFT) * k, nz = along.z * k;
		org.joml.Vector3f out = torso.transform(new org.joml.Vector3f(ARM_OUT, 0.0F, 0.0F));
		org.joml.Vector3f down = torso.transform(new org.joml.Vector3f(0.0F, WebHulkMesh.ARM_DOWN, 0.0F));
		float sink = sink(h) * k;
		ny += sink;
		org.joml.Vector3f head = torso.transform(new org.joml.Vector3f(0.0F, HEAD_DOWN, -HEAD_FORWARD));
		move(h.body, nx, ny, nz);
		move(h.rightArm, nx + (down.x - out.x) * k, ny + (down.y - out.y) * k, nz + (down.z - out.z) * k);
		move(h.leftArm, nx + (down.x + out.x) * k, ny + (down.y + out.y) * k, nz + (down.z + out.z) * k);
		move(h.rightLeg, -LEG_OUT * k, sink - WebHulkMesh.LEG_LIFT * k, 0.0F);
		move(h.leftLeg, LEG_OUT * k, sink - WebHulkMesh.LEG_LIFT * k, 0.0F);
		move(h.head, nx + head.x * k, ny + head.y * k, nz + head.z * k);
		neck(h.head, h.body, k);
	}

	/**
	 * How much further than it's been sunk its longer legs drop it (pixels), so that the lower foot is on the ground: the poses
	 * sink the body for a player's legs. A leg back behind reaches down on its toes ({@code TOES}). Not seated (both thighs
	 * raised past {@code SEATED}, with nothing under the feet), and never more than {@code SINK_MAX}.
	 */
	private static final float TOES = 4.5F, SEATED = 1.1F, SINK_MAX = 14.0F;

	private static float sink(HumanoidModel<?> h) {
		float legs = WebHulkMesh.KNEE_Y + WebHulkMesh.ANKLE_Y;
		float down = Math.max(reach(h.rightLeg.xRot, legs), reach(h.leftLeg.xRot, legs));
		float seated = Mth.clamp((Math.min(-h.rightLeg.xRot, -h.leftLeg.xRot) - SEATED) / 0.2F, 0.0F, 1.0F);
		return Mth.clamp(legs - down - Math.max(0.0F, h.root().y), 0.0F, SINK_MAX) * (1.0F - seated);
	}

	/** How far down a leg (this long from the hip to the ankle) reaches, swung this far. */
	private static float reach(float swing, float legs) {
		return Mth.cos(swing) * legs + Math.max(0.0F, Mth.sin(swing)) * TOES;
	}

	/** How brightly its veins burn now, as a grey (ARGB) to draw them in, or 0 while they're out (see {@link #BEAT_TICKS}). */
	static int veins(AvatarRenderState state) {
		float lit = Mth.clamp((WebSuitGrowth.hulkBuilt(state) - GLOW_FROM) / (1.0F - GLOW_FROM), 0.0F, 1.0F) * WebSuitGrowth.peeledHulk(state);
		if (lit <= 0.02F) {
			return 0;
		}
		boolean fast = state.getData(WebSymbioteClient.ROAR) != null || state.getData(WebSymbioteClient.EATING) != null;
		float beat = (state.ageInTicks * (fast ? BEAT_FAST : 1.0F) + (state.id & 0xFF) * 7.0F) % BEAT_TICKS;
		// lub, dub: two quick swells, the second softer, each dying away
		float thump = Math.max(thump(beat, 3.0F), 0.7F * thump(beat - 8.0F, 3.0F));
		int grey = Mth.clamp((int)(255.0F * lit * Mth.lerp(thump, BEAT_LOW, 1.0F)), 0, 255);
		return 0xFF000000 | grey << 16 | grey << 8 | grey;
	}

	/** 0, up to 1 at {@code peak} ticks, then dying away. */
	private static float thump(float t, float peak) {
		return t <= 0.0F ? 0.0F : t < peak ? ease(t / peak) : ease(1.0F - (t - peak) / 14.0F);
	}

	// ----- its size, where there's no room for it -----

	/** How much of its full size the big body is drawn at (absent: all of it): less under a low ceiling, and round your own camera. */
	public static final net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Float> FIT =
		net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey.create(() -> "jaymospowers:web_hulk_fit");
	/**
	 * Standing in its crouch it's this tall (pixels, the tendrils left out), and it's never drawn smaller than
	 * {@code FIT_MIN} of that (no shorter than the room it needs to be there at all). It takes {@code FIT_TICKS} to draw
	 * in or fill out all the way. Drawn round your own camera (First-person Model) it's {@code FIT_OWN} of its size, so
	 * your eyes are at its neck and not inside its chest.
	 */
	static final float TALL = 55.0F, FIT_MIN = 0.55F, FIT_OWN = 0.55F, FIT_TICKS = 12.0F;
	private static final WebEase FITTING = new WebEase();

	/** From LivingEntityRenderer.extractRenderState (after WebHostBody's): how much room there is over it. */
	public static void extractFit(net.minecraft.world.entity.LivingEntity entity, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state) {
		boolean host = !(entity instanceof net.minecraft.world.entity.player.Player);
		AvatarRenderState body = host ? state.getData(WebHostBody.BODY) : null;
		boolean big = host ? body != null && body.getData(WebHostBody.INTERMEDIARY) == null && entity.getAttached(com.jaymospowers.power.web.ReefKing.WINGED) == null
			: com.jaymospowers.power.web.WebSymbiote.bulked((net.minecraft.world.entity.player.Player)entity);
		if (!big || com.jaymospowers.power.web.WebSymbioteStrains.of(entity) == com.jaymospowers.power.web.WebSymbioteStrain.RED) {
			state.setData(FIT, null);
			if (body != null) {
				body.setData(FIT, null);
			}
			return;
		}
		float fit;
		if (WebFeral.ownView(entity.getId())) {
			fit = FIT_OWN;
		} else {
			float tall = TALL * 0.9375F / 16.0F * Math.max(state.scale, 0.01F);
			fit = Mth.clamp(headroom(entity, tall) / tall, FIT_MIN, 1.0F);
			fit = Mth.lerp(WebEase.smooth(FITTING.to(entity.getId(), (fit - FIT_MIN) / (1.0F - FIT_MIN), FIT_TICKS)), FIT_MIN, 1.0F);
		}
		state.setData(FIT, fit < 0.995F ? fit : null);
		if (body != null) {
			body.setData(FIT, state.getData(FIT));
		}
	}

	/** How high above its feet the first thing overhead is (blocks), up to {@code tall}. */
	private static float headroom(net.minecraft.world.entity.Entity entity, float tall) {
		double feet = entity.getY();
		net.minecraft.world.level.Level level = entity.level();
		net.minecraft.core.BlockPos.MutableBlockPos at = new net.minecraft.core.BlockPos.MutableBlockPos();
		// (from the top of its own room: nothing solid is lower than that)
		int from = Mth.floor(feet + entity.getBbHeight() - 0.01), to = Mth.floor(feet + tall);
		for (int y = from; y <= to; y++) {
			at.set(entity.getBlockX(), y, entity.getBlockZ());
			net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
			if (!shape.isEmpty()) {
				return (float)(y + shape.min(net.minecraft.core.Direction.Axis.Y) - feet);
			}
		}
		return tall;
	}

	/** The same for something drawn in the world off this player's big body (WebFeral.bodyPoint). */
	static float fit(net.minecraft.world.entity.player.Player player) {
		return WebFeral.ownView(player.getId()) ? FIT_OWN : Mth.lerp(WebEase.smooth(FITTING.of(player.getId(), 1.0F)), FIT_MIN, 1.0F);
	}

	/** How much of its full size it's drawn at (see {@link #FIT}). */
	static float fit(net.minecraft.client.renderer.entity.state.EntityRenderState state) {
		Float fit = state.getData(FIT);
		return fit == null ? 1.0F : fit;
	}

	/** After the body faces its way: drawn smaller about its feet, everything on it with it. */
	public static void rotate(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, PoseStack poseStack) {
		float fit = fit(state);
		if (fit < 1.0F) {
			poseStack.scale(fit, fit, fit);
		}
	}

	/** The maw, the bloom on its skull and the like, made for the old big body's smaller head, are drawn this much bigger on it. */
	static final float HEAD_SCALE = 1.36F;

	/** Something made for a player's body, drawn {@code by} times the size on the big body (easing up to it as it's built). */
	static void enlarge(PoseStack poseStack, AvatarRenderState state, float by) {
		float k = WebSuitGrowth.slender(state) ? 0.0F : WebSuitGrowth.hulkness(state);
		if (k > 0.0F) {
			float scale = Mth.lerp(k, 1.0F, by);
			poseStack.scale(scale, scale, scale);
		}
	}

	/** What the heads were last turned to (so turning one twice in a frame turns it once). */
	private static final Map<ModelPart, float[]> NECKED = new WeakHashMap<>();

	/**
	 * The head held on its neck, {@code k} of the way: its turn and roll limited, its pitch following the torso's a
	 * little and kept within {@code HEAD_BACK_MAX} back and {@code HEAD_FORWARD_MAX} forward of it, so the big skull can't
	 * swing into the shoulders or sink into the traps.
	 */
	private static void neck(ModelPart head, ModelPart body, float k) {
		float[] was = NECKED.get(head);
		if (was != null && was[0] == head.xRot && was[1] == head.yRot && was[2] == head.zRot) {
			return;
		}
		float yaw = Mth.lerp(k, Mth.PI, HEAD_YAW_MAX), roll = Mth.lerp(k, Mth.PI, HEAD_ROLL_MAX);
		head.yRot = Mth.clamp(head.yRot, -yaw, yaw);
		head.zRot = Mth.clamp(head.zRot, -roll, roll);
		float pitch = head.xRot + HEAD_FOLLOW * k * body.xRot;
		head.xRot = Mth.clamp(pitch, body.xRot - Mth.lerp(k, Mth.PI, HEAD_BACK_MAX), body.xRot + Mth.lerp(k, Mth.PI, HEAD_FORWARD_MAX));
		NECKED.put(head, new float[] {head.xRot, head.yRot, head.zRot});
	}

	/** What the suit's parts were last stretched to, and on which frame (so stretching one twice in a frame stretches it once). */
	private static final Map<ModelPart, float[]> STRETCHED = new WeakHashMap<>();

	/**
	 * Stretches a model laid under the big body (the suit, the goo) to its longer torso and legs, {@code k} of the way,
	 * after it's been laid (its scales set). Not the big body itself (its mesh is built long), nor the wearer's own
	 * (hidden inside it; its parts carry the layers drawn off them).
	 */
	static void stretch(HumanoidModel<?> h, float k, float frame) {
		if (k <= 0.0F || h instanceof WebHulk.Model) {
			return;
		}
		stretch(h.body, Mth.lerp(k, 1.0F, TORSO_STRETCH), frame);
		stretch(h.rightLeg, Mth.lerp(k, 1.0F, LEG_STRETCH), frame);
		stretch(h.leftLeg, Mth.lerp(k, 1.0F, LEG_STRETCH), frame);
	}

	static void stretch(ModelPart part, float by, float frame) {
		float[] was = STRETCHED.get(part);
		if (was != null && was[0] == frame && was[1] == part.yScale) {
			return;
		}
		part.yScale *= by;
		STRETCHED.put(part, new float[] {frame, part.yScale});
	}

	/** This part is where the frame shift last moved it (it's been shifted this pose). */
	static boolean moved(ModelPart part) {
		float[] was = MOVED.get(part);
		return was != null && was[0] == part.x && was[1] == part.y && was[2] == part.z;
	}

	/** The parts are in the frame where they are now ({@code legs}: the legs too), and the head's turn is held in already. */
	static void mark(HumanoidModel<?> h, boolean legs) {
		for (ModelPart part : legs ? new ModelPart[] {h.body, h.head, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg}
			: new ModelPart[] {h.body, h.head, h.rightArm, h.leftArm}) {
			MOVED.put(part, new float[] {part.x, part.y, part.z});
		}
		NECKED.put(h.head, new float[] {h.head.xRot, h.head.yRot, h.head.zRot});
	}

	static void move(ModelPart part, float dx, float dy, float dz) {
		float[] was = MOVED.get(part);
		if (was != null && was[0] == part.x && was[1] == part.y && was[2] == part.z) {
			return;
		}
		part.x += dx;
		part.y += dy;
		part.z += dz;
		MOVED.put(part, new float[] {part.x, part.y, part.z});
	}

	/**
	 * The plain suit's tongue: it has none, except just after a meal, when it flicks out of the mouth a few times
	 * ({@link #mealFlick}) as the big body's does. Drawn off the head ({@code head}, already posed).
	 */
	static void submitSuitTongue(PoseStack poseStack, SubmitNodeCollector collector, AvatarRenderState state, PlayerModel parent) {
		float flick = mealFlick(state);
		float out = flickOut(flick);
		if (out <= 0.02F) {
			return;
		}
		float age = state.ageInTicks;
		float whip = Mth.sin(flick * Mth.PI);
		poseStack.pushPose();
		parent.root().translateAndRotate(poseStack);
		parent.head.translateAndRotate(poseStack);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebTubes.TEXTURE), (pose, buffer) ->
			// out of the mouth at the front of the head, sliding back in as it's drawn in
			tongue(buffer, pose, new Vec3(0.0, -1.6, -3.4 + (1.0F - out) * 1.5), 0.2F, SUIT_TONGUE_PIECES, SUIT_TONGUE_PIECE,
				SUIT_TONGUE_WIDTH, SUIT_TONGUE_THICK, age, out, whip, TONGUE_DROOP, state.lightCoords));
		poseStack.popPose();
	}

	/**
	 * Lays a tongue from {@code at} (model pixels: -Z ahead, +Y down) heading out at {@code pitch} (down from straight
	 * ahead): {@code pieces} pieces of {@code piece} pixels, each {@code out} of its length (0 drawn right in, 1 all the
	 * way out), drooping {@code droop} more each piece, a ripple running down it, and its tip whipping from side to side
	 * with {@code whip} (0-1). Shared with the maw's tongue (WebMouthLayer).
	 */
	static void tongue(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float pitch, int pieces, float piece, float width, float thick,
		float age, float out, float whip, float droop, int light) {
		for (int i = 0; i < pieces; i++) {
			float f = i / (float)pieces;
			// straighter while it's thrust out, drooping more toward the tip, a ripple running down it
			pitch += droop * (1.0F - whip * 0.5F) + Mth.sin(age * 0.23F - i * 0.6F) * TONGUE_RIPPLE * f;
			float yaw = Mth.sin(age * 0.13F - i * 0.45F) * TONGUE_SWAY * (0.3F + f) * 0.5F
				+ Mth.sin(age * 1.9F - i * 0.7F) * TONGUE_FLUTTER * f * whip;
			Vec3 dir = new Vec3(Mth.sin(yaw) * Mth.cos(pitch), Mth.sin(pitch), -Mth.cos(yaw) * Mth.cos(pitch));
			Vec3 next = at.add(dir.scale(piece * out));
			float w0 = width * (1.0F - 0.55F * f), w1 = width * (1.0F - 0.55F * (i + 1) / pieces);
			float t0 = thick * (1.0F - 0.4F * f), t1 = thick * (1.0F - 0.4F * (i + 1) / pieces);
			if (i == pieces - 1) {
				// a pointed tip
				w1 = 0.15F;
				t1 = 0.1F;
			}
			WebTubes.prism(buffer, pose, at.scale(1.0 / 16.0), next.scale(1.0 / 16.0), new Vec3(1.0, 0.0, 0.0), w0 / 16.0, t0 / 16.0, w1 / 16.0,
				t1 / 16.0, WebTubes.RED, light);
			at = next;
		}
	}
}
