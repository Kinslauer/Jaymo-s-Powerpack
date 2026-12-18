package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FieldMangonel;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mangonel;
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
 * A player's mangonel ({@link FieldMangonel}), drawn as the war parties' ({@link MangonelRenderer}) in the field cannon's
 * timber and iron, but going up part by part as it's built (stakes alone at first): the frame and its beams, the wheels,
 * the uprights with their braces and stop, the skein, the arm with its cup and the winch, then the iron. Winched, the arm
 * comes down over the back a turn at a time; loosed, it flies up against the stop and rests there. Pixels of 1/16 block,
 * the ground at 24.
 */
public final class FieldMangonelRenderer extends EntityRenderer<FieldMangonel, FieldMangonelRenderer.State> {
	/** The arm's angle back from upright when winched right down (radians), and how far past upright the stop lets it go. */
	private static final float COCKED = 1.31F, STOPPED = -0.06F;
	private static final float WHEEL = 5.0F;
	private static final int[] IRON = {0, 0}, TIMBER = {0, 64}, BAND = {80, 64};
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/cannon.png");

	public static final class State extends EntityRenderState {
		float yaw;
		int built;
		float arm;
		boolean loaded;
	}

	private static Model model;

	public FieldMangonelRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 1.2F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(FieldMangonel entity, float partialTicks) {
		return entity.getBoundingBox().inflate(2.0);
	}

	@Override
	public void extractRenderState(FieldMangonel entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yaw = entity.getYRot(partialTicks);
		state.built = entity.built();
		state.loaded = entity.load() != FieldMangonel.EMPTY;
		float t = entity.sinceLoosed + partialTicks;
		float wound = Mth.lerp(Math.min(1.0F, (float) entity.step() / FieldMangonel.WINCHES), STOPPED, COCKED);
		if (t < Mangonel.THROW_TICKS) {
			float up = t / Mangonel.THROW_TICKS;
			state.arm = Mth.lerp(up * up, COCKED, STOPPED);
		} else if (t < Mangonel.THROW_TICKS + Mangonel.REST_TICKS) {
			state.arm = STOPPED;
		} else {
			state.arm = wound;
		}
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

	/** Each stage of building its own group; z forward, y down, x across; the ground at y 24; the arm turns about (0, 13, 4). */
	static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition stakes = root.addOrReplaceChild("stakes", CubeListBuilder.create(), PartPose.ZERO);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				stakes.addOrReplaceChild("stake_" + (sx + 1) + (sz + 1), cube(BAND, sx * 11.0F - 1.0F, 16.0F, sz * 14.0F - 1.0F, 2.0F, 8.0F, 2.0F),
					PartPose.ZERO);
			}
		}
		PartDefinition[] stage = new PartDefinition[FieldMangonel.PARTS_DRAWN];
		for (int i = 0; i < stage.length; i++) {
			stage[i] = root.addOrReplaceChild("stage_" + i, CubeListBuilder.create(), PartPose.ZERO);
		}
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "l" : "r";
			float x = side < 0 ? -12.0F : 9.0F;
			// 0: the frame's rails
			stage[0].addOrReplaceChild("rail_" + s, cube(TIMBER, x, 15.0F, -16.0F, 3.0F, 4.0F, 32.0F), PartPose.ZERO);
			// 2: the uprights and their braces
			stage[2].addOrReplaceChild("upright_" + s, cube(TIMBER, x, -9.0F, 5.5F, 3.0F, 24.0F, 3.0F), PartPose.ZERO);
			stage[2].addOrReplaceChild("brace_" + s, cube(TIMBER, -1.25F, 0.0F, -1.0F, 2.5F, 27.5F, 2.0F),
				PartPose.offsetAndRotation(x + 1.5F, -6.0F, 5.0F, -0.708F, 0.0F, 0.0F));
			// 5: the iron shoes and caps
			stage[5].addOrReplaceChild("shoe_" + s, cube(BAND, x - 0.3F, 12.5F, 5.2F, 3.6F, 3.0F, 3.6F), PartPose.ZERO);
			stage[5].addOrReplaceChild("cap_" + s, cube(BAND, x - 0.3F, -9.3F, 5.2F, 3.6F, 2.0F, 3.6F), PartPose.ZERO);
			for (int end = -1; end <= 1; end += 2) {
				// 1: the wheels
				PartDefinition wheel = stage[1].addOrReplaceChild("wheel_" + s + (end < 0 ? "_back" : "_front"), CubeListBuilder.create(),
					PartPose.offset(side * 14.0F, 24.0F - WHEEL, end * 11.0F));
				for (int i = 0; i < 4; i++) {
					wheel.addOrReplaceChild("slab_" + i, cube(TIMBER, -1.0F, -WHEEL, -1.9F, 2.0F, WHEEL * 2.0F, 3.8F),
						PartPose.rotation(i * Mth.PI / 4.0F, 0.0F, 0.0F));
				}
				wheel.addOrReplaceChild("hub", cube(IRON, -1.5F, -1.6F, -1.6F, 3.0F, 3.2F, 3.2F), PartPose.ZERO);
			}
		}
		stage[0].addOrReplaceChild("beam_front", cube(TIMBER, -9.0F, 15.5F, 12.0F, 18.0F, 3.0F, 3.0F), PartPose.ZERO);
		stage[0].addOrReplaceChild("beam_back", cube(TIMBER, -9.0F, 15.5F, -15.0F, 18.0F, 3.0F, 3.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("axle_front", cube(TIMBER, -14.0F, 18.0F, 10.0F, 28.0F, 2.0F, 2.0F), PartPose.ZERO);
		stage[1].addOrReplaceChild("axle_back", cube(TIMBER, -14.0F, 18.0F, -12.0F, 28.0F, 2.0F, 2.0F), PartPose.ZERO);
		stage[2].addOrReplaceChild("stop", cube(TIMBER, -9.0F, -8.0F, 5.5F, 18.0F, 3.5F, 3.0F), PartPose.ZERO);
		// 3: the skein of rope, and the stop's pad
		stage[3].addOrReplaceChild("skein", cube(BAND, -9.0F, 11.0F, 2.0F, 18.0F, 4.0F, 4.0F), PartPose.ZERO);
		stage[3].addOrReplaceChild("pad", cube(BAND, -4.0F, -8.4F, 4.6F, 8.0F, 4.3F, 1.0F), PartPose.ZERO);
		// 4: the winch and the arm with its cup
		stage[4].addOrReplaceChild("winch", cube(TIMBER, -9.0F, 11.5F, -13.0F, 18.0F, 3.0F, 3.0F), PartPose.ZERO);
		PartDefinition arm = stage[4].addOrReplaceChild("arm", cube(TIMBER, -1.5F, -30.0F, -1.5F, 3.0F, 32.0F, 3.0F), PartPose.offset(0.0F, 13.0F, 4.0F));
		arm.addOrReplaceChild("cup_back", cube(TIMBER, -3.5F, -33.0F, 1.5F, 7.0F, 7.0F, 1.0F), PartPose.ZERO);
		arm.addOrReplaceChild("cup_top", cube(TIMBER, -3.5F, -33.0F, 2.5F, 7.0F, 1.0F, 2.0F), PartPose.ZERO);
		arm.addOrReplaceChild("cup_bottom", cube(TIMBER, -3.5F, -27.0F, 2.5F, 7.0F, 1.0F, 2.0F), PartPose.ZERO);
		arm.addOrReplaceChild("cup_l", cube(TIMBER, -3.5F, -32.0F, 2.5F, 1.0F, 5.0F, 2.0F), PartPose.ZERO);
		arm.addOrReplaceChild("cup_r", cube(TIMBER, 2.5F, -32.0F, 2.5F, 1.0F, 5.0F, 2.0F), PartPose.ZERO);
		arm.addOrReplaceChild("stone", cube(IRON, -2.0F, -31.5F, 2.5F, 4.0F, 4.0F, 3.5F), PartPose.ZERO);
		// 5: the iron: the winch bar, the arm's bands (on a child of the arm so they swing with it)
		stage[5].addOrReplaceChild("winch_bar", cube(IRON, -13.5F, 12.5F, -12.0F, 27.0F, 1.0F, 1.0F), PartPose.ZERO);
		PartDefinition bands = stage[5].addOrReplaceChild("bands", CubeListBuilder.create(), PartPose.offset(0.0F, 13.0F, 4.0F));
		bands.addOrReplaceChild("arm_band", cube(BAND, -1.8F, -20.0F, -1.8F, 3.6F, 2.0F, 3.6F), PartPose.ZERO);
		bands.addOrReplaceChild("arm_foot", cube(BAND, -1.8F, -2.5F, -1.8F, 3.6F, 4.0F, 3.6F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 128);
	}

	static final class Model extends EntityModel<State> {
		private final ModelPart stakes, arm, bands, stone;
		private final ModelPart[] stages;

		Model(ModelPart root) {
			super(root);
			this.stakes = root.getChild("stakes");
			this.stages = new ModelPart[FieldMangonel.PARTS_DRAWN];
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i] = root.getChild("stage_" + i);
			}
			this.arm = this.stages[4].getChild("arm");
			this.bands = this.stages[5].getChild("bands");
			this.stone = this.arm.getChild("stone");
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			this.stakes.visible = state.built == 0;
			for (int i = 0; i < this.stages.length; i++) {
				this.stages[i].visible = state.built > i;
			}
			this.arm.xRot = state.arm;
			this.bands.xRot = state.arm;
			this.stone.visible = state.loaded;
		}
	}
}
