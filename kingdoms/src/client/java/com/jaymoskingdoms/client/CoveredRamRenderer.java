package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CoveredRam;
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
 * A covered ram, our own model in the field cannon's timber and iron ({@code cannon.png}): a timber frame on four
 * wheels under a pitched plank roof, and slung from the ridge on two ropes a long log with an iron head. Drawn, the log
 * hangs back; loosed, it swings forward and settles. It goes up part by part as it's built (stakes alone at first).
 */
public final class CoveredRamRenderer extends EntityRenderer<CoveredRam, CoveredRamRenderer.State> {
	/** Where the ropes hang from (pixels down from the top, the ground at 24), the wheels' radius. */
	private static final float PIVOT_Y = 4.0F, WHEEL = 4.0F;
	/** How far the log swings back when drawn, and forward at the blow (radians). */
	private static final float DRAWN = -0.45F, BLOW = 0.3F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
		boolean drawn;
		float swing;
	}

	private static Model model;

	public CoveredRamRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 1.2F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(CoveredRam entity, float partialTicks) {
		return entity.getBoundingBox().inflate(1.0, 0.5, 1.0);
	}

	@Override
	public void extractRenderState(CoveredRam entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
		state.drawn = entity.ready();
		float since = entity.sinceLoosed + partialTicks;
		float t = since / CoveredRam.SWING_TICKS;
		// out to the blow, then back to rest over twice as long
		state.swing = t < 1.0F ? BLOW * Mth.sin(t * Mth.HALF_PI) : t < 3.0F ? BLOW * (1.0F - (t - 1.0F) / 2.0F) : 0.0F;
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
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 12.0F - 1.0F, 16.0F, sz * 13.0F - 1.0F, 2.0F, 8.0F, 2.0F), PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[CoveredRam.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		// 0: the frame, four posts, sills and top beams, and four wheels under the sills
		for (int sx = -1; sx <= 1; sx += 2) {
			String s = sx < 0 ? "l" : "r";
			for (int sz = -1; sz <= 1; sz += 2) {
				stage[0].addOrReplaceChild("post_" + s + (sz < 0 ? "b" : "f"), cube(TIMBER, sx * 12.0F - 1.5F, PIVOT_Y, sz * 13.0F - 1.5F, 3.0F, 17.0F, 3.0F),
					PartPose.ZERO);
				PartDefinition wheel = stage[0].addOrReplaceChild("wheel_" + s + (sz < 0 ? "b" : "f"), CubeListBuilder.create(),
					PartPose.offset(sx * 14.5F, 24.0F - WHEEL, sz * 9.0F));
				for (int i = 0; i < 3; i++) {
					wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -1.7F, 2.0F, WHEEL * 2.0F, 3.4F),
						PartPose.rotation(i * Mth.PI / 3.0F, 0.0F, 0.0F));
				}
				wheel.addOrReplaceChild("hub", cube(IRON, -1.5F, -1.2F, -1.2F, 3.0F, 2.4F, 2.4F), PartPose.ZERO);
			}
			stage[0].addOrReplaceChild("sill_" + s, cube(TIMBER, sx * 12.0F - 1.5F, 18.0F, -14.5F, 3.0F, 2.0F, 29.0F), PartPose.ZERO);
			stage[0].addOrReplaceChild("beam_" + s, cube(TIMBER, sx * 12.0F - 1.5F, PIVOT_Y, -14.5F, 3.0F, 2.0F, 29.0F), PartPose.ZERO);
		}
		stage[0].addOrReplaceChild("axle_b", cube(BAND, -15.5F, 24.0F - WHEEL - 1.0F, -10.0F, 31.0F, 2.0F, 2.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("axle_f", cube(BAND, -15.5F, 24.0F - WHEEL - 1.0F, 8.0F, 31.0F, 2.0F, 2.0F), PartPose.ZERO);
		// 1: the ram log, slung from the ridge (it swings; see the model)
		PartDefinition log = stage[1].addOrReplaceChild("log", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y + 1.0F, 0.0F));
		log.addOrReplaceChild("trunk", cube(TIMBER, -3.0F, 8.0F, -18.0F, 6.0F, 6.0F, 34.0F), PartPose.ZERO);
		// 2: the roof, two pitched plank slopes over a ridge beam
		stage[2].addOrReplaceChild("ridge", cube(TIMBER, -1.5F, -2.0F, -16.0F, 3.0F, 3.0F, 32.0F), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			stage[2].addOrReplaceChild("slope_" + (sx < 0 ? "l" : "r"), cube(TIMBER, sx < 0 ? -15.0F : 0.0F, -1.0F, -16.0F, 15.0F, 1.5F, 32.0F),
				PartPose.rotation(0.0F, 0.0F, sx * 0.42F));
		}
		// 3: the iron head on the log's fore end, and bands round it
		PartDefinition head = stage[3].addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y + 1.0F, 0.0F));
		head.addOrReplaceChild("cap", cube(IRON, -3.5F, 7.5F, 16.0F, 7.0F, 7.0F, 4.0F), PartPose.ZERO);
		head.addOrReplaceChild("band", cube(IRON, -3.5F, 7.5F, 9.0F, 7.0F, 7.0F, 1.5F), PartPose.ZERO);
		// 4: the slings, two ropes from the ridge to the log
		PartDefinition slings = stage[4].addOrReplaceChild("slings", CubeListBuilder.create(), PartPose.offset(0.0F, PIVOT_Y + 1.0F, 0.0F));
		for (int sz = -1; sz <= 1; sz += 2) {
			slings.addOrReplaceChild("rope_" + (sz < 0 ? "b" : "f"), cube(BAND, -0.5F, -4.0F, sz * 9.0F - 0.5F, 1.0F, 12.0F, 1.0F), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, log, head, slings;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[CoveredRam.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.log = this.stages[1].getChild("log");
			this.head = this.stages[3].getChild("head");
			this.slings = this.stages[4].getChild("slings");
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			// the log, its head and its slings swing together about the ridge (forward is positive)
			float swing = state.drawn ? DRAWN : state.swing;
			this.log.xRot = swing;
			this.head.xRot = swing;
			this.slings.xRot = swing;
		}
	}
}
