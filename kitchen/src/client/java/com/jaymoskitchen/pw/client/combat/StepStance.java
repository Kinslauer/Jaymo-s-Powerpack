package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.KneeBend;
import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.PosedCopy;
import com.jaymoskitchen.pw.client.WornFolds;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * The very last of a fighter's poses: a leg of a wide stance that would stand in a stair, a block or a wall is drawn in under its
 * hip ({@link StepClear}). Worked out as the model is posed for its layers, where the body is known to stand, and laid on the same
 * way each time it's drawn. And a fighter who stands keeps each foot where it was put down, the knees giving for it ({@link FootHold}).
 */
public final class StepStance {
	/** What was done to the right leg and the left: moved, turned, and how far its knee is folded in all; null for a leg left alone. */
	record Laid(@Nullable Vector3f[] moved, @Nullable Quaternionf[] turned, float[] folded) {
	}

	/** One body: its legs out of the steps about it, and its feet. */
	static final class Track {
		final StepClear.Track steps = new StepClear.Track();
		final FootHold.Track feet = new FootHold.Track();
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:step_stance");
	private static final int MOST = 1024, LEGS = 4;
	/** Slower than this it stands (the walk's own measure); further away than this its feet are left as they are (blocks). */
	private static final float STANDS = 0.05F, FAR = 48.0F;
	/** Leaning further than this (the cosine) it isn't standing on its feet; and no ground anywhere near (pixels). */
	private static final float UPRIGHT = 0.8F, NO_GROUND = 1000.0F;
	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static final FootHold FEET = new FootHold();
	/** How far each knee is folded in the pose, and how far its foot is lifted for a step of the pose's own (pixels). */
	static final float[] BENDS = new float[2], UP = new float[2];

	private StepStance() {
	}

	public static void layers(Model<?> model, LivingEntityRenderState state, PoseStack poseStack, CameraRenderState camera) {
		state.setData(KEY, null);
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id) : state.getData(PoseTakeover.MOB_ID);
		ModelPart[] parts = id == null || state.deathTime > 0.0F || state.isBaby || state instanceof HumanoidRenderState person && person.isPassenger
			|| CombatAnimCompat.firstPersonPass(state) ? null : PoseEase.parts(model);
		if (parts == null) {
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		Track both = TRACKS.computeIfAbsent(id, i -> new Track());
		StepClear.Track track = both.steps;
		StepClear.Near near = StepClear.near(track, state, poseStack, camera);
		float passed = state.ageInTicks - track.seen;
		track.seen = state.ageInTicks;
		boolean fights = model instanceof HumanoidModel<?> && state instanceof HumanoidRenderState && fights(state), stands = fights && near == null
			&& state.walkAnimationSpeed < STANDS && within(poseStack);
		Vector4f ground = stands ? StepClear.floor(track, state, poseStack, camera) : null;
		stands &= ground != null && ground.y > UPRIGHT;
		// (feet that were held are let go over a few ticks)
		boolean holds = (stands || both.feet.holds() && model instanceof HumanoidModel<?> && state instanceof HumanoidRenderState) && camera.pos != null;
		boolean folds = holds && !WornFolds.stiffLegs((HumanoidRenderState) state);
		if (!holds) {
			both.feet.leave();
		}
		for (int i = 0; i < 2; i++) {
			BENDS[i] = BashPose.knee(state, i == 0);
			UP[i] = BashPose.lifted(state, i == 0);
		}
		Laid laid = legs(both, near, parts, ground, poseStack.last().pose(), holds ? camera.pos.x : 0.0, holds ? camera.pos.z : 0.0, holds, stands, folds, state.ageInTicks, passed);
		if (laid != null) {
			state.setData(KEY, laid);
			lay(laid, parts);
		}
	}

	/**
	 * Both legs of a frame, folded by {@link #BENDS} and lifted by {@link #UP} in their pose: kept out of {@code near}, and, if it {@code holds}
	 * them, their feet seen to. {@code ground}: {@link StepClear#floor}.
	 */
	static @Nullable Laid legs(Track both, StepClear.@Nullable Near near, ModelPart[] parts, @Nullable Vector4f ground, Matrix4f pose, double eyeX, double eyeZ, boolean holds,
		boolean stands, boolean folds, float now, float passed) {
		// (the trunk of a blow leans and the whole model with it: the feet are seen to in a model that doesn't)
		Quaternionf upright = holds && ground != null ? new Quaternionf().rotationTo(ground.x, ground.y, ground.z, 0.0F, 1.0F, 0.0F) : new Quaternionf();
		Quaternionf tilted = new Quaternionf(upright).conjugate();
		Matrix4f place = holds ? new Matrix4f(pose).rotate(tilted) : null;
		float since = holds ? FootHold.start(both.feet, now) : 0.0F;
		Laid laid = null;
		for (int i = 0; i < 2; i++) {
			ModelPart leg = parts[LEGS + i];
			Vector3f at = new Vector3f(leg.x, leg.y, leg.z);
			float bend = BENDS[i], fold = bend;
			Quaternionf was = TrunkLean.turn(leg), turn = new Quaternionf(was);
			boolean changed = StepClear.leg(both.steps, i, near, at, turn, bend, passed);
			if (holds) {
				upright.transform(at);
				turn.premul(upright);
				if (FEET.leg(both.feet, i, at, turn, bend, ground == null ? NO_GROUND : ground.w, place, eyeX, eyeZ, stands, folds,
					UP[i], since)) {
					changed = true;
					fold = FEET.fold[i];
				}
				tilted.transform(at);
				turn.premul(tilted);
			}
			if (changed) {
				if (laid == null) {
					laid = new Laid(new Vector3f[2], new Quaternionf[2], new float[2]);
				}
				laid.moved[i] = at.sub(leg.x, leg.y, leg.z);
				laid.turned[i] = turn.mul(was.conjugate());
				laid.folded[i] = fold;
			}
		}
		return laid;
	}

	/** Whether the poses of a fight have this body, and no other pose its legs. */
	private static boolean fights(LivingEntityRenderState state) {
		if (state.getData(BashPose.KEY) != null) {
			return true;
		}
		return (Boolean.TRUE.equals(state.getData(FieryCombatClient.SHOWN)) || state.getData(ParryPose.KEY) != null || ArmedPose.on(state))
			&& !(state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state));
	}

	/** Near enough for its feet to be seen. */
	private static boolean within(PoseStack poseStack) {
		Matrix4f at = poseStack.last().pose();
		return at.m30() * at.m30() + at.m31() * at.m31() + at.m32() * at.m32() < FAR * FAR;
	}

	/** The last thing before the model is drawn: the knees under it all (before any other fold, which then leaves them). */
	public static void fold(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof LivingEntityRenderState state ? state.getData(KEY) : null;
		if (laid != null && model instanceof HumanoidModel<?> person && !PosedCopy.of(person)) {
			for (int i = 0; i < 2; i++) {
				if (laid.moved[i] != null) {
					KneeBend.bend(i == 0 ? person.rightLeg : person.leftLeg, laid.folded[i]);
				}
			}
		}
	}

	public static void draw(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof LivingEntityRenderState state ? state.getData(KEY) : null;
		ModelPart[] parts = laid == null ? null : PoseEase.parts(model);
		if (parts != null) {
			lay(laid, parts);
		}
	}

	private static void lay(Laid laid, ModelPart[] parts) {
		for (int i = 0; i < 2; i++) {
			Vector3f moved = laid.moved[i];
			if (moved == null) {
				continue;
			}
			ModelPart leg = parts[LEGS + i];
			leg.x += moved.x;
			leg.y += moved.y;
			leg.z += moved.z;
			TrunkLean.turn(leg, new Quaternionf(laid.turned[i]).mul(TrunkLean.turn(leg)));
		}
	}
}
