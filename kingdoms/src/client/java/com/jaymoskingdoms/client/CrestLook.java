package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HouseCrests;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/**
 * The crest on the clothes of a Mohknee house's people ({@link HouseCrests#WORN}): large on the back, small on the left breast,
 * as a house coat has it, in the clan's second colour. Two flat pieces of cloth on the body, just over the clothes, or over the
 * armour for one who wears some. Not drawn further off than {@link #FAR}.
 */
public final class CrestLook {
	/** What they wear, or null. */
	record Mark(Identifier texture, int colour, float out) {
	}

	static final RenderStateDataKey<Mark> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:house_crest");
	/** Past this (blocks) the mark is a pixel or two: not drawn. */
	static final double FAR = 40.0;
	/** Half the body's depth, how far over it the cloth and an armoured coat stand, in model pixels. */
	private static final float DEPTH = 2.0F, CLOTH = 0.35F, ARMOUR = 1.35F;
	/** The mark on the back (its half width, and its top and bottom from the neck) and on the breast (its middle, too), in model pixels. */
	private static final float BACK = 2.5F, BACK_TOP = 2.0F, BREAST = 1.0F, BREAST_X = 2.2F, BREAST_TOP = 1.2F;
	private static final Map<String, Identifier> TEXTURES = new ConcurrentHashMap<>();

	private CrestLook() {
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		String mark = state.distanceToCameraSq > FAR * FAR ? null : HouseCrests.worn(entity);
		state.setData(KEY, mark == null ? null : new Mark(TEXTURES.computeIfAbsent(mark, m -> JaymosKingdoms.id("textures/entity/crest/" + m + ".png")),
			0xFF000000 | HouseCrests.colour(entity), DEPTH + (entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? CLOTH : ARMOUR)));
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
			Mark mark = state.getData(KEY);
			if (mark == null || state.isInvisible) {
				return;
			}
			poseStack.pushPose();
			this.getParentModel().body.translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(mark.texture()), (pose, buffer) -> {
				square(buffer, pose, 0.0F, BACK_TOP, BACK, mark.out(), 1.0F, mark.colour(), light);
				square(buffer, pose, BREAST_X, BREAST_TOP, BREAST, -mark.out(), -1.0F, mark.colour(), light);
			});
			poseStack.popPose();
		}
	}

	/** A square mark in the body's space (pixels: y down, +z behind, +x its left), facing {@code way} along z, read the right way round from there. */
	private static void square(VertexConsumer buffer, PoseStack.Pose pose, float x, float top, float half, float z, float way, int colour, int light) {
		float s = 1.0F / 16.0F, l = (x + half * way) * s, r = (x - half * way) * s, t = top * s, b = (top + half * 2.0F) * s;
		vertex(buffer, pose, l, t, z * s, 0.0F, 0.0F, way, colour, light);
		vertex(buffer, pose, l, b, z * s, 0.0F, 1.0F, way, colour, light);
		vertex(buffer, pose, r, b, z * s, 1.0F, 1.0F, way, colour, light);
		vertex(buffer, pose, r, t, z * s, 1.0F, 0.0F, way, colour, light);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, float nz, int colour, int light) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 0.0F, nz);
	}
}
