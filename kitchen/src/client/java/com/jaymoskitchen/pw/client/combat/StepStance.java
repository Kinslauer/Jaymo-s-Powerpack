package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.client.ragdoll.BalanceDraw;
import com.jaymoskitchen.client.ragdoll.RagdollPose;
import com.jaymoskitchen.client.ragdoll.RisePose;
import com.jaymoskitchen.pw.client.KneeBend;
import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.PosedCopy;
import com.jaymoskitchen.pw.client.WornFolds;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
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
	/**
	 * What was done to the right leg and the left: for each how far it's moved, how it's turned (a quaternion), and how far its knee is folded in all.
	 * {@code legs}: a bit for each that was. (One of these a body a frame: what it's told with is kept on the state, which others may keep.)
	 */
	record Laid(int legs, float[] of) {
		static final int EACH = 8, TURN = 3, FOLD = 7;

		boolean has(int leg) {
			return (this.legs & 1 << leg) != 0;
		}
	}

	/** One body: its legs out of the steps about it, and its feet. */
	static final class Track {
		final StepClear.Track steps = new StepClear.Track();
		final FootHold.Track feet = new FootHold.Track();
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:step_stance");
	private static final int MOST = 1024, LEGS = 4;
	/** Further away than this its feet are left as they are (blocks). */
	private static final float FAR = 48.0F;
	/** Leaning further than this (the cosine) it isn't standing on its feet; and no ground anywhere near (pixels). */
	private static final float UPRIGHT = 0.8F, NO_GROUND = 1000.0F;
	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	// (worked on by the render thread, for every body it draws)
	private static final Quaternionf UPRIGHTED = new Quaternionf(), TILTED = new Quaternionf(), WAS = new Quaternionf(), TURN = new Quaternionf(), LAY = new Quaternionf();
	private static final Matrix4f PLACE = new Matrix4f();
	private static final Vector3f AT = new Vector3f();
	private static final float[] DONE = new float[2 * Laid.EACH];
	private static final FootHold FEET = new FootHold();
	/** How far each knee is folded in the pose, and how far its foot is lifted for a step of the pose's own (pixels). */
	static final float[] BENDS = new float[2], UP = new float[2];
	/** Each knee's fold in a pose that isn't a fight's: {@link com.jaymoskitchen.pw.client.DrawnPoses#legs}. */
	private static final float[] OTHERS = new float[6];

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
		Track both = TRACKS.get(id.intValue());
		if (both == null) {
			TRACKS.put(id.intValue(), both = new Track());
		}
		StepClear.Track track = both.steps;
		boolean within = within(poseStack);
		StepClear.Near near = within ? StepClear.near(track, state, poseStack, camera) : null;
		float passed = state.ageInTicks - track.seen;
		track.seen = state.ageInTicks;
		if (state.getData(RagdollPose.KEY) != null || state.getData(RisePose.KEY) != null) {
			// (its feet are where those have them, and not where it stood)
			both.feet.leave();
			track.in[0] = track.in[1] = 0.0F;
			return;
		}
		// (the cheap questions first: what has the body is looked for through every pose there is)
		// (and one whose walk puts its own feet down has them held by that: both at once, and the walk would let go of them)
		boolean walks = BalanceDraw.walks(state);
		boolean may = !walks && within && near == null && model instanceof HumanoidModel<?> && state instanceof HumanoidRenderState
			&& (both.feet.slows(state.walkAnimationSpeed) || both.feet.holds()) && fights(state);
		both.feet.sets = !may && state.getData(com.jaymoskitchen.pw.client.finisher.FinisherPose.KEY) != null;
		boolean stands = FootHold.stands(both.feet, may, state.walkAnimationSpeed, state.x, state.z, state.ageInTicks);
		Vector4f ground = stands || both.feet.setsOff() ? StepClear.floor(track, state, poseStack, camera) : null;
		stands &= ground != null && ground.y > UPRIGHT;
		// (feet that were held are let go over a few ticks)
		boolean holds = !walks && (stands || both.feet.holds() && model instanceof HumanoidModel<?> && state instanceof HumanoidRenderState) && camera.pos != null;
		boolean folds = holds && !WornFolds.stiffLegs((HumanoidRenderState) state);
		if (!holds) {
			both.feet.leave();
			if (near == null) {
				track.in[0] = track.in[1] = 0.0F;
				return;
			}
		}
		// (let go for a dodge, a run or a climb: the knees are that pose's from the first, or this fold kept it from having them)
		boolean others = !stands && model instanceof HumanoidModel<?> && state.getData(BashPose.KEY) == null
			&& state.getData(com.jaymoskitchen.pw.client.finisher.FinisherPose.KEY) == null;
		if (others) {
			com.jaymoskitchen.pw.client.DrawnPoses.legs((HumanoidModel<?>) model, state, OTHERS);
		}
		for (int i = 0; i < 2; i++) {
			BENDS[i] = !others ? BashPose.knee(state, i == 0) : OTHERS[3 * i + 2] == 0.0F ? OTHERS[3 * i] : 0.0F;
			UP[i] = BashPose.lifted(state, i == 0);
		}
		Laid laid = legs(both, near, parts, ground, poseStack.last().pose(), holds ? camera.pos.x : 0.0, holds ? camera.pos.z : 0.0, holds, stands, folds, state.ageInTicks, passed);
		if (holds && stands && !(state instanceof AvatarRenderState)) {
			BalanceDraw.stood(id, 0, both.feet.x(0), both.feet.z(0));
			BalanceDraw.stood(id, 1, both.feet.x(1), both.feet.z(1));
		}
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
		Quaternionf upright = holds && ground != null ? UPRIGHTED.rotationTo(ground.x, ground.y, ground.z, 0.0F, 1.0F, 0.0F) : UPRIGHTED.identity();
		Quaternionf tilted = TILTED.set(upright).conjugate();
		Matrix4f place = holds ? PLACE.set(pose).rotate(tilted) : null;
		float since = holds ? FootHold.start(both.feet, now) : 0.0F;
		int done = 0;
		for (int i = 0; i < 2; i++) {
			ModelPart leg = parts[LEGS + i];
			Vector3f at = AT.set(leg.x, leg.y, leg.z);
			float bend = BENDS[i], fold = bend;
			Quaternionf was = TrunkLean.read(leg, WAS), turn = TURN.set(was);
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
				done |= 1 << i;
				at.sub(leg.x, leg.y, leg.z);
				turn.mul(was.conjugate());
				int of = i * Laid.EACH;
				DONE[of] = at.x;
				DONE[of + 1] = at.y;
				DONE[of + 2] = at.z;
				DONE[of + Laid.TURN] = turn.x;
				DONE[of + Laid.TURN + 1] = turn.y;
				DONE[of + Laid.TURN + 2] = turn.z;
				DONE[of + Laid.TURN + 3] = turn.w;
				DONE[of + Laid.FOLD] = fold;
			}
		}
		return done == 0 ? null : new Laid(done, DONE.clone());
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
				if (laid.has(i)) {
					KneeBend.bend(i == 0 ? person.rightLeg : person.leftLeg, laid.of[i * Laid.EACH + Laid.FOLD]);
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
			if (!laid.has(i)) {
				continue;
			}
			ModelPart leg = parts[LEGS + i];
			float[] by = laid.of;
			int of = i * Laid.EACH, turn = of + Laid.TURN;
			leg.x += by[of];
			leg.y += by[of + 1];
			leg.z += by[of + 2];
			TrunkLean.turn(leg, LAY.set(by[turn], by[turn + 1], by[turn + 2], by[turn + 3]).mul(TrunkLean.read(leg, WAS)));
		}
	}
}
