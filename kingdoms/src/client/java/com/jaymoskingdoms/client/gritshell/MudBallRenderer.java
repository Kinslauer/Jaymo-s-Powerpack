package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.gritshell.MudBall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** The gritshell's spat lump of mud, on the Gritshell mod's mud model, turned along its flight. */
public class MudBallRenderer extends EntityRenderer<MudBall, MudBallRenderer.State> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("gritshell_mud"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/gritshell/mud_ball.png");
	private final Model model;

	public MudBallRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.model = new Model(context.bakeLayer(LAYER));
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, state.yRot - 180.0F);
		poseStack.rotateDegrees(Axis.XP, state.xRot);
		poseStack.translate(0.0F, 0.3F, 0.0F);
		collector.submitModel(this.model, state, poseStack, SKIN, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(MudBall entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.xRot = entity.getXRot(partialTicks);
		state.yRot = entity.getYRot(partialTicks);
	}

	public static final class State extends EntityRenderState {
		float xRot, yRot;
	}

	static final class Model extends EntityModel<State> {
		Model(ModelPart root) {
			super(root);
		}
	}
}
