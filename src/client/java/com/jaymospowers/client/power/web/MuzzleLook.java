package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebMuzzle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * A wolf's jaws webbed shut ({@link WebMuzzle}): two turns of web round its muzzle, and one slung back behind the ears. Six
 * quads a turn, and only on a wolf that has it on.
 */
public final class MuzzleLook {
	private static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymospowers:web_muzzle");
	private static final Identifier WEB = JaymosPowers.id("textures/entity/webbed/web_dense.png");
	/** The turns, in the head's own pixels: {x0, y0, z0, x1, y1, z1}. The muzzle runs from -0.5 to 2.5, 0 to 3, and -5 to -1. */
	private static final float[][] TURNS = {{-0.9F, -0.35F, -4.7F, 2.9F, 3.35F, -3.4F}, {-0.8F, -0.25F, -3.0F, 2.8F, 3.25F, -2.1F}, {-2.3F, 0.2F, -1.1F, 4.3F, 1.4F, 2.2F}};

	private MuzzleLook() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof WolfModel) {
				helper.register((RenderLayer) new Layer(renderer));
			}
		});
	}

	/** From every living renderer's extractRenderState. */
	static void extract(LivingEntity entity, EntityRenderState state) {
		state.setData(KEY, entity.hasAttached(WebMuzzle.ON) && WebMuzzle.on(entity) ? Boolean.TRUE : null);
	}

	private static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		Layer(RenderLayerParent<S, M> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(KEY) == null || state.isInvisible || state.isBaby || !this.getParentModel().root().hasChild("head")) {
				return;
			}
			ModelPart head = this.getParentModel().root().getChild("head");
			poseStack.pushPose();
			head.translateAndRotate(poseStack);
			if (head.hasChild("real_head")) {
				head.getChild("real_head").translateAndRotate(poseStack);
			}
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityCutout(WEB), (pose, buffer) -> {
				for (float[] t : TURNS) {
					band(buffer, pose, t, lightCoords);
				}
			});
			poseStack.popPose();
		}
	}

	/** The box of one turn. */
	private static void band(VertexConsumer buffer, PoseStack.Pose pose, float[] t, int light) {
		float x0 = t[0] / 16.0F, y0 = t[1] / 16.0F, z0 = t[2] / 16.0F, x1 = t[3] / 16.0F, y1 = t[4] / 16.0F, z1 = t[5] / 16.0F;
		quad(buffer, pose, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
		quad(buffer, pose, light, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
		quad(buffer, pose, light, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
		quad(buffer, pose, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
		quad(buffer, pose, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
		quad(buffer, pose, light, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, int light, float nx, float ny, float nz, float... p) {
		for (int i = 0; i < 4; i++) {
			buffer.addVertex(pose, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(-1).setUv(i == 0 || i == 3 ? 0.1F : 0.4F, i < 2 ? 0.1F : 0.4F)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		}
	}
}
