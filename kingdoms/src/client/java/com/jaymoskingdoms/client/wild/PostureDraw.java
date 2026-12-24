package com.jaymoskingdoms.client.wild;

import com.jaymoskingdoms.wild.Postures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * A beast's posture ({@link Postures}), drawn by turning its whole body: over on its side, swaying, spinning along its
 * length, bearing down on what it holds, or rearing. Any mod's animal drawn by the game's own living renderer can be turned.
 */
public final class PostureDraw {
	/** What it's doing, and for how long (ticks). */
	record Drawn(Postures.Kind kind, float age) {
	}

	static final RenderStateDataKey<Drawn> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:beast_posture");
	/** Degrees: lying down, how far it sways, how far it bears down and rears. */
	private static final float OVER = 84.0F, SWAY = 11.0F, BEAR_DOWN = 14.0F, REAR = 34.0F;

	private PostureDraw() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Postures.Posture p = entity.getAttached(Postures.POSTURE);
		state.setData(KEY, p == null || p.kind() == Postures.Kind.STILL ? null
			: new Drawn(p.kind(), Math.max(0.0F, entity.level().getGameTime() - p.since() + partialTicks)));
	}

	public static void rotate(LivingEntityRenderState state, PoseStack pose, float entityScale) {
		Drawn d = state.getData(KEY);
		if (d == null || state.deathTime > 0.0F) {
			return;
		}
		float scale = Math.max(entityScale, 0.01F), wide = state.boundingBoxWidth / scale, high = state.boundingBoxHeight / scale;
		switch (d.kind) {
			case DOWN -> lie(pose, ease(d.age / Postures.FALL), d.age, wide, high);
			case RISE -> lie(pose, 1.0F - ease(d.age / Postures.RISE), d.age, wide, high);
			case SWAY -> {
				float in = Math.min(1.0F, d.age / 20.0F);
				pose.rotate(Axis.YP.rotationDegrees(Mth.sin(d.age * 0.07F) * SWAY * in));
				pose.rotate(Axis.ZP.rotationDegrees(Mth.sin(d.age * 0.14F) * SWAY * in));
			}
			case SPIN -> {
				pose.translate(0.0F, high * 0.5F, 0.0F);
				pose.rotate(Axis.ZP.rotationDegrees(d.age / Postures.TURN * 360.0F));
				pose.translate(0.0F, -high * 0.5F, 0.0F);
			}
			case PIN -> pitch(pose, -BEAR_DOWN * Math.min(1.0F, d.age / 5.0F) - Mth.sin(d.age * 0.9F) * 3.0F, wide);
			case REAR -> {
				float up = d.age < Postures.REAR_DOWN - 3 ? ease(d.age / (Postures.REAR_DOWN - 3)) : 1.0F - Mth.clamp((d.age - Postures.REAR_DOWN + 3) / 3.0F, 0.0F, 1.0F);
				pitch(pose, REAR * up, wide);
			}
			default -> {
			}
		}
	}

	private static float ease(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/** Over on its side by {@code by} (0 to 1), kept where it stood and clear of the ground, breathing. */
	private static void lie(PoseStack pose, float by, float age, float wide, float high) {
		float a = OVER * by, rad = a * Mth.DEG_TO_RAD, s = Mth.sin(rad);
		float breath = 1.0F + Mth.sin(age * 0.08F) * 0.025F * by;
		pose.translate(high * 0.5F * s, wide * 0.3F * s, 0.0F);
		pose.rotate(Axis.ZP.rotationDegrees(a));
		pose.scale(breath, 1.0F, 1.0F);
	}

	/** Its head up (or down, less than 0) about its hind feet. */
	private static void pitch(PoseStack pose, float degrees, float wide) {
		float back = degrees > 0.0F ? wide * 0.4F : 0.0F;
		pose.translate(0.0F, 0.0F, back);
		pose.rotate(Axis.XP.rotationDegrees(degrees));
		pose.translate(0.0F, 0.0F, -back);
	}
}
