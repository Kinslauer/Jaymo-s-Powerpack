/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/StumpRenderer.java (StumpRenderer#bloodRun,
 * the blood run down the side of the torso under a torn arm) and client/gore/GoreTuning.java (RUN_LIFT, RUN_WIDTH, RUN_LENGTH).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: drawn as a few rivulets of the body's own blood (Kitchen's solid stain tile, tinted) instead of Limb by Limb's
 * splatter texture; shown only while the stump bleeds (Jaymo's Powers says so from its own bleeding, TearBridge#run), growing
 * down as it runs and fading once it stops; a render layer on any body drawn with a humanoid model.
 */
package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.KitchenBlood;
import com.jaymoskitchen.blood.Tear;
import com.jaymoskitchen.client.splat.StainApi;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Blood run down the side under a torn arm (Andy's pick, 2026-12-21: "Blood runs down the side under a torn arm"): while the
 * stump bleeds, a few rivulets of the body's own blood run from under the shoulder down the side of the trunk, lengthening for
 * {@link TearTuning#RUN_GROW_TICKS}, and fade over {@link TearTuning#RUN_FADE_TICKS} once it stops. Off with blood off,
 * streamer safe or gore switched off.
 *
 * <p>Cost: nothing for a body with no bleeding arm stump; otherwise two small quads' worth of corners per rivulet, from one
 * object kept per body (nothing made new each frame).
 */
public final class BloodRun {
	/** On a body's render state: its runs now, or none. */
	public static final RenderStateDataKey<Run> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:blood_run");
	/** Rivulets in a run: across the side (model pixels from the middle), how wide, and how far each runs (share of the length). */
	private static final float[] RIVULET_AT = {-1.05F, 0.1F, 1.15F}, RIVULET_WIDE = {0.9F, 1.2F, 0.7F}, RIVULET_LONG = {0.75F, 1.0F, 0.55F};
	/** How opaque a run is at its top and at its end. */
	private static final float TOP_ALPHA = 0.9F, END_ALPHA = 0.35F;

	/** One body's runs: per side (0 right, 1 left) how far down (0 to 1) and how strong (0 to 1); its blood; when last seen. */
	static final class Run {
		final float[] grow = new float[2], alpha = new float[2];
		/** When each side last bled (Heartbeat's ticks), for the fade. */
		final long[] bled = {Long.MIN_VALUE / 2, Long.MIN_VALUE / 2};
		int color = -1;
		long seen;
		int seed;
		int light;
		/** Draws this run: made once with it. */
		final SubmitNodeCollector.CustomGeometryRenderer draw = (pose, buffer) -> draw(this, pose, buffer);
	}

	private static final Int2ObjectMap<Run> RUNS = new Int2ObjectOpenHashMap<>();

	private BloodRun() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register((RenderLayer) new Layer(renderer));
			}
		});
	}

	static void clear() {
		RUNS.clear();
	}

	/** Bodies not drawn for a while let go of their runs. */
	static void tick() {
		if (!RUNS.isEmpty() && Heartbeat.now() % 100 == 0) {
			long now = Heartbeat.now();
			RUNS.values().removeIf(run -> now - run.seen > 200);
		}
	}

	/**
	 * From a living renderer's extractRenderState: the arms of {@code body} whose stumps bleed now ({@code arms},
	 * {@link Tear#RIGHT_ARM} and {@link Tear#LEFT_ARM}), as runs on {@code state}.
	 */
	public static void extract(LivingEntity body, Object state, int arms) {
		if (!(state instanceof HumanoidRenderState humanoid)) {
			return;
		}
		Run run = RUNS.get(body.getId());
		if (arms == 0 && run == null || !Heartbeat.shown()) {
			humanoid.setData(KEY, null);
			return;
		}
		long now = Heartbeat.now();
		if (run == null) {
			run = new Run();
			run.seed = body.getId();
			RUNS.put(body.getId(), run);
		}
		run.seen = now;
		boolean any = false;
		for (int side = 0; side < 2; side++) {
			int arm = side == 0 ? Tear.RIGHT_ARM : Tear.LEFT_ARM;
			Heartbeat.Bleed bleed = Heartbeat.find(body, arm);
			if ((arms & arm) != 0) {
				run.bled[side] = now;
			}
			float fade = 1.0F - (float) (now - run.bled[side]) / TearTuning.RUN_FADE_TICKS;
			run.alpha[side] = Mth.clamp(fade, 0.0F, 1.0F);
			// lengthening from the tear; a body that came in sight already bleeding has run its length
			run.grow[side] = bleed == null ? 1.0F : Mth.clamp((float) (now - bleed.torn) / TearTuning.RUN_GROW_TICKS, 0.15F, 1.0F);
			if (bleed != null && run.color < 0) {
				run.color = bleed.color & 0xFFFFFF;
			}
			any |= run.alpha[side] > 0.0F;
		}
		if (!any) {
			RUNS.remove(body.getId());
			humanoid.setData(KEY, null);
			return;
		}
		if (run.color < 0) {
			int own = KitchenBlood.of(body);
			run.color = own == KitchenBlood.NONE ? 0 : own & 0xFFFFFF;
		}
		humanoid.setData(KEY, run.color == 0 ? null : run);
	}

	static final class Layer<S extends HumanoidRenderState, M extends HumanoidModel<S>> extends RenderLayer<S, M> {
		Layer(RenderLayerParent<S, M> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Run run = state.getData(KEY);
			if (run == null || state.isInvisible) {
				return;
			}
			M model = this.getParentModel();
			if (!model.body.visible) {
				return;
			}
			run.light = lightCoords;
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(StainApi.sheet()), run.draw);
			poseStack.popPose();
		}
	}

	/** {@code run}'s rivulets, in the trunk's own space (model pixels; y down, the body's right towards -x). */
	private static void draw(Run run, PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer) {
		float u0 = StainApi.solidU(0.25F), u1 = StainApi.solidU(0.75F), v0 = StainApi.solidV(0.25F), v1 = StainApi.solidV(0.75F);
		// fresh blood: a little darker than it sprays
		int r = (run.color >> 16 & 0xFF) * 3 / 4, g = (run.color >> 8 & 0xFF) * 3 / 4, b = (run.color & 0xFF) * 3 / 4;
		float opacity = Math.max(0.5F, StainApi.opacity());
		for (int side = 0; side < 2; side++) {
			float strength = run.alpha[side];
			if (strength <= 0.0F) {
				continue;
			}
			float sign = side == 0 ? -1.0F : 1.0F;
			float x = sign * (4.0F + TearTuning.RUN_LIFT) / 16.0F;
			// from just under the shoulder, a pixel down from the trunk's top
			float top = 0.5F;
			int seed = run.seed * 31 + side;
			for (int k = 0; k < RIVULET_AT.length; k++) {
				// each body's own lengths, a little different
				float jitter = 0.8F + ((seed * (k + 7) * 2654435761L >>> 20) & 0xFF) / 255.0F * 0.4F;
				float length = TearTuning.RUN_LENGTH * RIVULET_LONG[k] * jitter * run.grow[side];
				if (length < 0.2F) {
					continue;
				}
				float z0 = (RIVULET_AT[k] * TearTuning.RUN_WIDTH / 3.5F - RIVULET_WIDE[k] / 2.0F) / 16.0F;
				float z1 = z0 + RIVULET_WIDE[k] / 16.0F;
				float y0 = top / 16.0F, y1 = (top + length) / 16.0F;
				int aTop = Math.round(0xFF * TOP_ALPHA * strength * opacity), aEnd = Math.round(0xFF * END_ALPHA * strength * opacity);
				int cTop = aTop << 24 | r << 16 | g << 8 | b, cEnd = aEnd << 24 | r << 16 | g << 8 | b;
				vertex(buffer, pose, x, y0, z0, u0, v0, cTop, run.light, sign);
				vertex(buffer, pose, x, y1, z0, u0, v1, cEnd, run.light, sign);
				vertex(buffer, pose, x, y1, z1, u1, v1, cEnd, run.light, sign);
				vertex(buffer, pose, x, y0, z1, u1, v0, cTop, run.light, sign);
			}
		}
	}

	private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v,
		int color, int light, float side) {
		buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, side, 0.0F,
			0.0F);
	}
}
