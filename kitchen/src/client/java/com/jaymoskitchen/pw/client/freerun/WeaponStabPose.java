package com.jaymoskitchen.pw.client.freerun;

import com.jaymoskitchen.pw.freerun.WeaponStab;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The wall stab as everyone sees it ({@link WeaponStab#STAB}, Andy's pick): both hands on the hilt over the head, the
 * blade driven into the wall, the body to the wall and the legs hanging. You can look around (Andy: "you should be able
 * to look around like the clip, and the arm switches as you do"): the body turns half way with the look and the head
 * the rest; looking along or away from the wall one hand lets go, and the arm on the wall's side keeps the blade, so
 * turning the other way switches arms (the blade goes over to that hand). The blade is turned to point into the wall
 * whichever way the body faces. First person: {@code WeaponStabFirstPersonMixin}.
 */
public final class WeaponStabPose {
	// ===== the look: knobs to tweak ==================================================================================
	/** The body turns this share of the way with your look (the head turns the rest, as far as a neck turns: radians). */
	static final float BODY_FOLLOW = 0.5F, HEAD_TURN_MAX = 1.3F;
	/** Looking within this many degrees of the wall both hands are on the hilt; past it one lets go over this many more. */
	static final float BOTH_HANDS = 35.0F, LET_GO = 25.0F;
	/** The arms up on the hilt: leaned toward the wall, hands drawn together, reaching out to a wall at the side (radians). */
	static final float ARM_LEAN = 0.45F, ARM_IN = 0.3F, ARM_REACH = 0.45F;
	/** The free arm: forward a little and out for balance (radians). */
	static final float FREE_FORWARD = -0.3F, FREE_OUT = 0.55F;
	/** The legs hang a little forward and apart, knees soft (radians). */
	static final float LEG_FORWARD = -0.12F, LEG_OUT = 0.08F, KNEE = 0.35F;
	/** Ticks to settle into the pose, and to let go of it. */
	static final float EASE_IN = 3.0F, EASE_OUT = 4.0F;
	// ================================================================================================================

	/**
	 * {@code in}: how settled into the pose (0-1); {@code turn}: degrees the body turns from its own way to the pose's;
	 * {@code wall}: degrees from the pose's facing to the wall (+ to the right); {@code right}, {@code left}: how much each
	 * hand holds the hilt (0-1).
	 */
	public record Stab(float in, float turn, float wall, float right, float left) {
	}

	public static final RenderStateDataKey<Stab> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:weapon_stab");

	private static final java.util.Map<Integer, Track> TRACKS = new java.util.HashMap<>();

	private static final class Track {
		final float started;
		float ended = Float.NaN;
		float wallYaw;

		Track(float started, float wallYaw) {
			this.started = started;
			this.wallYaw = wallYaw;
		}
	}

	private WeaponStabPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		state.setData(KEY, null);
		Direction face = entity instanceof net.minecraft.world.entity.player.Player player ? WeaponStab.stabbed(player) : null;
		float time = entity.level().getGameTime() + partialTicks;
		Track track = TRACKS.get(entity.getId());
		if (face != null) {
			if (track == null || !Float.isNaN(track.ended)) {
				track = new Track(time, face.toYRot());
				TRACKS.put(entity.getId(), track);
			}
			track.wallYaw = face.toYRot();
		} else if (track != null && Float.isNaN(track.ended)) {
			track.ended = time;
		}
		if (track == null) {
			return;
		}
		float weight;
		if (face != null) {
			weight = smooth(Mth.clamp((time - track.started) / EASE_IN, 0.0F, 1.0F));
		} else {
			float out = (time - track.ended) / EASE_OUT;
			if (out >= 1.0F || out < 0.0F) {
				TRACKS.remove(entity.getId());
				return;
			}
			weight = 1.0F - smooth(out);
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson() || entity.isPassenger()) {
			return;
		}
		float look = Mth.wrapDegrees(Mth.rotLerp(partialTicks, entity.yHeadRotO, entity.yHeadRot) - track.wallYaw);
		float facing = track.wallYaw + Mth.clamp(look, -180.0F, 180.0F) * BODY_FOLLOW;
		float bodyYaw = Mth.rotLerp(partialTicks, entity.yBodyRotO, entity.yBodyRot);
		float turn = Mth.wrapDegrees(bodyYaw - facing);
		// the wall from the body's new facing: + to its right. The hand on that side keeps the hilt
		float wall = Mth.wrapDegrees(track.wallYaw - facing);
		float off = Math.max(0.0F, Math.abs(look) - BOTH_HANDS) / LET_GO;
		float lets = Mth.clamp(off, 0.0F, 1.0F);
		float right = wall >= 0.0F ? 1.0F : 1.0F - lets;
		float left = wall <= 0.0F ? 1.0F : 1.0F - lets;
		state.setData(KEY, new Stab(weight, turn, wall, right, left));
	}

	/**
	 * After the player's hands are read (AvatarRenderer): when only the off hand holds the hilt, the blade is drawn in
	 * that hand (and whatever it held is out of sight till it lets go again).
	 */
	public static void extractAvatar(Avatar entity, AvatarRenderState state, float partialTicks) {
		Stab stab = state.getData(KEY);
		if (stab == null) {
			return;
		}
		HumanoidArm main = entity.getMainArm();
		float mainHold = main == HumanoidArm.RIGHT ? stab.right() : stab.left();
		if (mainHold >= 0.5F) {
			return;
		}
		ItemStack blade = entity.getMainHandItem();
		boolean offRight = main == HumanoidArm.LEFT;
		ItemStackRenderState into = offRight ? state.rightHandItemState : state.leftHandItemState;
		ItemStackRenderState from = offRight ? state.leftHandItemState : state.rightHandItemState;
		Minecraft.getInstance().getItemModelResolver().updateForLiving(into, blade,
			offRight ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, entity);
		from.clear();
		if (offRight) {
			state.rightHandItemStack = blade;
			state.leftHandItemStack = ItemStack.EMPTY;
		} else {
			state.leftHandItemStack = blade;
			state.rightHandItemStack = ItemStack.EMPTY;
		}
	}

	/** After the body faces its way: turned half way with the look. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Stab stab = state.getData(KEY);
		if (stab == null || state.deathTime > 0.0F) {
			return;
		}
		poseStack.rotateDegrees(Axis.YP, stab.turn() * stab.in());
	}

	/** After the model animates: the arms up on the hilt (or one up, one free), the legs hanging, the head to the look. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Stab stab = living.getData(KEY);
		if (stab == null) {
			return;
		}
		float e = stab.in();
		// (an arm turned half round about the body's forward axis points up with the blade still forward; leaned on X
		// first, the blade then points down into the wall. Y turns the blade toward a wall at the side)
		float blade = -stab.wall() * Mth.DEG_TO_RAD;
		float both = Math.min(stab.right(), stab.left());
		float reachRight = Mth.clamp(stab.wall() / 45.0F, 0.0F, 1.0F), reachLeft = Mth.clamp(-stab.wall() / 45.0F, 0.0F, 1.0F);
		arm(h.rightArm, stab.right(), Mth.PI + ARM_IN * both - ARM_REACH * reachRight, blade, FREE_OUT, e);
		arm(h.leftArm, stab.left(), -(Mth.PI + ARM_IN * both - ARM_REACH * reachLeft), blade, -FREE_OUT, e);
		set(h.rightLeg, LEG_FORWARD, 0.0F, LEG_OUT, e);
		set(h.leftLeg, LEG_FORWARD * 0.6F, 0.0F, -LEG_OUT, e);
		// the head turns the rest of the way to the look
		h.head.yRot = Mth.lerp(e, h.head.yRot, Mth.clamp(h.head.yRot + stab.turn() * Mth.DEG_TO_RAD, -HEAD_TURN_MAX, HEAD_TURN_MAX));
	}

	/** Right before the model is drawn: the knees soft. */
	public static void bendLimbs(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h) || living.deathTime > 0.0F) {
			return;
		}
		Stab stab = living.getData(KEY);
		if (stab == null) {
			return;
		}
		com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, KNEE * stab.in());
		com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, KNEE * 0.8F * stab.in());
	}

	/** An arm on the hilt ({@code hold} 1) or free ({@code hold} 0): up at {@code upZ} with the blade turned {@code blade}, or out at {@code freeZ}. */
	private static void arm(ModelPart arm, float hold, float upZ, float blade, float freeZ, float e) {
		float x = Mth.lerp(hold, FREE_FORWARD, -ARM_LEAN);
		float y = hold * blade;
		float z = Mth.lerp(hold, freeZ, upZ);
		set(arm, x, y, z, e);
	}

	private static void set(ModelPart part, float x, float y, float z, float e) {
		part.xRot = Mth.lerp(e, part.xRot, x);
		part.yRot = Mth.lerp(e, part.yRot, y);
		part.zRot = Mth.lerp(e, part.zRot, z);
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}
}
