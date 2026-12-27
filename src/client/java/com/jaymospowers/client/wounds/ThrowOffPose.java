package com.jaymospowers.client.wounds;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.finisher.ExecutionLock;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Andy (2026-12-17): "there should be a readable animation when players or npcs throw off an execution". The one who threw
 * it off ({@link ExecutionLock#THREW_OFF}) shows it for {@link #TICKS}: a person lying there (a downed player in
 * {@code CrawlPose}, a downed person in {@code DownedPose}) draws both knees up to the chest and drives both feet into the
 * executioner (from the belly, both heels kicked back up into them); a body without legs that bend that way (a machine)
 * shoves up and out with both arms; an animal heaves with its own legs ({@code DownedPose}); one taken on its feet
 * ({@code VictimPose}) shoves back off them.
 */
public final class ThrowOffPose {
	/** How long it shows (ticks): the knees or arms drawn in, the snap out, then held a moment and let back. */
	public static final float TICKS = 18.0F, CHAMBER = 5.0F, SNAP = 2.0F, HOLD = 4.0F;
	/** On the back: the knees drawn to the chest, and the feet driven up and out at them (radians, legs pitched forward). */
	static final float BACK_CHAMBER = -1.6F, BACK_OUT = -0.75F, LEGS_SPREAD = 0.08F;
	/** On the belly: the heels drawn up behind, and kicked back up into them (radians). */
	static final float BELLY_CHAMBER = 1.5F, BELLY_OUT = 0.55F;
	/** The shove: the arms bent in to the chest, then thrust straight out (radians), and how far apart. */
	static final float SHOVE_CHAMBER = -0.8F, SHOVE_OUT = -1.75F, SHOVE_IN = 0.2F;
	/** The head lifted to see it land, on the back (radians). */
	static final float HEAD_UP = 0.8F;

	/** Ticks since this body threw off an execution, this frame; put on the render state while it shows. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:threw_off");

	private ThrowOffPose() {
	}

	/** Ticks since {@code entity} threw off an execution, or -1 once it's over (or it never did). */
	public static float since(Entity entity, float partialTicks) {
		Long at = entity.getAttached(ExecutionLock.THREW_OFF);
		if (at == null) {
			return -1.0F;
		}
		float t = entity.level().getGameTime() - at + partialTicks;
		return t < 0.0F || t >= TICKS ? -1.0F : t;
	}

	/** {@link #since}, or null when it isn't showing, for a render state. */
	public static Float of(Entity entity, float partialTicks) {
		float t = since(entity, partialTicks);
		return t < 0.0F ? null : t;
	}

	/** How far out the limbs are at {@code t}: drawn in (negative, toward -1) through the chamber, out (1) after the snap. */
	static float stroke(float t) {
		if (t < CHAMBER) {
			return -PoseBlend.smooth(t / CHAMBER);
		}
		if (t < CHAMBER + SNAP) {
			return Mth.lerp((t - CHAMBER) / SNAP, -1.0F, 1.0F);
		}
		if (t < CHAMBER + SNAP + HOLD) {
			return 1.0F;
		}
		return 1.0F - PoseBlend.smooth((t - CHAMBER - SNAP - HOLD) / (TICKS - CHAMBER - SNAP - HOLD));
	}

	/** How much of it shows at {@code t}: in quickly, out over the last few ticks. */
	static float weight(float t) {
		return Mth.clamp(t / 2.0F, 0.0F, 1.0F) * Mth.clamp((TICKS - t) / 4.0F, 0.0F, 1.0F);
	}

	/** Lying ({@code onBack}, or on the belly): both feet driven into them, over how the body lies. */
	public static void kick(PoseBlend.Frame f, float t, boolean onBack) {
		float s = stroke(t), w = weight(t);
		float chamber = onBack ? BACK_CHAMBER : BELLY_CHAMBER, out = onBack ? BACK_OUT : BELLY_OUT;
		float leg = s < 0.0F ? Mth.lerp(-s, 0.0F, chamber) : Mth.lerp(s, chamber, out);
		if (s >= 0.0F && t >= CHAMBER + SNAP + HOLD) {
			// (let back down from the kick, not back through the chamber)
			leg = out * s;
		}
		f.mix(PoseBlend.RIGHT_LEG, leg, 0.0F, LEGS_SPREAD, w);
		f.mix(PoseBlend.LEFT_LEG, leg, 0.0F, -LEGS_SPREAD, w);
		if (onBack) {
			// propped on the elbows, the head up to see it land
			f.mix(PoseBlend.HEAD, HEAD_UP, 0.0F, 0.0F, w);
			f.mix(PoseBlend.RIGHT_ARM, 0.3F, 0.0F, 0.35F, w);
			f.mix(PoseBlend.LEFT_ARM, 0.3F, 0.0F, -0.35F, w);
		}
	}

	/** Both arms shoved out at them (up off the chest on the back; down against the ground on the belly). */
	public static void shove(PoseBlend.Frame f, float t, boolean onBack) {
		float s = stroke(t), w = weight(t);
		float arm = s < 0.0F ? Mth.lerp(-s, 0.0F, SHOVE_CHAMBER) : Mth.lerp(s, SHOVE_CHAMBER, SHOVE_OUT);
		if (s >= 0.0F && t >= CHAMBER + SNAP + HOLD) {
			arm = SHOVE_OUT * s;
		}
		if (!onBack) {
			// (on the belly the push is down into the ground, heaving the back up into them)
			arm = -arm * 0.6F;
		}
		f.mix(PoseBlend.RIGHT_ARM, arm, -SHOVE_IN, 0.05F, w);
		f.mix(PoseBlend.LEFT_ARM, arm, SHOVE_IN, -0.05F, w);
		if (onBack) {
			f.mix(PoseBlend.HEAD, HEAD_UP * 0.6F, 0.0F, 0.0F, w);
		}
	}

	/** An animal's heave with its own legs: how hard they churn (a walk speed, 0 when it isn't showing). */
	public static float heave(float t) {
		return t < 0.0F ? 0.0F : 1.4F * weight(t);
	}
}
