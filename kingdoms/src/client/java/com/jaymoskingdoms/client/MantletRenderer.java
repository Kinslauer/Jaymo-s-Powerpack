package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Mantlet;
import com.jaymoskingdoms.JaymosKingdoms;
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
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * A mantlet, our own model in the field cannon's timber and iron ({@code cannon.png}): a chest-high wall of planks
 * leaning back a little on two small wheels, a slit to look through, and two props behind. It goes up part by part as it's
 * built (stakes alone at first).
 */
public final class MantletRenderer extends EntityRenderer<Mantlet, MantletRenderer.State> {
	private static final float WHEEL = 3.0F, LEAN = 0.12F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
	}

	private static Model model;

	public MantletRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.9F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Mantlet entity, float partialTicks) {
		return entity.getBoundingBox().inflate(0.5, 0.5, 0.5);
	}

	@Override
	public void extractRenderState(Mantlet entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (model == null) {
			model = new Model(build().bakeRoot());
		}
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.5F, 0.0F);
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
			state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	private static CubeListBuilder cube(int[] sheet, float x, float y, float z, float w, float h, float d) {
		return CubeListBuilder.create().texOffs(sheet[0], sheet[1]).addBox(x, y, z, w, h, d);
	}

	/** Each stage of building is its own group; z forward, y down, the ground at y 24. */
	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			stakes.addOrReplaceChild("stake_" + (sx + 1), cube(BAND, sx * 12.0F - 1.0F, 16.0F, 3.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
		}
		PartDefinition[] stage = new PartDefinition[Mantlet.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the frame, leaning back from the axle: two uprights, a top rail, an axle with two wheels, two props behind
		PartDefinition frame = stage[0].addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 24.0F - WHEEL, 4.0F, LEAN, 0.0F, 0.0F));
		for (int sx = -1; sx <= 1; sx += 2) {
			String s = sx < 0 ? "l" : "r";
			frame.addOrReplaceChild("upright_" + s, cube(TIMBER, sx * 12.0F - 1.0F, -21.0F, -2.0F, 2.0F, 23.0F, 2.0F), PartPose.ZERO);
			stage[0].addOrReplaceChild("prop_" + s, cube(TIMBER, sx * 10.0F - 1.0F, -14.0F, -1.0F, 2.0F, 16.0F, 2.0F),
				PartPose.offsetAndRotation(0.0F, 24.0F, -8.0F, -0.55F, 0.0F, 0.0F));
			PartDefinition wheel = stage[0].addOrReplaceChild("wheel_" + s, CubeListBuilder.create(), PartPose.offset(sx * 14.0F, 24.0F - WHEEL, 4.0F));
			for (int i = 0; i < 3; i++) {
				wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -1.3F, 2.0F, WHEEL * 2.0F, 2.6F), PartPose.rotation(i * Mth.PI / 3.0F, 0.0F, 0.0F));
			}
			wheel.addOrReplaceChild("hub", cube(IRON, -1.5F, -1.0F, -1.0F, 3.0F, 2.0F, 2.0F), PartPose.ZERO);
		}
		frame.addOrReplaceChild("rail", cube(TIMBER, -13.0F, -21.0F, -2.0F, 26.0F, 2.0F, 2.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("axle", cube(BAND, -15.0F, 24.0F - WHEEL - 1.0F, 3.0F, 30.0F, 2.0F, 2.0F), PartPose.ZERO);
		// 1: the face, upright planks from the axle nearly to the top rail, with a slit left open at eye height
		PartDefinition face = stage[1].addOrReplaceChild("face", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 24.0F - WHEEL, 4.0F, LEAN, 0.0F, 0.0F));
		face.addOrReplaceChild("low", cube(TIMBER, -12.0F, -14.0F, 0.0F, 24.0F, 15.0F, 1.5F), PartPose.ZERO);
		face.addOrReplaceChild("high", cube(TIMBER, -12.0F, -20.0F, 0.0F, 24.0F, 4.0F, 1.5F), PartPose.ZERO);
		face.addOrReplaceChild("slit_l", cube(TIMBER, -12.0F, -16.0F, 0.0F, 8.0F, 2.0F, 1.5F), PartPose.ZERO);
		face.addOrReplaceChild("slit_r", cube(TIMBER, 4.0F, -16.0F, 0.0F, 8.0F, 2.0F, 1.5F), PartPose.ZERO);
		// 2: the second skin, cross battens on the face and an iron band along its foot
		PartDefinition skin = stage[2].addOrReplaceChild("skin", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 24.0F - WHEEL, 4.0F, LEAN, 0.0F, 0.0F));
		for (int i = 0; i < 3; i++) {
			skin.addOrReplaceChild("batten_" + i, cube(TIMBER, -12.5F, -5.0F - i * 6.5F, 1.5F, 25.0F, 2.0F, 1.0F), PartPose.ZERO);
		}
		skin.addOrReplaceChild("band", cube(IRON, -12.5F, -1.0F, 1.5F, 25.0F, 2.0F, 1.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[Mantlet.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
		}
	}
}
