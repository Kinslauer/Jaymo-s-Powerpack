package com.jaymospowers.client.fight;

import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.gear.Greatsword;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Draws a greatsword fighter with Cleave's clips (DH1120's Cleave, MIT: its GreatswordPlayerRenderer): the clip's pose read
 * onto the render state ({@link #extract}), laid over the body after it animates ({@link #applyModel}: torso, head, legs,
 * both arms on the hilt, through {@link BodyRig}), and the blade drawn where the rig puts the grip ({@link #submitItem}).
 * Your own body in first person is the same body, so you see the stroke as everyone else does.
 */
public final class SwingPose {
	/** The 32-pixel blade runs corner to corner; its grip is 11.5 pixels below and left of the middle. */
	private static final float GRIP_TO_CENTER = 11.5F * Mth.SQRT_OF_TWO;
	/** Half as long as that sprite's blade and hilt are, corner to corner (pixels). */
	private static final float SPRITE_HALF = 21.0F;
	/** A hand's own frame (the weapon up +y, its edge toward -z) laid on the rig's (the blade out along -z, its edge +x). */
	private static final Quaternionf ALIGN_HELD = new Quaternionf().setFromNormalized(new Matrix3f(0, 1, 0, 0, 0, -1, -1, 0, 0));
	private static final Quaternionf ALIGN_TEXTURE = new Quaternionf().rotationX(-Mth.HALF_PI).rotateZ(Mth.PI / 4);

	/** How much higher (degrees) and further out (pixels) your own hands are drawn in first person. */
	private static final float VIEW_LIFT = 7.0F, VIEW_REACH = 1.0F;

	/**
	 * A claymore in your own first person view: this many times as long and as wide. Seen almost end on, with the hilt in the
	 * fists, it looks smaller than it is; its point comes to about where its stroke lands ({@code Style#edgeTo}).
	 */
	private static final float VIEW_CLAYMORE_LONG = 1.15F, VIEW_CLAYMORE_WIDE = 1.3F;

	/** How much of a boxer's evade your own hands go along with in first person, and how far toward their style's guard a boxer stands at rest. */
	private static final float VIEW_LEAN = 0.35F, STAND = 0.55F;

	public static final RenderStateDataKey<Posed> KEY = RenderStateDataKey.create(() -> "jaymospowers:swing_pose");

	/** One frame's pose, and (once laid) the rig that placed the hands. */
	public static final class Posed {
		final float[] pose;
		final int hand;
		final boolean slim;
		final float headYaw, headPitch;
		final BodyRig rig = new BodyRig();
		final ItemStackRenderState blade = new ItemStackRenderState();
		final Grip hold;
		final boolean offFree;
		/** Whether it's the greatsword, drawn from its own sprite rather than as the hand holds it. */
		final boolean sprite;
		/** In a boxer's evade: how far the hips sink (pixels), and how far the legs are in its stance (0 to 1). */
		float sink, stance;
		/** Your own arms left out of the view (both would be before your eyes). */
		boolean armless;
		/** Shield arm side (-1 right, +1 left, 0 none), stance, bash progress, and whether drawn in own first-person view. */
		int shieldSide;
		@Nullable GuardStance shieldStance;
		float shieldBash;
		boolean ownView;
		/** A claymore before your own eyes ({@link #VIEW_CLAYMORE_LONG}). */
		boolean ownClaymore;
		/** An Arsenal's off hand held out as void ({@link com.jaymospowers.client.power.arsenal.ArsenalWardClient}): its side (-1 right, +1 left, 0 none), how far out it is, and the blow it goes to meet. */
		int wardSide;
		float ward, wardMeeting;
		final org.joml.Vector3f wardTo = new org.joml.Vector3f();
		/** Whether the main hand holds a fighting weapon (otherwise leave main-hand item submission to vanilla). */
		boolean mainWeapon = true;
		/**
		 * (Charged punch, {@link ChargedPunchPose}) how much of this pose shows (0-1), over {@code under} (another fight pose) or
		 * the body as it stood; and the legs: the front one's and the back one's turn (degrees, + forward), the body's lift (pixels).
		 */
		float weight = 1.0F;
		@Nullable Posed under;
		float @Nullable [] legs;
		boolean ready;
		/** The hands are on something at its own spot, so {@link PoseGuard} leaves them; and which clip this is, where it's told apart from the next by that alone. */
		boolean pinned;
		int clip;
		/** A stroke is being struck (not drawn back from, nor held in guard). */
		boolean blow;
		/** Only standing ready: neither striking nor guarding. */
		boolean rest;

		Posed(float[] pose, int hand, boolean slim, float headYaw, float headPitch, Grip hold, boolean offFree, boolean sprite) {
			this.hold = hold;
			this.offFree = offFree;
			this.sprite = sprite;
			this.pose = pose;
			this.hand = hand;
			this.slim = slim;
			this.headYaw = headYaw;
			this.headPitch = headPitch;
		}
	}

	private SwingPose() {
	}

	static void preview(AvatarRenderState state, float[] pose, com.jaymospowers.fight.Style style, ItemStack weapon, Player player) {
		int hand = state.mainArm == HumanoidArm.RIGHT ? 1 : -1;
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Posed posed = new Posed(pose, hand, slim, 0, 0, com.jaymospowers.fight.School.grip(player, style), false, Greatsword.is(weapon));
		posed.mainWeapon = !weapon.isEmpty();
		if (posed.sprite) {
			Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, weapon, ItemDisplayContext.NONE, player);
		}
		state.setData(KEY, posed);
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, null);
		if (!(entity instanceof Player player) || state.ageInTicks == 0 || state.isVisuallySwimming || state.isFallFlying || state.isAutoSpinAttack
			|| state.pose != Pose.STANDING && state.pose != Pose.CROUCHING || !SwingAnim.animates(player)) {
			return;
		}
		if (GrapplePose.poses(player)) {
			return; // (the hands are on somebody)
		}
		if (SpecialCutPose.poses(player)) {
			return; // (a special cut has the arms)
		}
		SwingAnim anim = SwingAnim.of(player);
		if (anim == null || anim.style == com.jaymospowers.fight.Style.FIST && !SwingAnim.fistsUp(player)
			&& EvadePose.boxer(player, partialTicks) == null) {
			return;
		}
		if (anim.state == 0 && anim.guard == null && com.jaymospowers.client.freerun.CoreMotionClient.playing(player, "katana")) {
			return; // (the blade is sliding home: the clip has the whole body)
		}
		boolean own = player == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		if (!own && state.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) != null) {
			return; // (a finisher has the arms and the weapon: the stance held them still all through it)
		}
		if (!own && anim.state == 0 && anim.guard == null && com.jaymospowers.client.ProneTransition.rising(player, partialTicks)) {
			return; // (still on the ground, getting up: the weapon comes up with the body, unless it strikes)
		}
		boolean rest = anim.state == 0 && anim.guard == null;
		if (!own && rest && com.jaymospowers.client.power.gravity.GravityArmPose.reaches(player)) {
			return; // (the arm is held out to what it lifts)
		}
		anim.ownView = own;
		boolean shielding = anim.shieldGuard && anim.guard != null && com.jaymospowers.fight.Shields.hand(player) != null;
		if (own && shielding && com.jaymospowers.fight.Shields.vanillaLook(com.jaymospowers.fight.Shields.held(player))) {
			// Vanilla & tower shields keep vanilla's first-person look via FirstPersonModelMountedHandsMixin + ShieldFirstPersonMixin.
			return;
		}
		float tick = player.tickCount + partialTicks;
		float[] pose = anim.sample(tick, state.walkAnimationPos);
		if (pose == null) {
			return;
		}
		pose = pose.clone();
		float[] second = anim.pair && !shielding ? anim.second.clone() : null;
		EvadePose.Boxer evading = null;
		boolean armless = false;
		boolean fists = anim.style == com.jaymospowers.fight.Style.FIST; // (the rig itself brings your own fists into view)
		if (own && !shielding && !fists) {
			// your own hands carried a little higher, so the blade's path crosses the view
			float guard = anim.guarding(tick);
			armless = guard > 0.4F && anim.guard != null && GuardView.armless(anim.guard, anim.grip);
			float[] held = guard > 0.0F ? pose.clone() : pose;
			if (guard < 1.0F) {
				raise(pose, anim.grip, Greatsword.is(player.getMainHandItem()));
			}
			for (int i = 1; guard > 0.0F && i < pose.length; i++) {
				pose[i] = Mth.lerp(guard, pose[i], held[i]);
			}
			if (second != null && guard < 1.0F) {
				held = second.clone();
				raise(second, anim.grip, false);
				for (int i = 1; guard > 0.0F && i < second.length; i++) {
					second[i] = Mth.lerp(guard, second[i], held[i]);
				}
			}
		}
		if (fists && !shielding) {
			stand(player, anim, tick, pose);
			evading = EvadePose.boxer(player, partialTicks);
			if (evading != null) {
				// (your own fists only go with the lean a little, or they'd leave your view)
				float[] full = evading.evade().pose(player);
				float lean = evading.lean() * (own ? VIEW_LEAN : 1.0F);
				for (int i = 1; i < pose.length; i++) {
					pose[i] = Mth.lerp(lean, pose[i], full[i]);
				}
			}
		}
		ItemStack stack = player.getMainHandItem();
		int hand = state.mainArm == HumanoidArm.RIGHT ? 1 : -1;
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Posed posed = new Posed(pose, hand, slim, state.yRot, state.xRot, anim.grip, !player.getOffhandItem().isEmpty(), Greatsword.is(stack));
		posed.armless = armless;
		posed.clip = anim.style.ordinal();
		posed.blow = anim.striking();
		posed.rest = rest;
		posed.sink = evading == null || own ? 0.0F : evading.evade().sink * evading.lean();
		posed.stance = evading == null || own ? 0.0F : evading.lean();
		posed.ownView = own;
		posed.ownClaymore = own && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("claymore");
		posed.rig.ownView = own && (fists || anim.kicking());
		posed.rig.ownGuard = own && fists && !shielding ? anim.guarding(tick) : 0.0F;
		posed.rig.second = second;
		posed.rig.viewTurn = own && fists ? anim.viewTurn(tick, hand) * Mth.DEG_TO_RAD : 0.0F;
		posed.mainWeapon = HeldKinds.fights(stack);
		if (shielding) {
			net.minecraft.world.InteractionHand sh = com.jaymospowers.fight.Shields.hand(player);
			if (sh != null) {
				HumanoidArm shieldArm = sh == net.minecraft.world.InteractionHand.MAIN_HAND ? state.mainArm : state.mainArm.getOpposite();
				posed.shieldSide = shieldArm == HumanoidArm.RIGHT ? -1 : 1;
				posed.shieldStance = anim.guard;
				posed.shieldBash = anim.bashProgress(tick);
			}
		}
		float warding = !shielding && !fists && second == null ? anim.guarding(tick) : 0.0F;
		if (warding > 0.0F && com.jaymospowers.power.arsenal.ArsenalWard.hand(player)) {
			posed.wardSide = hand;
			posed.ward = warding * warding * (3.0F - 2.0F * warding);
			posed.wardMeeting = com.jaymospowers.client.power.arsenal.ArsenalWardClient.meeting(player, partialTicks, posed.wardTo);
		}
		if (posed.sprite) {
			Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, stack, ItemDisplayContext.NONE, player);
		}
		state.setData(KEY, posed);
	}

	/**
	 * Once every pose is on {@code state}, before any of it is drawn: a stance at rest leaves the arms and the weapon to a
	 * move that has them, and a blow or a guard leaves them to whatever has the whole body. Your own view keeps its hands.
	 */
	public static void giveWay(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state) {
		Posed posed = state.getData(KEY);
		if (posed == null || posed.ownView) {
			return;
		}
		if (posed.legs != null) {
			// (hands on somebody, or a charged punch: that stays, and comes out of whatever else is on)
			if (posed.under != null && gives(state, posed.under)) {
				posed.under = null;
			}
			return;
		}
		if (gives(state, posed)) {
			state.setData(KEY, null);
		}
	}

	private static boolean gives(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, Posed posed) {
		return posed.rest ? com.jaymospowers.client.PoseTakeover.restYields(state) : com.jaymospowers.client.PoseTakeover.taken(state);
	}

	/** An Arsenal's off hand turned to void in {@code renderState}: how far (0 to 1), below 0 for the right arm. */
	public static float voidHand(HumanoidRenderState renderState) {
		Posed posed = renderState.getData(KEY);
		return posed == null ? 0.0F : posed.ward * posed.wardSide;
	}

	/** A boxer at rest stands as their style does: part of the way to its guard. */
	private static void stand(Player player, SwingAnim anim, float tick, float[] pose) {
		float spent = anim.spent(tick, com.jaymospowers.boxing.Boxing.gassed(player));
		if (spent > 0.0F) {
			// (nothing left: the hands hang and the shoulders heave with every breath)
			spent *= settle(anim, tick);
			float breath = Mth.sin(tick * 0.3F);
			pose[BodyClips.REACH_LIFT] = Mth.lerp(spent, pose[BodyClips.REACH_LIFT], -62.0F + breath * 3.0F);
			pose[BodyClips.OFF_LIFT] = Mth.lerp(spent, pose[BodyClips.OFF_LIFT], -62.0F + breath * 3.0F);
			pose[BodyClips.REACH_YAW] = Mth.lerp(spent, pose[BodyClips.REACH_YAW], -8.0F);
			pose[BodyClips.OFF_YAW] = Mth.lerp(spent, pose[BodyClips.OFF_YAW], -8.0F);
			pose[BodyClips.REACH] = Mth.lerp(spent, pose[BodyClips.REACH], 8.8F);
			pose[BodyClips.OFF_REACH] = Mth.lerp(spent, pose[BodyClips.OFF_REACH], 8.8F);
			pose[BodyClips.TWIST] = Mth.lerp(spent, pose[BodyClips.TWIST], 6.0F);
			pose[BodyClips.LEAN] = Mth.lerp(spent, pose[BodyClips.LEAN], 14.0F - breath * 4.0F);
			pose[BodyClips.HEAD_PITCH] = Mth.lerp(spent, pose[BodyClips.HEAD_PITCH], 8.0F - breath * 3.0F);
		}
		com.jaymospowers.boxing.Boxing.Style style = com.jaymospowers.fight.FightModules.BOXING ? com.jaymospowers.boxing.Boxing.boxing(player) : null;
		float settled = settle(anim, tick) * (1.0F - spent);
		GuardStance stance = style == null ? null : switch (style) {
			case ARROW_SLIT -> GuardStance.HIGH;
			case LONG_GUARD -> GuardStance.MIDDLE;
			case BASTION -> GuardStance.LOW;
			case BRANCHING -> null;
		};
		if (stance == null || settled <= 0.0F) {
			return;
		}
		float[] to = stance.pose(Grip.FISTS);
		for (int i = 1; i < pose.length; i++) {
			if (i != BodyClips.STRIDE) {
				pose[i] = Mth.lerp(settled * STAND, pose[i], to[i]);
			}
		}
	}

	private static float settle(SwingAnim anim, float tick) {
		return anim.settle(tick);
	}

	/** A kick that turns the body right round takes your own view with it (Andy, 2026-12-17: "any turning attacks need to really turn the player camera too"). */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		SwingAnim anim = SwingAnim.of(minecraft.player);
		float turn = anim == null || anim.style != com.jaymospowers.fight.Style.FIST ? 0.0F
			: anim.viewTurn(minecraft.player.tickCount + partialTicks, minecraft.player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1);
		if (turn != 0.0F) {
			poseStack.rotateDegrees(com.mojang.math.Axis.YP, turn);
		}
	}

	/** Down on bent knees, from the avatar's rotations: a boxer's evade sinks the hips, the feet stay on the ground. */
	public static void sink(AvatarRenderState state, PoseStack poseStack) {
		Posed posed = state.getData(KEY);
		if (posed != null && posed.sink > 0.0F) {
			poseStack.translate(0.0F, -posed.sink / 16.0F * EvadePose.DRAWN, 0.0F);
		}
	}

	/** How far each knee folds for hips {@code sink} pixels down on legs {@code apart} (radians) from under them. */
	private static float fold(float sink, float apart) {
		return (float) Math.acos(Mth.clamp((12.0F - sink) / (12.0F * Mth.cos(apart)), -1.0F, 1.0F));
	}

	/** Brings a frame into your own view: the greatsword only a little; shorter weapons higher as they strike, and never over or behind the eyes. */
	private static void raise(float[] pose, Grip hold, boolean greatsword) {
		pose[BodyClips.REACH] += VIEW_REACH;
		if (greatsword) {
			pose[BodyClips.REACH_LIFT] += VIEW_LIFT;
			return;
		}
		// (two hands meet before the eyes, so they stay lower than one does off its own shoulder)
		float lift = under(pose[BodyClips.REACH_LIFT] + VIEW_LIFT + 6.0F, hold.both() ? -14.0F : 4.0F);
		pose[BodyClips.REACH_LIFT] = lift < -20.0F ? -20.0F + (lift + 20.0F) * 0.4F : lift;
		pose[BodyClips.REACH_YAW] *= 0.8F;
		if (hold.both()) {
			// a long weapon wound up overhead is carried out to the side, so it never stands before the eyes
			float over = Mth.clamp((pose[BodyClips.BLADE_LIFT] - 50.0F) / 40.0F, 0.0F, 1.0F);
			pose[BodyClips.REACH_YAW] += 26.0F * over;
			pose[BodyClips.BLADE_YAW] += 34.0F * over;
		}
		float point = under(pose[BodyClips.BLADE_LIFT], hold.both() ? 56.0F : 72.0F);
		pose[BodyClips.BLADE_LIFT] = point < 0.0F ? point * 0.5F : point;
		float yaw = pose[BodyClips.BLADE_YAW];
		pose[BodyClips.BLADE_YAW] = Math.copySign(under(Math.abs(yaw), 70.0F), yaw);
	}

	/** {@code value}, hardly rising past {@code most}. */
	private static float under(float value, float most) {
		return value <= most ? value : most + (value - most) * 0.15F;
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof HumanoidRenderState state)) {
			return;
		}
		Posed posed = state.getData(KEY);
		if (posed == null) {
			return;
		}
		if (model instanceof HumanoidModel<?> h) {
			apply(state, posed, h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg);
		} else if (model instanceof net.minecraft.client.model.monster.illager.IllagerModel<?> illager) {
			ModelPart root = illager.root();
			if (!PoseGuard.whole(root)) {
				return;
			}
			if (root.hasChild("arms")) {
				root.getChild("arms").visible = false;
			}
			root.getChild("right_arm").visible = root.getChild("left_arm").visible = true;
			apply(state, posed, root.getChild("head"), root.getChild("body"), root.getChild("right_arm"),
				root.getChild("left_arm"), root.getChild("right_leg"), root.getChild("left_leg"));
		}
	}

	private static void apply(HumanoidRenderState state, Posed posed, ModelPart head, ModelPart body,
		ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg) {
		if (posed.legs != null) {
			ChargedPunchPose.apply(state, posed, head, body, rightArm, leftArm, rightLeg, leftLeg);
			return;
		}
		lay(state, posed, head, body, rightArm, leftArm, rightLeg, leftLeg);
	}

	/** Lays {@code posed} over the parts as they stand. */
	static void lay(HumanoidRenderState state, Posed posed, ModelPart head, ModelPart body,
		ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg) {
		BodyRig rig = posed.rig;
		read(head, rig.head);
		read(body, rig.body);
		read(rightArm, rig.rightArm);
		read(leftArm, rig.leftArm);
		read(rightLeg, rig.rightLeg);
		read(leftLeg, rig.leftLeg);
		rig.apply(posed.pose, posed.hand, posed.headYaw, posed.headPitch, state.walkAnimationSpeed, !state.isPassenger && state.pose != Pose.FALL_FLYING,
			state.isCrouching && posed.legs == null, state.isPassenger, posed.slim, posed.hold, posed.offFree);
		if (posed.shieldSide != 0 && posed.shieldStance != null) {
			rig.poseShieldArm(posed.shieldSide, posed.shieldStance, posed.shieldBash, posed.ownView, posed.slim);
		}
		ShieldDraw.lay(state, posed);
		if (posed.wardSide != 0) {
			rig.poseWardArm(posed.wardSide, posed.ward, posed.wardTo, posed.wardMeeting, posed.ownView, posed.slim);
		}
		write(rig.head, head);
		write(rig.body, body);
		write(rig.rightArm, rightArm);
		write(rig.leftArm, leftArm);
		if (posed.armless) {
			// (far under the floor; the next frame puts them back. A void hand stays: it's out ahead, not before the eyes)
			rightArm.y = posed.wardSide < 0 ? rightArm.y : 1000.0F;
			leftArm.y = posed.wardSide > 0 ? leftArm.y : 1000.0F;
		}
		write(rig.rightLeg, rightLeg);
		write(rig.leftLeg, leftLeg);
		if (posed.stance > 0.0F) {
			// (one leg ahead and one behind, both bent as far as the hips have sunk)
			float apart = com.jaymospowers.fight.Evade.STANCE * posed.stance, fold = fold(posed.sink, apart);
			float ahead = Math.copySign(apart, posed.pose[BodyClips.STRIDE] * posed.hand);
			leg(rightLeg, ahead - fold, posed.stance);
			leg(leftLeg, -ahead - fold, posed.stance);
		}
		// (the hat, jacket, sleeves and trousers hang off these parts and follow them)
		posed.ready = true;
	}

	private static void leg(ModelPart leg, float thigh, float amount) {
		leg.xRot = Mth.lerp(amount, leg.xRot, thigh);
		leg.y = Mth.lerp(amount, leg.y, 12.0F);
	}

	/** The last thing before the model is drawn: a fist fighter's elbows, folded as the rig bent them (straight again after, {@code KneeBend}). */
	public static void bendLimbs(Model<?> model, Object renderState) {
		if (!(renderState instanceof HumanoidRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Posed posed = state.getData(KEY);
		if (posed == null || !posed.ready) {
			return;
		}
		if (posed.hold != Grip.FISTS) {
			// (a kick with a weapon in hand folds the knee alone)
			if (posed.rig.rightLeg.bend > 0.0F || posed.rig.leftLeg.bend > 0.0F) {
				com.jaymospowers.client.KneeBend.bend(h.rightLeg, posed.rig.rightLeg.bend);
				com.jaymospowers.client.KneeBend.bend(h.leftLeg, posed.rig.leftLeg.bend);
			}
			return;
		}
		// (a shield's arm is straight: its pose came after the fists' and cleared the bend)
		com.jaymospowers.client.KneeBend.bend(h.rightArm, -posed.rig.rightArm.bend, BodyRig.ELBOW, false);
		com.jaymospowers.client.KneeBend.bend(h.leftArm, -posed.rig.leftArm.bend, BodyRig.ELBOW, false);
		if (posed.rig.rightLeg.bend > 0.0F || posed.rig.leftLeg.bend > 0.0F) {
			com.jaymospowers.client.KneeBend.bend(h.rightLeg, posed.rig.rightLeg.bend);
			com.jaymospowers.client.KneeBend.bend(h.leftLeg, posed.rig.leftLeg.bend);
		} else if (posed.stance > 0.0F) {
			float knee = 2.0F * fold(posed.sink, com.jaymospowers.fight.Evade.STANCE * posed.stance);
			com.jaymospowers.client.KneeBend.bend(h.rightLeg, knee);
			com.jaymospowers.client.KneeBend.bend(h.leftLeg, knee);
		}
	}

	static void read(ModelPart part, BodyRig.Part to) {
		to.set(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot);
	}

	static void write(BodyRig.Part from, ModelPart part) {
		part.x = from.x;
		part.y = from.y;
		part.z = from.z;
		part.xRot = from.xRot;
		part.yRot = from.yRot;
		part.zRot = from.zRot;
	}

	/** Just before {@code item} is drawn in a hand, {@code poses} at that hand ({@link ShieldDraw#turn}, {@link PoseGuard#hold}). */
	public static void turnItem(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack poses) {
		ShieldDraw.turn(state, item, stack, arm, poses);
		if (!HeldKinds.shield(stack)) {
			org.joml.Matrix4f turn = PoseGuard.hold(state, stack, arm, null);
			if (turn != null) {
				poses.mulPose(turn);
			}
		}
	}

	private static final PoseStack LINE = new PoseStack();
	private static final Quaternionf EDGE = new Quaternionf();

	/** Where {@link #submitItem} draws a weapon, in the model's space (blocks): the same matrix every time. */
	static org.joml.Matrix4f line(ItemStackRenderState item, org.joml.Vector3f grip, Quaternionf blade) {
		PoseStack at = LINE;
		at.setIdentity();
		at.translate(grip.x / 16.0F, grip.y / 16.0F, grip.z / 16.0F);
		at.rotate(blade);
		at.rotate(ALIGN_HELD);
		HeldLine.lay(item, at);
		return at.last().pose();
	}

	private static final ShaftClear.Reach SPRITE = new ShaftClear.Reach(GRIP_TO_CENTER + SPRITE_HALF, SPRITE_HALF - GRIP_TO_CENTER);

	/** How far the weapon in the main hand ({@code other}: the other one) reaches from its grip, where {@link #submitItem} draws it; null if there's none or it can't be told. */
	static ShaftClear.@Nullable Reach reach(HumanoidRenderState state, Posed posed, boolean other) {
		if (posed.sprite && !other) {
			return posed.blade.isEmpty() ? null : SPRITE;
		}
		ItemStackRenderState item = state.mainArm == HumanoidArm.RIGHT == other ? state.leftHandItemState : state.rightHandItemState;
		if (item.isEmpty()) {
			return null;
		}
		return Extent.of(item);
	}

	/** The weapon in the main hand, drawn along the rig's blade; true if drawn (the layer's own drawing skipped). */
	public static boolean submitItem(ArmedEntityRenderState renderState, ItemStackRenderState item, HumanoidArm arm, PoseStack poses, SubmitNodeCollector collector,
		int light) {
		if (!(renderState instanceof HumanoidRenderState state) || arm != state.mainArm && (state.getData(KEY) == null || state.getData(KEY).rig.second == null)) {
			return false;
		}
		Posed posed = state.getData(KEY);
		if (posed == null || !posed.ready || !posed.mainWeapon || (posed.sprite ? posed.blade : item).isEmpty()) {
			return false;
		}
		BodyRig rig = posed.rig;
		poses.pushPose();
		boolean other = arm != state.mainArm;
		org.joml.Vector3f grip = other ? rig.offGrip : rig.grip;
		poses.translate(grip.x / 16.0F, grip.y / 16.0F, grip.z / 16.0F);
		Quaternionf blade = EDGE.set(other ? rig.offBlade : rig.blade);
		if (arm == HumanoidArm.LEFT && (posed.sprite || HeldLine.turned(item, state.leftHandItemStack))) {
			// (half round about its own line, for the edge to lead there too)
			blade.rotateZ(Mth.PI);
		}
		poses.rotate(blade);
		if (posed.sprite) {
			poses.translate(0.0F, 0.0F, -GRIP_TO_CENTER / 16.0F);
			poses.rotate(ALIGN_TEXTURE);
			poses.scale(2.0F, 2.0F, 1.0F);
			posed.blade.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		} else {
			// as a hand holds it, that hold turned so the weapon runs up the rig's blade and its edge leads
			poses.rotate(ALIGN_HELD);
			if (posed.ownClaymore && !other) {
				poses.scale(VIEW_CLAYMORE_WIDE, VIEW_CLAYMORE_LONG, VIEW_CLAYMORE_WIDE);
			}
			HeldLine.lay(item, poses);
			org.joml.Matrix4f turn = posed.ownView ? null : PoseGuard.hold(state, arm == HumanoidArm.RIGHT ? state.rightHandItemStack : state.leftHandItemStack, arm, line(item, grip, blade));
			if (turn != null) {
				poses.mulPose(turn);
			}
			item.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		}
		poses.popPose();
		return true;
	}
}
