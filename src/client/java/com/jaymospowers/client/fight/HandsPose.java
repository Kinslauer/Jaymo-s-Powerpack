package com.jaymospowers.client.fight;

import com.google.common.collect.MapMaker;
import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.mortal.gravitas.Hands;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Draws what a Solmeri's hands are at ({@link Hands}) over the body, through the same rig as the {@link ChargedPunchPose}: each
 * thing they do is a place for both fists, the torso and the legs to go to, and the body eases there from wherever it was, so one
 * runs into the next without a clip for every pair. Costs one look for the attachment on a body with none.
 */
public final class HandsPose {
	/** A place to go to: every channel of {@link BodyClips} (bare fists; those {@link #place} doesn't name are nothing), the front and back leg and the body's lift. */
	private record Place(float[] pose, float[] legs) {
	}

	private static Place place(float twist, float lean, float yaw, float lift, float reach, float offYaw, float offLift, float offReach, float elbows, float headPitch,
		float front, float back, float hop) {
		float[] pose = {0, twist, lean, yaw, lift, reach, offYaw, offLift, offReach, (front - back) * 0.3F, elbows, 0, 0, headPitch};
		return new Place(java.util.Arrays.copyOf(pose, BodyClips.CHANNELS), new float[] {front, back, hop});
	}

	/** Bent to the ground with both hands in it; it over the head; and flung. Yours in first person are further out, so you see them when you look up. */
	private static final Place DOWN = place(0, 40, 4, -58, 9.6F, 4, -58, 9.6F, 0.5F, 8, 28, -30, 0),
		OVERHEAD = place(0, -8, 8, 78, 9.7F, 8, 78, 9.7F, 0.5F, -6, 14, -16, 0), OWN_OVERHEAD = place(0, 0, 16, 50, 9.2F, 16, 50, 9.2F, 0.5F, 0, 14, -16, 0),
		FLUNG = place(0, 32, -6, 0, 9.8F, -6, 0, 9.8F, 0.5F, 6, 32, -36, 0);
	/** By the throat: held out, the other hand drawn back and driven in, flung away, ridden down, dragged; and hanging there, both hands at it. */
	private static final Place NECK = place(-16, 4, -4, 25, 9.9F, 20, -52, 8, 0.5F, 0, 12, -14, 0),
		COCKED = place(-34, 2, -2, 25, 9.9F, 118, 4, 6.4F, 0.15F, 2, 16, -18, 0), DRIVEN = place(16, 8, -10, 22, 9.4F, -16, 12, 9.9F, 0.5F, 4, 22, -26, 0),
		CAST = place(-44, 20, -24, 2, 9.9F, 36, -40, 8, 0.5F, 4, 28, -34, 0), RIDDEN = place(-12, 34, 0, -58, 9.9F, 44, 8, 8, 0.5F, -14, -22, -34, 0),
		DRAGGED = place(-18, 24, 8, -54, 9.9F, 52, -18, 8, 0.5F, -8, -16, -30, 0), CHOKED = place(0, -8, -38, 38, 5.4F, -38, 38, 5.4F, 0.5F, -14, 4, -8, 0);
	/** When the other hand comes in, and how hard the one held kicks (degrees) and how fast. */
	private static final float COCKS = 3.0F, KICKS = 24.0F, KICK_BEAT = 0.85F;
	/** How long the hands stay down for it (ticks), and how quickly the body goes to a place and lets go of it (shares a tick). */
	private static final float DIG = 4.0F, SWIFT = 0.75F, STEADY = 0.38F, LET_GO = 0.3F;

	private static final class Seen {
		final float[] pose = new float[BodyClips.CHANNELS], legs = new float[3];
		float weight, at = Float.NaN, began;
		Hands hands;
	}

	private static final Map<LivingEntity, Seen> SEEN = new MapMaker().weakKeys().makeMap();

	private HandsPose() {
	}

	/** Once a frame for each body drawn, after its fight pose. */
	public static void extract(LivingEntity entity, HumanoidRenderState state, float partial) {
		Hands hands = entity.getAttached(Hands.HANDS);
		Seen seen = SEEN.isEmpty() ? null : SEEN.get(entity);
		if (hands == null && seen == null) {
			return;
		}
		float tick = entity.tickCount + partial;
		boolean own = entity == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		if (seen == null) {
			seen = new Seen();
			SEEN.put(entity, seen);
		}
		float dt = Float.isNaN(seen.at) || tick < seen.at ? 0.0F : Math.min(tick - seen.at, 10.0F);
		seen.at = tick;
		if (hands != null) {
			if (!hands.equals(seen.hands)) {
				seen.began = tick;
				seen.hands = hands;
			}
			Place to = where(hands.doing(), tick - seen.began, own);
			float rate = hands.doing() == Hands.HURL || hands.doing() == Hands.NECK_PUNCH || hands.doing() == Hands.NECK_THROW ? SWIFT : STEADY;
			// (nothing showing yet: it starts there, and only the weight eases)
			float go = seen.weight <= 0.0F ? 1.0F : 1.0F - (float)Math.pow(1.0F - rate, dt);
			ease(seen.pose, to.pose(), go);
			ease(seen.legs, to.legs(), go);
			seen.weight = Math.min(1.0F, seen.weight + dt * 0.3F + (dt == 0.0F ? 0.02F : 0.0F));
		} else {
			seen.hands = null;
			seen.weight -= dt * LET_GO;
			if (seen.weight <= 0.0F) {
				SEEN.remove(entity);
				return;
			}
		}
		if (state.isVisuallySwimming || state.isFallFlying || state.deathTime > 0.0F || state.pose != Pose.STANDING && state.pose != Pose.CROUCHING) {
			return;
		}
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		SwingPose.Posed posed = new SwingPose.Posed(seen.pose.clone(), state.mainArm == HumanoidArm.RIGHT ? 1 : -1, slim, state.yRot, state.xRot, Grip.FISTS, false, false);
		posed.weight = seen.weight * seen.weight * (3.0F - 2.0F * seen.weight);
		posed.legs = seen.legs.clone();
		posed.pinned = true;
		if (hands != null && hands.doing() == Hands.CHOKED) {
			float kick = Mth.sin(tick * KICK_BEAT) * KICKS;
			posed.legs[0] += kick;
			posed.legs[1] -= kick;
		}
		if (hands != null && hands.doing() == Hands.BOULDER) {
			// (arms go where the look does; under a weight they stay up, whatever you look at)
			float held = Mth.clamp((tick - seen.began - DIG) / (BlockCluster.LIFT - DIG), 0.0F, 1.0F), pitch = Mth.clamp(state.xRot, -55.0F, 55.0F) * held;
			posed.pose[BodyClips.REACH_LIFT] += pitch;
			posed.pose[BodyClips.OFF_LIFT] += pitch;
			posed.rig.ownGuard = held;
		}
		posed.ownView = own;
		posed.rig.ownView = own;
		posed.mainWeapon = false;
		posed.under = state.getData(SwingPose.KEY);
		state.setData(SwingPose.KEY, posed);
	}

	private static Place where(int doing, float since, boolean own) {
		return switch (doing) {
			case Hands.HURL -> FLUNG;
			case Hands.NECK -> NECK;
			case Hands.NECK_PUNCH -> since < COCKS ? COCKED : since < COCKS + 4.0F ? DRIVEN : NECK;
			case Hands.NECK_THROW -> CAST;
			case Hands.NECK_DIVE -> RIDDEN;
			case Hands.NECK_DRAG -> DRAGGED;
			case Hands.CHOKED -> CHOKED;
			default -> since < DIG ? DOWN : own ? OWN_OVERHEAD : OVERHEAD;
		};
	}

	private static void ease(float[] from, float[] to, float amount) {
		for (int i = 0; i < from.length; i++) {
			from[i] = Mth.lerp(amount, from[i], to[i]);
		}
	}
}
