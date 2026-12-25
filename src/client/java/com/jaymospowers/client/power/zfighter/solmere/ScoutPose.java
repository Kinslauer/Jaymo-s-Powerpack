package com.jaymospowers.client.power.zfighter.solmere;

import com.jaymospowers.core.Carry;
import com.jaymospowers.power.zfighter.solmere.SolmereScouts;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The Solmeri scouts in flight ({@link SolmereScouts#ALOFT}), as everyone sees them: laid along the way they go, by how fast they
 * go, one fist out ahead (the one with somebody over a shoulder keeps that arm where it holds them, {@code CarryPose}).
 */
public final class ScoutPose {
	/** Lies flat from this fast (blocks a tick), begins to from this. */
	private static final double FLAT_AT = 0.75, LEANS_FROM = 0.12;
	/** How quickly the lean, the climb and the turn follow (a tick). */
	private static final float LEAN = 0.16F, CLIMB = 0.3F, TURN = 0.3F;
	/** The body's turning point (blocks over the feet). */
	private static final float MIDDLE = 0.95F;
	/** The arm out ahead, the arm at the side, the head looking up the way (radians), the legs' slow flutter. */
	private static final float AHEAD = -2.95F, SIDE = 0.18F, LOOK = -1.0F, FLUTTER = 0.07F;

	/** {lean, climb (pitch, degrees)} this frame. */
	private static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymospowers:solmere_scout");
	/** Entity id: {last lean, lean, last pitch, pitch, last yaw, yaw}. */
	private static final Map<Integer, float[]> ALOFT = new HashMap<>();

	private ScoutPose() {
	}

	/** After everyone has moved this tick. */
	static void tick(@Nullable ClientLevel level) {
		if (level == null) {
			ALOFT.clear();
			return;
		}
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof LivingEntity mob && mob.hasAttached(SolmereScouts.ALOFT)) {
				step(mob, ALOFT.computeIfAbsent(mob.getId(), id -> new float[] {0.0F, 0.0F, 0.0F, 0.0F, mob.getYRot(), mob.getYRot()}));
			}
		}
		if (!ALOFT.isEmpty()) {
			ALOFT.keySet().removeIf(id -> !(level.getEntity(id) instanceof LivingEntity mob) || !mob.hasAttached(SolmereScouts.ALOFT));
		}
	}

	private static void step(LivingEntity mob, float[] f) {
		double x = mob.getX() - mob.xo, y = mob.getY() - mob.yo, z = mob.getZ() - mob.zo;
		double flat = Math.sqrt(x * x + z * z), speed = Math.sqrt(flat * flat + y * y);
		f[0] = f[1];
		f[2] = f[3];
		f[4] = f[5];
		float lean = (float)Mth.clamp((speed - LEANS_FROM) / (FLAT_AT - LEANS_FROM), 0.0, 1.0);
		f[1] += (lean - f[1]) * LEAN;
		if (speed > 0.03) {
			float pitch = (float)(-Math.asin(Mth.clamp(y / speed, -1.0, 1.0)) * Mth.RAD_TO_DEG);
			f[3] += (pitch - f[3]) * CLIMB;
			if (flat > speed * 0.15) {
				f[5] += Mth.wrapDegrees((float)(Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90.0F - f[5]) * TURN;
			}
		}
		mob.yBodyRotO = f[4];
		mob.yBodyRot = f[5];
		mob.yHeadRotO = f[4];
		mob.yHeadRot = f[5];
	}

	private static float @Nullable [] now(Entity e, float partial) {
		float[] f = ALOFT.get(e.getId());
		return f == null ? null : new float[] {Mth.lerp(partial, f[0], f[1]), Mth.lerp(partial, f[2], f[3])};
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partial) {
		float[] now = now(entity, partial);
		state.setData(KEY, now);
		if (now != null) {
			state.walkAnimationSpeed *= 1.0F - now[0];
			state.yRot = 0.0F;
			state.xRot *= 1.0F - now[0];
		}
	}

	/** From the living renderer's setupRotations: the whole body along the way. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		float[] now = state.getData(KEY);
		if (now != null) {
			tilt(now, poseStack);
		}
	}

	/** The same for whoever {@code carrier} has over a shoulder. */
	public static void tiltLike(Entity carrier, float partial, PoseStack poseStack) {
		float[] now = now(carrier, partial);
		if (now != null) {
			tilt(now, poseStack);
		}
	}

	private static void tilt(float[] now, PoseStack poseStack) {
		poseStack.translate(0.0F, MIDDLE, 0.0F);
		poseStack.rotateDegrees(Axis.XP, now[0] * (-90.0F - now[1]));
		poseStack.translate(0.0F, -MIDDLE, 0.0F);
	}

	/** After everything else has posed the parts. */
	public static void applyModel(HumanoidModel<?> h, LivingEntityRenderState state, boolean carries) {
		float[] now = state.getData(KEY);
		if (now == null || now[0] <= 0.001F) {
			return;
		}
		float t = now[0], wave = Mth.sin(state.ageInTicks * 0.35F) * FLUTTER;
		// (the load is on the right shoulder: that arm holds it, the other goes ahead)
		if (carries) {
			toward(h.leftArm, AHEAD, 0.1F, t);
		} else {
			toward(h.rightArm, AHEAD, -0.1F, t);
			toward(h.leftArm, SIDE, -0.12F, t);
		}
		toward(h.rightLeg, 0.08F + wave, 0.04F, t);
		toward(h.leftLeg, 0.08F - wave, -0.04F, t);
		toward(h.head, LOOK, 0.0F, t);
		h.hat.xRot = h.head.xRot;
		h.hat.yRot = h.head.yRot;
		h.hat.zRot = h.head.zRot;
	}

	private static void toward(ModelPart part, float x, float z, float t) {
		part.xRot = Mth.lerp(t, part.xRot, x);
		part.yRot = Mth.lerp(t, part.yRot, 0.0F);
		part.zRot = Mth.lerp(t, part.zRot, z);
	}

	/** Whether {@code carrier} is a scout with somebody to take home: whoever it is lies still, and doesn't fight it. */
	public static boolean gentle(LivingEntity carrier) {
		return carrier.hasAttached(SolmereScouts.ALOFT) && Carry.isCarrying(carrier);
	}
}
