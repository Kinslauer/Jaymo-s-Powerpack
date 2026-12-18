package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SiegeBolt;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** A bolt thrower's bolt in flight: a long shaft with an iron head and timber flights, pointed the way it flies. */
public final class SiegeBoltRenderer extends EntityRenderer<SiegeBolt, SiegeBoltRenderer.State> {
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw, pitch;
	}

	private static Model model;

	public SiegeBoltRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SiegeBolt entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.pitch = entity.getXRot(partialTicks);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (model == null) {
			model = new Model(build().bakeRoot());
		}
		poseStack.pushPose();
		// the model lies along +z: turned to its heading, then tipped up or down to its climb
		poseStack.rotateDegrees(Axis.YP, state.yaw);
		poseStack.rotateDegrees(Axis.XP, -state.pitch);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
			state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	private static CubeListBuilder cube(int[] sheet, float x, float y, float z, float w, float h, float d) {
		return CubeListBuilder.create().texOffs(sheet[0], sheet[1]).addBox(x, y, z, w, h, d);
	}

	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("shaft", cube(TIMBER, -0.75F, -0.75F, -14.0F, 1.5F, 1.5F, 24.0F), PartPose.ZERO);
		root.addOrReplaceChild("head", cube(IRON, -1.25F, -1.25F, 10.0F, 2.5F, 2.5F, 4.0F), PartPose.ZERO);
		root.addOrReplaceChild("flight_a", cube(BAND, -2.5F, -0.25F, -14.0F, 5.0F, 0.5F, 5.0F), PartPose.ZERO);
		root.addOrReplaceChild("flight_b", cube(BAND, -0.25F, -2.5F, -14.0F, 0.5F, 5.0F, 5.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		Model(ModelPart root) {
			super(root);
		}
	}
}
