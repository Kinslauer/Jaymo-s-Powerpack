package com.jaymospowers.client.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.WorldMoth;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * Draws the moth of the Guttering ({@link WorldMoth}): a thick pale body, two pairs of wings that beat slowly one behind the other, and eyes that
 * burn. {@code tools/gen_world_moth.py} paints its sheet ({@code textures/entity/world_moth.png}, 256x128) to the cubes below.
 */
public final class WorldMothRenderer extends EntityRenderer<WorldMoth, WorldMothRenderer.State> {
	private static final Identifier TEXTURE = JaymosPowers.id("textures/entity/world_moth.png");
	/** How big it is, how fast its wings beat (radians a tick), how far up and down (degrees), and how far the hind pair lags (radians). */
	private static final float SIZE = 4.5F, BEAT = 0.16F, UP = 34.0F, RESTS = 8.0F, LAG = 0.7F;
	private static Map<String, ModelPart> parts;

	static final class State extends EntityRenderState {
		float yaw;
	}

	public WorldMothRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 4.0F;
	}

	private static ModelPart part(String name) {
		if (parts == null) {
			parts = new HashMap<>();
			// (pixels, y down, +z its front)
			bake("body", CubeListBuilder.create().texOffs(0, 64).addBox(-5.0F, -5.0F, -4.0F, 10.0F, 10.0F, 14.0F)
				.texOffs(50, 64).addBox(-4.0F, -3.0F, -22.0F, 8.0F, 8.0F, 18.0F)
				.texOffs(104, 64).addBox(-4.0F, -3.0F, 10.0F, 8.0F, 7.0F, 6.0F)
				.texOffs(146, 64).addBox(-4.0F, -5.0F, 14.0F, 1.0F, 1.0F, 14.0F)
				.texOffs(146, 64).addBox(3.0F, -5.0F, 14.0F, 1.0F, 1.0F, 14.0F));
			bake("eyes", CubeListBuilder.create().texOffs(134, 64).addBox(-5.0F, -2.0F, 12.0F, 2.0F, 3.0F, 3.0F).texOffs(134, 64).addBox(3.0F, -2.0F, 12.0F, 2.0F, 3.0F, 3.0F));
			bake("front", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -0.5F, -12.0F, 48.0F, 1.0F, 32.0F));
			bake("front_left", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-48.0F, -0.5F, -12.0F, 48.0F, 1.0F, 32.0F));
			bake("hind", CubeListBuilder.create().texOffs(0, 34).addBox(0.0F, 0.6F, -28.0F, 36.0F, 1.0F, 26.0F));
			bake("hind_left", CubeListBuilder.create().mirror().texOffs(0, 34).addBox(-36.0F, 0.6F, -28.0F, 36.0F, 1.0F, 26.0F));
		}
		return parts.get(name);
	}

	private static void bake(String name, CubeListBuilder cubes) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild(name, cubes, PartPose.ZERO);
		parts.put(name, LayerDefinition.create(mesh, 256, 128).bakeRoot().getChild(name));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(WorldMoth entity, float partialTicks) {
		return entity.getBoundingBox().inflate(14.0);
	}

	@Override
	public void extractRenderState(WorldMoth entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.translate(0.0F, 3.0F + 0.5F * Mth.sin(state.ageInTicks * BEAT - 1.2F), 0.0F);
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.scale(-SIZE, -SIZE, SIZE);
		RenderType solid = RenderTypes.entityCutout(TEXTURE);
		collector.submitModelPart(part("body"), poseStack, solid, state.lightCoords, OverlayTexture.NO_OVERLAY, null);
		collector.submitModelPart(part("eyes"), poseStack, solid, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
		for (String pair : new String[] {"front", "hind"}) {
			float beat = Mth.sin(state.ageInTicks * BEAT - (pair.equals("hind") ? LAG : 0.0F)) * UP + RESTS;
			for (int side : new int[] {1, -1}) {
				poseStack.pushPose();
				poseStack.translate(side * 0.28F, -0.2F, 0.0F);
				poseStack.rotateDegrees(Axis.ZP, -side * beat);
				collector.submitModelPart(part(side > 0 ? pair : pair + "_left"), poseStack, solid, state.lightCoords, OverlayTexture.NO_OVERLAY, null);
				poseStack.popPose();
			}
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
