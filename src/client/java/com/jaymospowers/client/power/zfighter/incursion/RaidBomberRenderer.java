package com.jaymospowers.client.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.incursion.RaidBomb;
import com.jaymospowers.power.zfighter.incursion.RaidBomber;
import com.jaymospowers.power.zfighter.incursion.Raids;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Draws a falling world's bombers ({@link RaidBomberModel}), rocking a little as they fly, and the bombs they drop. */
public final class RaidBomberRenderer extends EntityRenderer<RaidBomber, RaidBomberRenderer.State> {
	/** How far it rocks (degrees) and how fast (radians a tick). */
	private static final float ROCK = 4.0F, ROCK_SPEED = 0.07F;

	static final class State extends EntityRenderState {
		float yaw;
	}

	RaidBomberRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 2.6F;
	}

	public static void init() {
		EntityRendererRegistry.register(Raids.BOMBER, RaidBomberRenderer::new);
		EntityRendererRegistry.register(Raids.BOMB, Bomb::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(RaidBomber entity, float partialTicks) {
		// its wings reach past its box
		return entity.getBoundingBox().inflate(1.5, 0.8, 1.5);
	}

	@Override
	public void extractRenderState(RaidBomber entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.rotateDegrees(Axis.ZP, Mth.sin(state.ageInTicks * ROCK_SPEED) * ROCK);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		RenderType solid = RenderTypes.entityCutout(RaidBomberModel.TEXTURE);
		collector.submitModelPart(RaidBomberModel.part("body"), poseStack, solid, state.lightCoords, OverlayTexture.NO_OVERLAY, null);
		collector.submitModelPart(RaidBomberModel.part("lit"), poseStack, solid, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	/** One bomb, falling nose down. */
	static final class Bomb extends EntityRenderer<RaidBomb, EntityRenderState> {
		Bomb(EntityRendererProvider.Context context) {
			super(context);
			this.shadowRadius = 0.3F;
		}

		@Override
		public EntityRenderState createRenderState() {
			return new EntityRenderState();
		}

		@Override
		public void submit(EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
			poseStack.pushPose();
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			collector.submitModelPart(RaidBomberModel.part("bomb"), poseStack, RenderTypes.entityCutout(RaidBomberModel.TEXTURE), state.lightCoords,
				OverlayTexture.NO_OVERLAY, null);
			poseStack.popPose();
			super.submit(state, poseStack, collector, camera);
		}
	}
}
