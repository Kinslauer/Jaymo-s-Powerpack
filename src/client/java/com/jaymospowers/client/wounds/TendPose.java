package com.jaymospowers.client.wounds;

import com.jaymospowers.client.KneelLegs;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tending;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * (0.15.99) A player treating someone ({@link Tending}), drawn for everyone: they drop onto one knee (the left), right
 * foot planted, and lean in with both hands at the wound, working at it. Over someone lying down (downed, or anything
 * short) they bend well forward and reach down; over someone standing they kneel upright and reach ahead. When the work
 * ends they get back up.
 */
public final class TendPose {
	/** Down onto the knee, and back up (ticks). */
	static final float KNEEL_IN = 7.0F, GET_UP = 8.0F;
	/** How far the body sinks onto the knee (blocks); the hips over the feet standing (blocks). */
	static final float HIP = 0.75F;
	/** The lean forward from the hips (degrees): over someone lying down, and over someone standing. */
	static final float LEAN_LOW = 32.0F, LEAN_HIGH = 6.0F;
	/** The arms' swing forward, relative to the leaning body (radians): reaching down, and reaching ahead. */
	static final float REACH_LOW = -0.45F, REACH_HIGH = -1.3F;
	/** Hands at work: how fast (radians a tick) and how far (radians) they move in turn. */
	static final float WORK_RATE = 0.45F, WORK_AMOUNT = 0.14F;
	/** Under this height (blocks) the one they treat counts as lying down. */
	static final float LOW_HEIGHT = 1.0F;

	/**
	 * (0.21.28) Drinking from the ground ({@link Tending#GROUND_DRINK}): the lean (degrees; leaning this far from knees
	 * one thigh down puts the shoulders an arm's length up, so the hands rest flat on the ground), the head bowed
	 * (radians), and the bob of each gulp (how fast, radians a tick; how far, radians).
	 */
	static final float LEAN_DRINK = 58.0F, HEAD_DRINK = 0.9F, GULP_RATE = 0.32F, GULP = 0.12F;

	/**
	 * {@code down}: 0 standing to 1 on the knee; {@code low}: 0 reaching ahead to 1 reaching down; {@code time}: ticks;
	 * {@code drink}: (0.21.28) down at the ground drinking, not tending; {@code knees}: on both knees (a revive).
	 */
	public record Tend(float down, float low, float time, boolean drink, boolean knees) {
		Tend(float down, float low, float time, boolean drink) {
			this(down, low, time, drink, false);
		}

		Tend(float down, float low, float time) {
			this(down, low, time, false, false);
		}
	}

	public static final RenderStateDataKey<Tend> KEY = RenderStateDataKey.create(() -> "jaymospowers:tending");

	/** Each healer's last pose (to get up from) and when the work ended (game time, or -1). */
	private static final class Track {
		float down;
		float low;
		float releasedAt = -1.0F;
		float releasedDown;
		boolean drink, knees;
	}

	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();

	private TendPose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(com.jaymospowers.client.compat.TakeASeatPoses.KNEELING, com.jaymospowers.client.compat.TakeASeatPoses.kneeling(entity) ? Boolean.TRUE : null);
		Tending.Tend tend = entity.getAttached(Tending.TEND);
		Track track = TRACKS.get(entity.getId());
		if (tend == null && track == null) {
			state.setData(KEY, null);
			return;
		}
		float now = entity.level().getGameTime() + partialTicks;
		if (tend != null) {
			if (track == null) {
				track = new Track();
				TRACKS.put(entity.getId(), track);
			}
			track.releasedAt = -1.0F;
			track.down = smooth((now - tend.since()) / KNEEL_IN);
			track.drink = tend.target() == Tending.GROUND_DRINK;
			track.knees = tend.knees() && !track.drink;
			// (a revive begun sneaking: down on the knees, not hunched in a sneak over them)
			state.isCrouching = false;
			if (track.drink) {
				track.low = 1.0F;
				state.setData(KEY, new Tend(track.down, 1.0F, now, true));
				return;
			}
			Entity target = entity.level().getEntity(tend.target());
			float low = target instanceof LivingEntity body && (Downed.isDowned(body) || body.getBbHeight() < LOW_HEIGHT) ? 1.0F : 0.0F;
			track.low = Mth.lerp(0.2F, track.low, low);
			state.setData(KEY, new Tend(track.down, track.low, now, false, track.knees));
			return;
		}
		// done: back up, from however far down they were
		if (track.releasedAt < 0.0F) {
			track.releasedAt = now;
			track.releasedDown = track.down;
		}
		float up = (now - track.releasedAt) / GET_UP;
		if (up >= 1.0F || entity.isRemoved()) {
			TRACKS.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		track.down = track.releasedDown * (1.0F - smooth(up));
		state.setData(KEY, new Tend(track.down, track.low, now, track.drink, track.knees));
	}

	/** After the body faces its way: sunk onto the knee, leaning in from the hips. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Tend tend = state.getData(KEY);
		if (tend == null || state.deathTime > 0.0F || com.jaymospowers.client.compat.TakeASeatPoses.kneeling(state)) {
			// (Take a Seat's kneel lowers and holds the body itself)
			return;
		}
		poseStack.translate(0.0F, -(tend.drink() || tend.knees() ? KneelLegs.sink(tend.down(), KneelLegs.DOWN_THIGH, KneelLegs.DOWN_KNEE, KneelLegs.DOWN_THIGH, KneelLegs.DOWN_KNEE)
			: KneelLegs.sink(tend.down(), KneelLegs.UP_THIGH, KneelLegs.UP_KNEE, KneelLegs.DOWN_THIGH, KneelLegs.DOWN_KNEE)), 0.0F);
		poseStack.translate(0.0F, HIP, 0.0F);
		poseStack.rotate(Axis.XP.rotationDegrees(-lean(tend) * tend.down()));
		poseStack.translate(0.0F, -HIP, 0.0F);
	}

	/** After the model animates: right foot planted, left knee down, both hands reaching in and working. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Tend tend = state.getData(KEY);
		if (tend == null) {
			return;
		}
		float k = Mth.clamp(tend.down(), 0.0F, 1.0F);
		boolean theirs = com.jaymospowers.client.compat.TakeASeatPoses.kneeling(state);
		// (Take a Seat's kneel has the body upright, so no lean under the hands)
		float pitch = theirs ? 0.0F : lean(tend) * Mth.DEG_TO_RAD;
		if (!theirs) {
			blend(h.body, 0.0F, 0.0F, 0.0F, k);
		}
		if (tend.drink()) {
			// (0.21.28) on hands and knees: both thighs straight down, both shins flat behind (KneelLegs), hands planted
			// straight down to the ground either side, head down at it, bobbing with each gulp
			blend(h.rightLeg, KneelLegs.DOWN_THIGH - pitch, 0.06F, 0.0F, k);
			blend(h.leftLeg, KneelLegs.DOWN_THIGH - pitch, -0.06F, 0.0F, k);
			KneelLegs.want(state, KneelLegs.DOWN_KNEE * k, KneelLegs.DOWN_KNEE * k);
			float gulp = Mth.sin(tend.time() * GULP_RATE) * GULP;
			blend(h.rightArm, -pitch, -0.1F, 0.12F, k);
			blend(h.leftArm, -pitch, 0.1F, -0.12F, k);
			blend(h.head, HEAD_DRINK + gulp, 0.0F, 0.0F, k);
			return;
		}
		if (tend.knees() && !theirs) {
			// (Andy, 2026-11-20: "the revive needs to be on knees") a revive: both knees on the ground beside them, shins flat
			// behind (KneelLegs), as the drink's legs are
			blend(h.rightLeg, KneelLegs.DOWN_THIGH - pitch, 0.08F, 0.0F, k);
			blend(h.leftLeg, KneelLegs.DOWN_THIGH - pitch, -0.08F, 0.0F, k);
			KneelLegs.want(state, KneelLegs.DOWN_KNEE * k, KneelLegs.DOWN_KNEE * k);
		} else if (!theirs) {
			// the legs as the world sees them, so they stay planted under the lean: (0.21.28) the right foot planted, the
			// thigh level and the shin straight down, the left knee on the ground with the shin flat behind (KneelLegs)
			blend(h.rightLeg, KneelLegs.UP_THIGH - pitch, 0.1F, 0.0F, k);
			blend(h.leftLeg, KneelLegs.DOWN_THIGH - pitch, -0.1F, 0.0F, k);
			KneelLegs.want(state, KneelLegs.UP_KNEE * k, KneelLegs.DOWN_KNEE * k);
		}
		float reach = Mth.lerp(tend.low(), REACH_HIGH, REACH_LOW);
		float work = Mth.sin(tend.time() * WORK_RATE) * WORK_AMOUNT;
		// hands together at the wound, one then the other
		blend(h.rightArm, reach + work, -0.3F, 0.05F, k);
		blend(h.leftArm, reach - work, 0.3F, -0.05F, k);
	}

	private static float lean(Tend tend) {
		if (tend.drink()) {
			return LEAN_DRINK;
		}
		return Mth.lerp(tend.low(), LEAN_HIGH, LEAN_LOW);
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static void blend(ModelPart part, float x, float y, float z, float k) {
		part.xRot = Mth.lerp(k, part.xRot, x);
		part.yRot = Mth.lerp(k, part.yRot, y);
		part.zRot = Mth.lerp(k, part.zRot, z);
	}
}
